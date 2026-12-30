/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import java.util.ArrayList;

/**
 * 多院校教务入口库。
 *
 * 设计原则（很重要）：
 * 1. 只内置“已核实”的入口；没核实的学校不猜网址，改为让用户输入学校域名后自动尝试常见入口。
 * 2. 教务系统厂商其实只有几家（正方、强智、金智URP、青果、汇文、新开普…），
 *    所以解析层按“页面结构”适配，而不是按学校硬编码 —— 这样清单外的学校也能用。
 * 3. 学校清单可以持续补充，不需要改解析代码。
 */
public class SchoolPresets {

    public static class S {
        public final String name;    // 学校名
        public final String url;     // 教务系统 / 教务处入口
        public final String vendor;  // 教务系统厂商（用于提示）
        public final String note;    // 使用提示

        public S(String name, String url, String vendor, String note) {
            this.name = name;
            this.url = url;
            this.vendor = vendor;
            this.note = note;
        }
    }

    /** 内置院校（网址均来自各校教务处公开通知，逐一核对过） */
    private static final S[] BUILT_IN = {
            new S("河北北方学院", "https://jw.hebeinu.edu.cn/", "正方教务（jwglxt）",
                    "校内网直连；校外先连学校 VPN 再打开"),
            new S("河北工业大学", "http://jwxs.hebut.edu.cn", "正方教务",
                    "学校公布的学生端唯一入口；校外需先连 VPN"),
            new S("石家庄铁道大学", "http://jw.stdu.edu.cn", "正方教务",
                    "校园网/宿舍网直连；用流量需先连 webVPN"),
            new S("燕山大学", "https://xsxk.ysu.edu.cn/", "正方教务（选课/课表）",
                    "账号为学号，密码同“今日校园”"),
            new S("河北大学", "https://jwc.hbu.cn/", "智慧教务（统一认证）",
                    "从教务处进“本科教务系统（学生端）”；校外用 WEBVPN"),
            new S("河北农业大学", "https://cas.hebau.edu.cn/authserver/login", "统一认证 + 教务系统",
                    "先统一认证登录，再从门户进教务系统"),
            new S("河北科技大学", "https://jiaowu.web.hebust.edu.cn/jwxtanz/index.htm", "教务系统入口页",
                    "入口页里点“教务系统”；校本部与理工校区系统不同"),
            new S("河北经贸大学", "https://jwc.hueb.edu.cn/info/1053/2065.htm", "本科教务新系统",
                    "校内外入口不同，校外走 WEBVPN"),
            new S("河北医科大学", "https://www.hebmu.edu.cn/", "教务系统（校内入口）",
                    "学校主页“校内资源 → 教务系统”"),
    };

    public static ArrayList<S> all() {
        ArrayList<S> out = new ArrayList<S>();
        for (S s : BUILT_IN) out.add(s);
        return out;
    }

    /** 关键词搜“已核实入口”的学校：校名、域名都能命中 */
    public static ArrayList<S> search(String q) {
        ArrayList<S> out = new ArrayList<S>();
        if (q == null) return out;
        String k = q.trim().toLowerCase();
        if (k.length() == 0) return all();
        for (S s : BUILT_IN) {
            if (s.name.toLowerCase().contains(k) || s.url.toLowerCase().contains(k)) out.add(s);
        }
        return out;
    }

    /** 这所学校有没有已核实的直达入口；没有返回 null（改走搜索/手填） */
    public static String urlOf(String name) {
        S s = byName(name);
        return s == null ? null : s.url;
    }

    /** 全国院校总数（教育部名单） */
    public static int totalSchools() {
        return SchoolData.count();
    }

    public static S byName(String name) {
        if (name == null) return null;
        for (S s : BUILT_IN) if (s.name.equals(name.trim())) return s;
        return null;
    }

    /**
     * 由页面地址/源码猜教务厂商，用于在界面上告诉用户“你现在用的是哪家的系统”，
     * 出问题时也方便反馈。
     */
    public static String guessVendor(String url, String html) {
        String u = url == null ? "" : url.toLowerCase();
        String h = html == null ? "" : html.toLowerCase();
        if (u.contains("jwglxt") || h.contains("jwglxt") || h.contains("xsxxxggl")) return "正方教务（jwglxt）";
        if (u.contains("qzdataservice") || h.contains("qzdataservice") || h.contains("强智")) return "强智教务";
        if (u.contains("urp") || h.contains("urp") || h.contains("金智")) return "金智 URP";
        if (u.contains("swweb") || h.contains("swweb") || h.contains("新开普")) return "新开普教务";
        if (h.contains("青果") || u.contains("qingguo")) return "青果教务";
        if (h.contains("汇文") || u.contains("hw") && h.contains("kbcx")) return "汇文教务";
        if (u.contains("jsxsd")) return "正方教务（老版 jsxsd）";
        if (u.contains("eams") || h.contains("eams")) return "EAMS 教务";
        return "";
    }

    /**
     * 用户输入“学校域名/网址”时，给出要依次尝试的入口。
     * 只做很保守的猜测（同域名的 jw. 前缀 + 正方/老正方两个最常见路径），
     * 猜不到就让用户在页面里自己点，绝不硬跳第三方网址。
     */
    public static ArrayList<String> entryCandidates(String input) {
        ArrayList<String> out = new ArrayList<String>();
        if (input == null) return out;
        String u = input.trim();
        if (u.length() == 0) return out;
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u;
        out.add(u);

        String scheme = u.startsWith("https://") ? "https://" : "http://";
        String rest = u.substring(scheme.length());
        int slash = rest.indexOf('/');
        String host = slash < 0 ? rest : rest.substring(0, slash);
        String path = slash < 0 ? "/" : rest.substring(slash);
        if (host.length() == 0) return out;

        // 已经指向具体页面（不是首页）就不再猜，避免把用户带到不存在的地方
        if (!"/".equals(path)) return out;

        String base = scheme + host;
        String bare = host.startsWith("www.") ? host.substring(4) : host;

        // ① 最常见的教务子域（各校习惯不同，按命中率排序）
        String[] subs = {"jw", "jwc", "jwxt", "jiaowu", "xk", "jwgl"};
        String cur = host.split("\\.")[0].toLowerCase();       // 已经有了就不用再加
        for (int i = 0; i < subs.length; i++) {
            if (subs[i].equals(cur)) continue;
            out.add(scheme + subs[i] + "." + bare + "/");
        }

        // ② 主流教务系统的根路径（正方 / 强智 / 金智URP / 青果 / 汇文 / 新教务）
        String[] paths = {"/jwglxt", "/jsxsd", "/jwxt", "/academic", "/eams",
                "/jwweb", "/jwc", "/dean", "/jw", "/urp", "/login"};
        for (int i = 0; i < paths.length; i++) out.add(base + paths[i]);
        return out;
    }

    /** 内置清单 + 使用说明，用于“选择学校”弹窗的底部提示 */
    public static String tip() {
        return "全国 " + SchoolData.count() + " 所高校都在名单里（数据来自教育部全国高等学校名单），"
                + "搜校名即可。\n\n"
                + "· 有内置入口的学校（目前 " + BUILT_IN.length + " 所）标「直达」，点一下直接进教务系统；\n"
                + "· 其余学校点「搜索」，在应用内搜索「校名 + 教务系统」，点开学校教务系统登录后，再点 ② 导入本页课表；\n"
                + "· 也可以直接填学校域名（如 xxx.edu.cn），App 会尝试常见入口。\n\n"
                + "教务系统厂商就那么几家（正方、强智、金智URP、青果、汇文、新开普等），"
                + "解析按页面结构做，所以任何学校的课表页都能认。";
    }
}
