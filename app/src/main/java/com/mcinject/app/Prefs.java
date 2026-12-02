package com.mcinject.app;

import android.content.Context;
import android.content.SharedPreferences;

/** 保存用户设置，并生成交给核心脚本的配置文本。 */
final class Prefs {
    private Prefs() {
    }

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("mc_inject", Context.MODE_PRIVATE);
    }

    /** 每行一个路径；粘贴时带的首尾引号自动去掉。 */
    private static void appendPaths(StringBuilder sb, String key, String text) {
        for (String line : text.split("\n")) {
            String t = line.trim();
            if (t.length() >= 2) {
                char first = t.charAt(0);
                char last = t.charAt(t.length() - 1);
                if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                    t = t.substring(1, t.length() - 1).trim();
                }
            }
            if (t.length() > 0) {
                sb.append(key).append('=').append(t).append('\n');
            }
        }
    }

    /** styleOverride 非空时覆盖保存的运行方式（loop / direct / now）。 */
    static String buildConfig(Context c, String styleOverride) {
        SharedPreferences p = sp(c);
        StringBuilder sb = new StringBuilder();
        appendPaths(sb, "MCP", p.getString("mcp", ""));
        appendPaths(sb, "TEX", p.getString("tex", ""));
        appendPaths(sb, "PY", p.getString("py", ""));
        appendPaths(sb, "JS", p.getString("js", ""));
        sb.append("DO_MCP=").append(p.getBoolean("do_mcp", true) ? 1 : 0).append('\n');
        sb.append("DO_TEX=").append(p.getBoolean("do_tex", false) ? 1 : 0).append('\n');
        sb.append("DO_PY=").append(p.getBoolean("do_py", false) ? 1 : 0).append('\n');
        sb.append("DO_JS=").append(p.getBoolean("do_js", false) ? 1 : 0).append('\n');
        String style = styleOverride != null ? styleOverride : p.getString("style", "loop");
        sb.append("STYLE=").append(style).append('\n');
        return sb.toString();
    }
}
