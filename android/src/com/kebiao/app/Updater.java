/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * 自动检查新版本：问 GitHub 上最新 Release，比版本号，有新版就提示去下载。
 *
 * 设计上尽量“安静”：自动检查失败一律不打扰用户（没网、限流、接口改了都当没这回事），
 * 手动点「检查更新」才把失败原因说出来。
 */
public class Updater {

    public static final String REPO = "tianchuang-source/xiaokebiao";
    public static final String API_LATEST = "https://api.github.com/repos/" + REPO + "/releases/latest";
    public static final String PAGE = "https://github.com/" + REPO + "/releases";
    /** 备用源：仓库里的 version.json，国内走 CDN 比 GitHub API 稳 */
    public static final String VJSON_CDN = "https://cdn.jsdelivr.net/gh/" + REPO + "@master/version.json";
    public static final String VJSON_RAW = "https://raw.githubusercontent.com/" + REPO + "/master/version.json";
    /** 自动检查的间隔：一天一次 */
    private static final long GAP_MS = 24L * 60 * 60 * 1000;

    public static class Info {
        public String tag = "";
        public String title = "";
        public String notes = "";
        public String apk = "";
        public String page = PAGE;
        public long size = 0;
    }

    /** 本机已装版本号 */
    public static String installed(Context c) {
        try {
            String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            return v == null || v.length() == 0 ? "0" : v;
        } catch (Exception e) {
            return "0";
        }
    }

    private static void toast(final Activity a, final String s) {
        try {
            a.runOnUiThread(new Runnable() {
                @Override public void run() { Toast.makeText(a, s, Toast.LENGTH_SHORT).show(); }
            });
        } catch (Exception ignored) {}
    }

    /* ---------------- 网络 ---------------- */

    /** 依次尝试各个源，第一个成功的就用它；全失败才抛异常 */
    public static Info fetch() throws Exception {
        Exception last = null;
        String stamp = "?t=" + (System.currentTimeMillis() / 86400000L);   // 按天换 URL，绕开 CDN 老缓存
        String[] urls = {VJSON_CDN + stamp, API_LATEST, VJSON_RAW + stamp};
        for (int i = 0; i < urls.length; i++) {
            try {
                return fetchOne(urls[i]);
            } catch (Exception e) {
                last = e;
            }
        }
        throw last == null ? new Exception("网络不可用") : last;
    }

    private static Info fetchOne(String url) throws Exception {
        HttpURLConnection cn = null;
        try {
            cn = (HttpURLConnection) new URL(url).openConnection();
            cn.setConnectTimeout(6000);
            cn.setReadTimeout(6000);
            cn.setRequestProperty("Accept", "application/vnd.github+json");
            cn.setRequestProperty("User-Agent", "xiaokebiao-android");
            int code = cn.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            String s = read(cn.getInputStream(), 400000);
            JSONObject o = new JSONObject(s);
            Info in = new Info();
            if (o.has("version")) {           // version.json 的格式
                in.tag = o.optString("version", "").trim();
                in.title = in.tag;
                in.notes = o.optString("notes", "");
                in.apk = o.optString("apk", "");
                in.size = o.optLong("size", 0);
                String pg = o.optString("page", "");
                in.page = pg.length() == 0 ? PAGE : pg;
            }
            if (in.tag.length() == 0) parseRelease(o, in);
            if (in.tag.length() == 0) throw new Exception("没有读到版本号");
            if (!in.tag.startsWith("v")) in.tag = "v" + in.tag;
            return in;
        } finally {
            if (cn != null) {
                try { cn.disconnect(); } catch (Exception ignored) {}
            }
        }
    }

    /** GitHub Release 接口的格式 */
    private static void parseRelease(JSONObject o, Info in) {
        try {
            in.tag = o.optString("tag_name", "").trim();
            in.title = o.optString("name", in.tag);
            if (in.title.length() == 0) in.title = in.tag;
            in.notes = o.optString("body", "");
            String page = o.optString("html_url", PAGE);
            in.page = page.length() == 0 ? PAGE : page;
            JSONArray as = o.optJSONArray("assets");
            if (as != null) {
                for (int i = 0; i < as.length(); i++) {
                    JSONObject a = as.optJSONObject(i);
                    if (a == null) continue;
                    String u = a.optString("browser_download_url", "");
                    if (u.toLowerCase(Locale.US).endsWith(".apk")) {
                        in.apk = u;
                        in.size = a.optLong("size", 0);
                        break;
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static String read(InputStream is, int cap) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n, total = 0;
        try {
            while ((n = is.read(buf)) > 0) {
                if (total + n > cap) n = cap - total;
                if (n <= 0) break;
                bo.write(buf, 0, n);
                total += n;
                if (total >= cap) break;
            }
        } finally {
            try { is.close(); } catch (Exception ignored) {}
        }
        return new String(bo.toByteArray(), "UTF-8");
    }

    /* ---------------- 检查 ---------------- */

    /** manual=true 是用户主动点的：会给出“正在检查/已是最新/失败原因” */
    public static void check(final Activity a, final boolean manual) {
        if (a == null) return;
        final Store st = Store.get(a);
        if (manual) toast(a, "正在检查更新…");
        new Thread(new Runnable() {
            @Override public void run() {
                Info info = null;
                String err = null;
                try {
                    info = fetch();
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final Info fi = info;
                final String fe = err;
                try {
                    a.runOnUiThread(new Runnable() {
                        @Override public void run() {
                            st.lastUpdCheck = System.currentTimeMillis();
                            st.save();
                            if (fi == null) {
                                if (manual) toast(a, "检查失败：" + (fe == null ? "网络不可用" : fe));
                                return;
                            }
                            String local = installed(a);
                            if (!Version.isNewer(fi.tag, local)) {
                                if (manual) toast(a, "已是最新版本（v" + local + "）");
                                return;
                            }
                            if (!manual && fi.tag.equals(st.skipUpdVer)) return;  // 这个版本点过「稍后」
                            show(a, st, fi, local);
                        }
                    });
                } catch (Exception ignored) {}
            }
        }, "updater").start();
    }

    /** App 启动时调用：默认一天最多查一次，且不弹失败提示 */
    public static void maybeAutoCheck(Activity a) {
        if (a == null) return;
        try {
            Store st = Store.get(a);
            if (!st.autoUpdate) return;
            if (System.currentTimeMillis() - st.lastUpdCheck < GAP_MS) return;
            check(a, false);
        } catch (Exception ignored) {}
    }

    /** 打开下载地址：优先直接下安装包，没有安装包就去发布页 */
    public static void open(Activity a, Info in) {
        String url = in.apk != null && in.apk.length() > 0 ? in.apk : in.page;
        try {
            Intent it = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(it);
        } catch (Exception e) {
            toast(a, "没有可用的浏览器，请手动打开 " + PAGE);
        }
    }

    private static void show(final Activity a, final Store st, final Info in, final String local) {
        String notes = in.notes == null ? "" : in.notes.trim();
        if (notes.length() > 1000) notes = notes.substring(0, 1000) + "…";
        StringBuilder m = new StringBuilder();
        m.append("当前版本 v").append(local).append("  →  最新 v").append(Version.plain(in.tag)).append("\n");
        if (in.size > 0) {
            m.append("安装包 ").append(String.format(Locale.US, "%.1f", in.size / 1048576.0)).append(" MB\n");
        }
        m.append("覆盖安装，课表和设置都不会丢。\n\n");
        m.append(notes.length() > 0 ? notes : "点「下载更新」去 GitHub 下载安装包。");

        new AlertDialog.Builder(a)
                .setTitle("发现新版本 v" + Version.plain(in.tag))
                .setMessage(m.toString())
                .setPositiveButton("下载更新", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) { open(a, in); }
                })
                .setNegativeButton("稍后", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        st.skipUpdVer = in.tag;   // 这个版本不再自动提醒
                        st.save();
                    }
                })
                .setNeutralButton("打开发布页", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        try {
                            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(in.page)));
                        } catch (Exception e) {
                            toast(a, "没有可用的浏览器");
                        }
                    }
                })
                .show();
    }
}
