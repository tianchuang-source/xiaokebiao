/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * iCalendar(.ics) 互通：主流课表软件（WakeUp、超级课程表、系统日历）都支持。
 * 导出按周次展开为一个个 VEVENT；导入时按日期反推第几周、星期几、第几节。
 */
public class Ics {

    /* ---------------- 导出 ---------------- */

    public static String export(Store st) {
        StringBuilder sb = new StringBuilder();
        sb.append("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n")
                .append("PRODID:-//Kebiao//CN\r\nCALSCALE:GREGORIAN\r\n")
                .append("X-WR-CALNAME:").append(st.term).append("\r\n");

        for (int i = 0; i < st.courses.size(); i++) {
            Store.Course c = st.courses.get(i);
            int sp = Math.max(1, Math.min(st.periodsPerDay, c.start));
            int ep = Math.max(sp, Math.min(st.periodsPerDay, c.end));
            String t1 = st.timeStart[sp - 1], t2 = st.timeEnd[ep - 1];
            if (t1 == null || t1.length() < 4) continue;

            Store.WSpec w = Store.parseWeeks(c.weekSpec);
            for (Integer wk : w.weeks) {
                Calendar d = st.dateOf(wk, c.day);
                String uid = c.day + "-" + sp + "-" + wk + "-" + Math.abs(c.name.hashCode());
                sb.append("BEGIN:VEVENT\r\n")
                        .append("UID:").append(uid).append("@kebiao\r\n")
                        .append("DTSTAMP:20260101T000000Z\r\n")
                        .append("DTSTART:").append(stamp(d, t1)).append("\r\n");
                if (t2 != null && t2.length() >= 4) {
                    sb.append("DTEND:").append(stamp(d, t2)).append("\r\n");
                }
                sb.append("SUMMARY:").append(esc(c.name)).append("\r\n");
                if (c.room != null && c.room.length() > 0) {
                    sb.append("LOCATION:").append(esc(c.room)).append("\r\n");
                }
                StringBuilder de = new StringBuilder();
                if (c.teacher != null && c.teacher.length() > 0) de.append("教师：").append(c.teacher);
                de.append(" 第").append(sp).append("-").append(ep).append("节");
                de.append(" 周次：").append(c.weekSpec);
                if (c.note != null && c.note.length() > 0) de.append(" ").append(c.note);
                sb.append("DESCRIPTION:").append(esc(de.toString())).append("\r\n")
                        .append("END:VEVENT\r\n");
            }
        }
        sb.append("END:VCALENDAR\r\n");
        return sb.toString();
    }

    private static String stamp(Calendar d, String hm) {
        int h = 0, m = 0;
        try {
            String[] p = hm.trim().replace('：', ':').split(":");
            h = Integer.parseInt(p[0].trim());
            m = Integer.parseInt(p[1].trim());
        } catch (Exception ignored) { }
        return String.format("%04d%02d%02dT%02d%02d00",
                d.get(Calendar.YEAR), d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH), h, m);
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                .replace("\n", "\\n");
    }

    private static String unesc(String s) {
        if (s == null) return "";
        return s.replace("\\n", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\");
    }

    /* ---------------- 导入 ---------------- */

    private static final Pattern P_DTSTART = Pattern.compile("DTSTART[^:]*:(\\d{8}T\\d{6}Z?)");
    private static final Pattern P_DTEND = Pattern.compile("DTEND[^:]*:(\\d{8}T\\d{6}Z?)");

    public static ArrayList<Store.Course> parse(String text, Store st) {
        ArrayList<Store.Course> out = new ArrayList<Store.Course>();
        if (text == null) return out;
        String s = text.replace("\r\n", "\n").replace("\r", "\n");
        // 处理折行（长属性续行以空格开头）
        s = s.replaceAll("\n[ \t]", "");

        int idx = 0;
        while (true) {
            int a = s.indexOf("BEGIN:VEVENT", idx);
            if (a < 0) break;
            int b = s.indexOf("END:VEVENT", a);
            if (b < 0) break;
            String blk = s.substring(a, b);
            idx = b + 5;

            String summary = field(blk, "SUMMARY");
            String location = field(blk, "LOCATION");
            String desc = field(blk, "DESCRIPTION");
            Matcher ms = P_DTSTART.matcher(blk);
            if (summary == null || summary.length() == 0 || !ms.find()) continue;

            Calendar d = parseStamp(ms.group(1));
            if (d == null) continue;
            int week = st.weekOf(d);
            if (week < 1 || week > st.totalWeeks) week = Math.max(1, Math.min(st.totalWeeks, week));
            int day = (d.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1;

            int sp = periodOf(st, timeOf(ms.group(1)), true);
            int ep = sp;
            Matcher me = P_DTEND.matcher(blk);
            if (me.find()) ep = Math.max(sp, periodOf(st, timeOf(me.group(1)), false));
            if (sp < 1) continue;

            Store.Course c = find(out, summary, day, sp, ep);
            if (c == null) {
                c = new Store.Course(unesc(summary), day, sp, ep, "");
                c.room = location == null ? "" : unesc(location);
                c.teacher = teacherOf(desc);
                c.note = "";
                c.color = Store.PALETTE[Math.abs(c.name.hashCode()) % Store.PALETTE.length];
                c.weekSpec = "";
                out.add(c);
            }
            if (c.weekSpec.length() == 0) c.weekSpec = String.valueOf(week);
            else c.weekSpec = c.weekSpec + "," + week;
        }
        for (int i = 0; i < out.size(); i++) {
            out.get(i).weekSpec = compact(out.get(i).weekSpec);
        }
        return out;
    }

    private static Store.Course find(ArrayList<Store.Course> list, String name, int day, int sp, int ep) {
        for (int i = 0; i < list.size(); i++) {
            Store.Course c = list.get(i);
            if (c.day == day && c.start == sp && c.end == ep && c.name.equals(unesc(name))) return c;
        }
        return null;
    }

    private static String field(String blk, String key) {
        Matcher m = Pattern.compile("(?m)^" + key + "([;:][^\\n]*)").matcher(blk);
        if (!m.find()) return null;
        String line = m.group(1);
        int p = line.indexOf(':');
        return p >= 0 ? line.substring(p + 1).trim() : null;
    }

    private static Calendar parseStamp(String v) {
        try {
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(Integer.parseInt(v.substring(0, 4)),
                    Integer.parseInt(v.substring(4, 6)) - 1,
                    Integer.parseInt(v.substring(6, 8)),
                    Integer.parseInt(v.substring(9, 11)),
                    Integer.parseInt(v.substring(11, 13)), 0);
            return c;
        } catch (Exception e) {
            return null;
        }
    }

    private static String timeOf(String v) {
        return v.substring(9, 11) + ":" + v.substring(11, 13);
    }

    /** 时间 → 第几节：开始时间取最近的节次起点，结束时间取最近的节次终点 */
    private static int periodOf(Store st, String hm, boolean start) {
        int best = -1, bestDiff = 24 * 60;
        for (int i = 0; i < st.periodsPerDay; i++) {
            String t = start ? st.timeStart[i] : st.timeEnd[i];
            if (t == null || t.length() < 4) continue;
            int diff = Math.abs(min(t) - min(hm));
            if (diff < bestDiff) { bestDiff = diff; best = i + 1; }
        }
        return bestDiff <= 40 ? best : (start ? 1 : best);
    }

    private static int min(String hm) {
        try {
            String[] p = hm.trim().replace('：', ':').split(":");
            return Integer.parseInt(p[0].trim()) * 60 + Integer.parseInt(p[1].trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static String teacherOf(String desc) {
        if (desc == null) return "";
        Matcher m = Pattern.compile("教师[:：]\\s*([^\\s;；,，]+)").matcher(unesc(desc));
        return m.find() ? m.group(1) : "";
    }

    /** "1,2,3,5,6" → "1-3,5-6" */
    public static String compact(String spec) {
        TreeSet<Integer> set = new TreeSet<Integer>();
        String[] p = spec.split("[,，]");
        for (String x : p) {
            x = x.trim();
            if (x.length() == 0) continue;
            try { set.add(Integer.parseInt(x)); } catch (Exception ignored) { }
        }
        if (set.isEmpty()) return "1-16";
        // 全是同一奇偶且跨度够大（比如 1~16 的单周）时，写成 "1-15周(单)" 更清楚
        if (set.size() >= 3) {
            boolean allOdd = true, allEven = true;
            for (Integer w : set) {
                if (w % 2 == 0) allOdd = false; else allEven = false;
            }
            int first = set.first(), last = set.last();
            if ((allOdd || allEven) && last - first >= 4
                    && set.size() == ((last - first) / 2 + 1)) {
                return first + "-" + last + "周" + (allOdd ? "(单)" : "(双)");
            }
        }
        StringBuilder sb = new StringBuilder();
        Integer last = null, first = null;
        for (Integer w : set) {
            if (first == null) { first = w; last = w; continue; }
            if (w == last + 1) { last = w; continue; }
            if (sb.length() > 0) sb.append(',');
            sb.append(first.equals(last) ? String.valueOf(first) : first + "-" + last);
            first = w; last = w;
        }
        if (first != null) {
            if (sb.length() > 0) sb.append(',');
            sb.append(first.equals(last) ? String.valueOf(first) : first + "-" + last);
        }
        return sb.toString();
    }
}
