package com.mcinject.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 前台服务：
 * 1) 注入运行期间保活（切到游戏后 App 不会被系统杀掉）；
 * 2) 管理悬浮窗：可拖动的悬浮球，点开是控制面板（开始 / 停止 / 立即注入 / 日志）。
 */
public class InjectService extends Service implements Injector.Listener {

    static final String ACTION_START = "com.mcinject.app.START";
    static final String ACTION_NOW = "com.mcinject.app.NOW";
    static final String ACTION_STOP = "com.mcinject.app.STOP";
    static final String ACTION_SHOW = "com.mcinject.app.SHOW";
    static final String ACTION_HIDE = "com.mcinject.app.HIDE";

    private static final String CHANNEL_ID = "mc_inject";
    private static final int NOTIF_ID = 1001;

    private static volatile boolean overlayOn = false;

    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private LinearLayout root;
    private LinearLayout panel;
    private TextView bubble;
    private TextView tvStatus;
    private TextView tvLog;
    private Button btnStart;
    private Button btnStop;
    private Button btnNow;
    private boolean expanded = false;
    private String lastLabel = "";

    /** 悬浮窗当前是否开启（主界面显示用）。 */
    static boolean isOverlayOn() {
        return overlayOn;
    }

    /** 向服务发指令（Android 8+ 必须用 startForegroundService）。 */
    static void send(Context ctx, String action) {
        Intent i = new Intent(ctx, InjectService.class);
        i.setAction(action);
        if (Build.VERSION.SDK_INT >= 26) {
            ctx.startForegroundService(i);
        } else {
            ctx.startService(i);
        }
    }

    // ===================== 生命周期 =====================
    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "注入服务", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(ch);
            }
        }
        Injector.addListener(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // 被 startForegroundService 拉起后必须尽快 startForeground
        startForeground(NOTIF_ID, buildNotification());
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_SHOW.equals(action)) {
            showOverlay();
        } else if (ACTION_HIDE.equals(action)) {
            hideOverlay();
        } else if (ACTION_START.equals(action)) {
            Injector.start(this, null);
        } else if (ACTION_NOW.equals(action)) {
            Injector.start(this, "now");
        } else if (ACTION_STOP.equals(action)) {
            Injector.stop(this);
        }
        updateOverlay();
        maybeStop();
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        Injector.removeListener(this);
        hideOverlay();
        super.onDestroy();
    }

    /** 注入状态/日志变化时回调（主线程）。 */
    @Override
    public void onChanged() {
        updateOverlay();
        String label = Injector.stateLabel();
        if (!label.equals(lastLabel)) {
            lastLabel = label;
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIF_ID, buildNotification());
            }
        }
        maybeStop();
    }

    /** 既没有悬浮窗、也没有在注入时，服务自己退出。 */
    private void maybeStop() {
        if (!overlayOn && !Injector.isRunning()) {
            stopForeground(true);
            stopSelf();
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(
                this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_menu_manage)
                .setContentTitle("MC注入工具")
                .setContentText(Injector.stateLabel())
                .setContentIntent(pi)
                .setOngoing(true);
        return b.build();
    }

    // ===================== 悬浮窗 =====================
    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private Button smallButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(dp(34));
        b.setPadding(dp(8), 0, dp(8), 0);
        return b;
    }

    private void buildOverlayViews() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        // ---- 悬浮球 ----
        bubble = new TextView(this);
        bubble.setText("注");
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(16);
        bubble.setTypeface(Typeface.DEFAULT_BOLD);
        bubble.setGravity(Gravity.CENTER);
        bubble.setAlpha(0.92f);
        root.addView(bubble, new LinearLayout.LayoutParams(dp(46), dp(46)));

        // ---- 面板 ----
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xEE171B22);
        panelBg.setCornerRadius(dp(12));
        panel.setBackground(panelBg);
        panel.setVisibility(View.GONE);

        tvStatus = new TextView(this);
        tvStatus.setTextColor(Color.WHITE);
        tvStatus.setTextSize(14);
        tvStatus.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(tvStatus, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        btnStart = smallButton("开始");
        btnStop = smallButton("停止");
        btnNow = smallButton("立即注入");
        row1.addView(btnStart, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row1.addView(btnStop, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row1.addView(btnNow, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f));
        LinearLayout.LayoutParams row1Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        row1Lp.topMargin = dp(6);
        panel.addView(row1, row1Lp);

        tvLog = new TextView(this);
        tvLog.setTextSize(11);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setMaxLines(8);
        tvLog.setTextColor(0xFFE0E0E0);
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        logLp.topMargin = dp(6);
        panel.addView(tvLog, logLp);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        Button btnCollapse = smallButton("收起");
        Button btnClose = smallButton("关闭悬浮窗");
        row2.addView(btnCollapse, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row2.addView(btnClose, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f));
        LinearLayout.LayoutParams row2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        row2Lp.topMargin = dp(6);
        panel.addView(row2, row2Lp);

        root.addView(panel, new LinearLayout.LayoutParams(dp(260), LinearLayout.LayoutParams.WRAP_CONTENT));

        // ---- 按钮事件 ----
        btnStart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Injector.start(InjectService.this, null);
            }
        });
        btnNow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Injector.start(InjectService.this, "now");
            }
        });
        btnStop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Injector.stop(InjectService.this);
            }
        });
        btnCollapse.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setExpanded(false);
            }
        });
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideOverlay();
                maybeStop();
            }
        });

        // ---- 悬浮球：拖动移动，轻点展开/收起 ----
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        bubble.setOnTouchListener(new View.OnTouchListener() {
            private int startX;
            private int startY;
            private float touchX;
            private float touchY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = lp.x;
                        startY = lp.y;
                        touchX = e.getRawX();
                        touchY = e.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - touchX;
                        float dy = e.getRawY() - touchY;
                        if (Math.abs(dx) > slop || Math.abs(dy) > slop) {
                            moved = true;
                        }
                        if (moved) {
                            lp.x = startX + (int) dx;
                            lp.y = startY + (int) dy;
                            wm.updateViewLayout(root, lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            setExpanded(!expanded);
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void showOverlay() {
        if (root != null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先授予“显示在其他应用上层”权限", Toast.LENGTH_LONG).show();
            return;
        }
        buildOverlayViews();
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = dp(8);
        lp.y = dp(140);
        try {
            wm.addView(root, lp);
            overlayOn = true;
            updateOverlay();
        } catch (RuntimeException e) {
            root = null;
            Toast.makeText(this, "悬浮窗创建失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void hideOverlay() {
        if (root != null) {
            try {
                wm.removeView(root);
            } catch (RuntimeException ignored) {
                // 视图已经不在窗口上
            }
            root = null;
        }
        overlayOn = false;
        expanded = false;
    }

    private void setExpanded(boolean on) {
        if (root == null) {
            return;
        }
        expanded = on;
        panel.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            // 面板展开后不要超出屏幕右侧
            DisplayMetrics dm = getResources().getDisplayMetrics();
            int maxX = dm.widthPixels - dp(260);
            if (lp.x > maxX) {
                lp.x = Math.max(0, maxX);
            }
        }
        wm.updateViewLayout(root, lp);
        updateOverlay();
    }

    private void updateOverlay() {
        if (root == null) {
            return;
        }
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(Injector.stateColor());
        bubble.setBackground(dot);
        if (expanded) {
            tvStatus.setText(Injector.stateLabel());
            tvLog.setText(Injector.render(Injector.lastLines(8)));
            boolean run = Injector.isRunning();
            btnStart.setEnabled(!run);
            btnNow.setEnabled(!run);
            btnStop.setEnabled(run);
        }
    }
}
