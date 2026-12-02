package com.mcinject.app;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * MC注入工具主界面：设置路径与注入内容；开始 / 停止 / 立即注入；开关悬浮窗。
 * 真正的注入由 assets/inject_core.sh 以 root 身份执行（见 Injector）。
 */
public class MainActivity extends Activity implements Injector.Listener {

    private SharedPreferences prefs;

    private ScrollView scroll;
    private EditText etMcp, etTex, etPy, etJs;
    private CheckBox cbMcp, cbTex, cbPy, cbJs;
    private RadioButton rbLoop, rbDirect;
    private Button btnStart, btnStop, btnNow;
    private TextView tvStatus, tvLog;
    private final Runnable refreshTask = new Runnable() {
        @Override
        public void run() {
            refresh();
        }
    };

    // ===================== 生命周期 =====================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.sp(this);
        buildUi();
        loadSettings();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Injector.addListener(this);
        refresh();
    }

    @Override
    protected void onPause() {
        Injector.removeListener(this);
        saveSettings();
        super.onPause();
    }

    @Override
    public void onChanged() {
        refresh();
    }

    // ===================== 界面 =====================
    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView label(String s, float size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return t;
    }

    private EditText pathBox(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTypeface(Typeface.MONOSPACE);
        e.setTextSize(13);
        e.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setMinLines(2);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setHorizontallyScrolling(false);
        return e;
    }

    private LinearLayout.LayoutParams fullWidth(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    private void buildUi() {
        scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(24), dp(16), dp(24));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(label("MC注入工具", 22, true), fullWidth(0));
        root.addView(label("需要 Root。每行填一个路径：目录（注入其中全部内容）或单个文件。", 13, false),
                fullWidth(4));

        cbMcp = new CheckBox(this);
        cbMcp.setText("注入 MCP（目录须含.mcp，或直接填.mcp文件）");
        root.addView(cbMcp, fullWidth(16));
        etMcp = pathBox("/storage/emulated/0/MCP/\n/storage/emulated/0/a.mcp");
        root.addView(etMcp, fullWidth(0));

        cbTex = new CheckBox(this);
        cbTex.setText("注入 材质包（文件夹须含manifest.json）");
        root.addView(cbTex, fullWidth(12));
        etTex = pathBox("/storage/emulated/0/材质包A/");
        root.addView(etTex, fullWidth(0));

        cbPy = new CheckBox(this);
        cbPy.setText("注入 py脚本（目录须含.py，或直接填.py文件）");
        root.addView(cbPy, fullWidth(12));
        etPy = pathBox("/storage/emulated/0/脚本/\n/storage/emulated/0/main.py");
        root.addView(etPy, fullWidth(0));

        cbJs = new CheckBox(this);
        cbJs.setText("注入 js脚本（目录须含.js，或直接填.js文件）");
        root.addView(cbJs, fullWidth(12));
        etJs = pathBox("/storage/emulated/0/脚本/\n/storage/emulated/0/main.js");
        root.addView(etJs, fullWidth(0));

        root.addView(label("运行方式", 15, true), fullWidth(16));
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(RadioGroup.VERTICAL);
        rbLoop = new RadioButton(this);
        rbLoop.setText("循环注入：先点开始，再进游戏触发下载，出现新目录自动注入");
        rbDirect = new RadioButton(this);
        rbDirect.setText("直接注入：先清旧缓存并自动启动游戏，再扫描注入");
        group.addView(rbLoop);
        group.addView(rbDirect);
        root.addView(group, fullWidth(0));

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        btnStart = new Button(this);
        btnStart.setText("开始注入");
        btnStop = new Button(this);
        btnStop.setText("停止");
        btnNow = new Button(this);
        btnNow.setText("立即注入");
        row1.addView(btnStart, weight(1f));
        row1.addView(btnStop, weight(1f));
        row1.addView(btnNow, weight(1f));
        root.addView(row1, fullWidth(16));
        root.addView(label("“立即注入”：不扫描，直接注入最近变动的缓存目录（须先在游戏里加载过地图）。",
                12, false), fullWidth(2));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        Button btnShow = new Button(this);
        btnShow.setText("开启悬浮窗");
        Button btnHide = new Button(this);
        btnHide.setText("关闭悬浮窗");
        row2.addView(btnShow, weight(1f));
        row2.addView(btnHide, weight(1f));
        root.addView(row2, fullWidth(8));

        tvStatus = label("状态：未运行", 14, true);
        root.addView(tvStatus, fullWidth(12));

        tvLog = new TextView(this);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setTextSize(12);
        tvLog.setTextIsSelectable(true);
        tvLog.setMinLines(8);
        tvLog.setPadding(dp(8), dp(8), dp(8), dp(8));
        tvLog.setBackgroundColor(0xFF101418);
        tvLog.setTextColor(0xFFE0E0E0);
        root.addView(tvLog, fullWidth(8));

        btnStart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveSettings();
                InjectService.send(MainActivity.this, InjectService.ACTION_START);
            }
        });
        btnNow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveSettings();
                InjectService.send(MainActivity.this, InjectService.ACTION_NOW);
            }
        });
        btnStop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                InjectService.send(MainActivity.this, InjectService.ACTION_STOP);
            }
        });
        btnShow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                enableOverlay();
                tvStatus.postDelayed(refreshTask, 600);
            }
        });
        btnHide.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                InjectService.send(MainActivity.this, InjectService.ACTION_HIDE);
                tvStatus.postDelayed(refreshTask, 600);
            }
        });

        setContentView(scroll);
    }

    // 开启悬浮窗：没有“显示在其他应用上层”权限时先跳转到系统设置
    private void enableOverlay() {
        saveSettings();
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请允许“显示在其他应用上层”，授权后返回再点一次", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        InjectService.send(this, InjectService.ACTION_SHOW);
        Toast.makeText(this, "悬浮窗已开启，切到游戏即可看到“注”字悬浮球", Toast.LENGTH_LONG).show();
    }

    // ===================== 设置保存 =====================
    private void loadSettings() {
        etMcp.setText(prefs.getString("mcp", ""));
        etTex.setText(prefs.getString("tex", ""));
        etPy.setText(prefs.getString("py", ""));
        etJs.setText(prefs.getString("js", ""));
        cbMcp.setChecked(prefs.getBoolean("do_mcp", true));
        cbTex.setChecked(prefs.getBoolean("do_tex", false));
        cbPy.setChecked(prefs.getBoolean("do_py", false));
        cbJs.setChecked(prefs.getBoolean("do_js", false));
        boolean direct = "direct".equals(prefs.getString("style", "loop"));
        rbDirect.setChecked(direct);
        rbLoop.setChecked(!direct);
    }

    private void saveSettings() {
        prefs.edit()
                .putString("mcp", etMcp.getText().toString())
                .putString("tex", etTex.getText().toString())
                .putString("py", etPy.getText().toString())
                .putString("js", etJs.getText().toString())
                .putBoolean("do_mcp", cbMcp.isChecked())
                .putBoolean("do_tex", cbTex.isChecked())
                .putBoolean("do_py", cbPy.isChecked())
                .putBoolean("do_js", cbJs.isChecked())
                .putString("style", rbDirect.isChecked() ? "direct" : "loop")
                .apply();
    }

    // ===================== 刷新 =====================
    private void refresh() {
        tvStatus.setText("状态：" + Injector.stateLabel()
                + "    悬浮窗：" + (InjectService.isOverlayOn() ? "开" : "关"));
        tvLog.setText(Injector.render(Injector.lastLines(400)));
        boolean run = Injector.isRunning();
        btnStart.setEnabled(!run);
        btnNow.setEnabled(!run);
        btnStop.setEnabled(run);
        if (run) {
            scroll.post(new Runnable() {
                @Override
                public void run() {
                    scroll.fullScroll(View.FOCUS_DOWN);
                }
            });
        }
    }
}
