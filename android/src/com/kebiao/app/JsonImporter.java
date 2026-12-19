/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON 课表解析。
 *
 * 为什么需要它：正方（jwglxt）的课表页、强智（qzdataservice）的课表页
 * 都是先用 XHR 拿一段 JSON，再用 JS 画成表格。如果页面画得慢、或者表格被
 * 样式拆成了 div，抓 DOM 就会漏课；而这段 JSON 字段是完整的。
 * 所以抓页面时顺手把 XHR/fetch 的返回存下来，DOM 解析不够时用 JSON 兜底。
 *
 * 字段名各家不同，按别名表匹配，不绑定任何一所学校。
 */
public class JsonImporter {

    /* ---------------- 极简 JSON 解析（不依赖 org.json，便于在电脑上跑测试） ---------------- */

    public static Object parseJson(String s) {
        if (s == null) return null;
        P p = new P(s);
        try {
            p.ws();
            Object v = p.value();
            return v;
        } catch (Exception e) {
            return null;
        }
    }

    private static class P {
        final String s;
        int i = 0;

        P(String s) { this.s = s; }

        void ws() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\u00a0') i++;
                else break;
            }
        }

        Object value() {
            ws();
            if (i >= s.length()) return null;
            char c = s.charAt(i);
            if (c == '{') return obj();
            if (c == '[') return arr();
            if (c == '"') return str();
            if (c == 't' && s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (c == 'f' && s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (c == 'n' && s.startsWith("null", i)) { i += 4; return null; }
            return num();
        }

        Map<String, Object> obj() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            i++; // {
            ws();
            if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
            while (i < s.length()) {
                ws();
                String k = s.charAt(i) == '"' ? str() : rawKey();
                ws();
                if (i < s.length() && s.charAt(i) == ':') i++;
                Object v = value();
                m.put(k, v);
                ws();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == '}') { i++; break; }
                break;
            }
            return m;
        }

        String rawKey() {
            int st = i;
            while (i < s.length() && s.charAt(i) != ':' && s.charAt(i) != ','
                    && s.charAt(i) != '}') i++;
            return s.substring(st, i).trim();
        }

        List<Object> arr() {
            List<Object> l = new ArrayList<Object>();
            i++; // [
            ws();
            if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
            while (i < s.length()) {
                l.add(value());
                ws();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == ']') { i++; break; }
                break;
            }
            return l;
        }

        String str() {
            StringBuilder b = new StringBuilder();
            i++; // "
            while (i < s.length()) {
                char c = s.charAt(i++);
                if (c == '"') break;
                if (c == '\\' && i < s.length()) {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': b.append('\n'); break;
                        case 't': b.append('\t'); break;
                        case 'r': b.append('\r'); break;
                        case 'b': b.append('\b'); break;
                        case 'f': b.append('\f'); break;
                        case 'u':
                            if (i + 4 <= s.length()) {
                                try {
                                    b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                                    i += 4;
                                } catch (Exception ignored) {}
                            }
                            break;
                        default: b.append(e);
                    }
                } else b.append(c);
            }
            return b.toString();
        }

        Object num() {
            int st = i;
            while (i < s.length()) {
                char c = s.charAt(i);
                if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') i++;
                else break;
            }
            if (st == i) { i++; return null; }
            try { return Double.valueOf(s.substring(st, i)); } catch (Exception e) { return null; }
        }
    }

    /* ---------------- 字段别名 ---------------- */

    private static final String[] K_NAME = {"kcmc", "kcm", "courseName", "course", "kcmcDisplay",
            "课程名称", "课程", "coursename"};
    private static final String[] K_TEACHER = {"xm", "teacher", "teacherName", "jsxm", "jsmc",
            "教师", "任课教师", "teachername"};
    private static final String[] K_ROOM = {"cdmc", "room", "place", "classroom", "jsmc2",
            "教室", "上课地点", "地点", "cdmcDisplay"};
    private static final String[] K_DAY = {"xqj", "dayOfWeek", "weekday", "xingqi", "weekDay",
            "星期", "day"};
    private static final String[] K_PERIOD = {"jc", "jcs", "jcstr", "periods", "section",
            "节次", "startSection"};
    private static final String[] K_WEEK = {"zcd", "zc", "weeks", "weektext", "周次", "zcmc"};
    private static final String[] K_END = {"jcs2", "endSection", "endPeriod"};

    private static Object pick(Map<String, Object> m, String[] keys) {
        for (String k : keys) {
            Object v = m.get(k);
            if (v != null) {
                String s = String.valueOf(v).trim();
                if (s.length() > 0 && !"null".equals(s)) return v;
            }
        }
        // 大小写不敏感再找一遍（有的系统用 KCMC / XQJ）
        for (Map.Entry<String, Object> e : m.entrySet()) {
            for (String k : keys) {
                if (e.getKey().equalsIgnoreCase(k)) {
                    String s = String.valueOf(e.getValue()).trim();
                    if (s.length() > 0 && !"null".equals(s)) return e.getValue();
                }
            }
        }
        return null;
    }

    /**
     * 从一段 JSON 文本里解析课程。
     * 顶层可以是数组，也可以是 {kbList:[...]} / {data:{...}} 这类包裹结构，会递归找。
     */
    public static ArrayList<HtmlImporter.Item> parse(String jsonText, int periodsPerDay) {
        ArrayList<HtmlImporter.Item> out = new ArrayList<HtmlImporter.Item>();
        if (jsonText == null) return out;
        Object root = parseJson(jsonText);
        collect(root, out, periodsPerDay, 0);
        return HtmlImporter.dedupe(out);
    }

    /** 在一段文本里找所有“像 JSON 的片段”再解析（XHR 记录里可能混着别的接口） */
    public static ArrayList<HtmlImporter.Item> parseAny(String blob, int periodsPerDay) {
        ArrayList<HtmlImporter.Item> out = new ArrayList<HtmlImporter.Item>();
        if (blob == null || blob.length() < 8) return out;
        int i = 0;
        while (i < blob.length()) {
            int a = blob.indexOf('{', i);
            int b = blob.indexOf('[', i);
            int st = a < 0 ? b : (b < 0 ? a : Math.min(a, b));
            if (st < 0) break;
            int end = matchEnd(blob, st);
            if (end > st) {
                Object o = parseJson(blob.substring(st, end + 1));
                collect(o, out, periodsPerDay, 0);
                i = end + 1;
            } else i = st + 1;
        }
        return HtmlImporter.dedupe(out);
    }

    private static int matchEnd(String s, int st) {
        char open = s.charAt(st);
        char close = open == '{' ? '}' : ']';
        int depth = 0;
        boolean inStr = false, esc = false;
        for (int i = st; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inStr) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') inStr = true;
            else if (c == open) depth++;
            else if (c == close) {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    private static void collect(Object o, ArrayList<HtmlImporter.Item> out, int ppd, int depth) {
        if (o == null || depth > 8) return;
        if (o instanceof List) {
            for (Object e : (List<?>) o) collect(e, out, ppd, depth + 1);
            return;
        }
        if (!(o instanceof Map)) return;
        Map<?, ?> mm = (Map<?, ?>) o;
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (Map.Entry<?, ?> e : mm.entrySet()) m.put(String.valueOf(e.getKey()), e.getValue());

        HtmlImporter.Item it = toItem(m, ppd);
        if (it != null) { out.add(it); return; }
        // 不是课程对象，继续往里找（kbList / data / rows / items）
        for (Object v : m.values()) {
            if (v instanceof List || v instanceof Map) collect(v, out, ppd, depth + 1);
        }
    }

    private static HtmlImporter.Item toItem(Map<String, Object> m, int ppd) {
        Object name = pick(m, K_NAME);
        Object day = pick(m, K_DAY);
        Object per = pick(m, K_PERIOD);
        if (name == null || day == null || per == null) return null;
        String n = String.valueOf(name).trim();
        if (n.length() == 0 || n.length() > 60) return null;
        if (n.matches("^[\\d.\\-]+$")) return null;

        int d = HtmlImporter.dayOf(String.valueOf(day));
        if (d <= 0) {
            try { d = (int) Double.parseDouble(String.valueOf(day)); } catch (Exception ignored) {}
        }
        if (d < 1 || d > 7) return null;

        int[] pr = HtmlImporter.periodsOf(String.valueOf(per));
        if (pr == null) return null;
        int sp = Math.max(1, pr[0]);
        int ep = Math.max(sp, pr[1]);
        Object endO = pick(m, K_END);
        if (endO != null) {
            try {
                int e2 = (int) Double.parseDouble(String.valueOf(endO));
                if (e2 >= sp && e2 <= ppd) ep = e2;
            } catch (Exception ignored) {}
        }
        if (ep > ppd) ep = ppd;

        HtmlImporter.Item it = new HtmlImporter.Item();
        it.name = n;
        it.day = d;
        it.start = sp;
        it.end = ep;
        Object t = pick(m, K_TEACHER);
        it.teacher = t == null ? "" : String.valueOf(t).trim();
        Object r = pick(m, K_ROOM);
        it.room = r == null ? "" : String.valueOf(r).trim();
        Object w = pick(m, K_WEEK);
        it.weekSpec = w == null ? "1-30" : weekSpec(w);
        return it;
    }

    /** 周次统一成 App 认的写法：“1-16周”“1,3,5-9周”“1-16周(单)” */
    public static String weekSpec(Object w) {
        String s;
        if (w instanceof List) {
            StringBuilder b = new StringBuilder();
            for (Object e : (List<?>) w) {
                if (b.length() > 0) b.append(',');
                b.append(String.valueOf(e).replaceAll("\\.0$", ""));
            }
            s = b.toString();
        } else {
            s = String.valueOf(w).trim();
        }
        s = s.replace('，', ',').replace('、', ',').replace('；', ',').replace(';', ',');
        s = s.replaceAll("\\s+", "");
        if (s.length() == 0) return "1-30";
        boolean odd = s.contains("单"), even = s.contains("双");
        s = s.replaceAll("[第周()（）单双]", "");
        if (!s.matches("^[\\d,\\-]+$")) return "1-30";
        // “1-16” 这种纯数字区间，补个“周”字，交给上层统一解析
        String out = s;
        if (odd) out += "(单)";
        if (even && !odd) out += "(双)";
        return out;
    }
}
