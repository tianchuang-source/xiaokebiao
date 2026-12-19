/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import java.util.TreeSet;

/**
 * 判断“是不是同一节课”。
 *
 * 规则（按用户要求）：课名、星期、节次、周数、场地、教师 全部一致 → 同一节课，只留一条；
 * 其中任何一项不同（比如同课不同周次的换教室条目）→ 保留为两节。
 *
 * 之所以要做“归一化”，是因为同一节课会被多路解析各读一遍，读出来的写法略有差别：
 *   「【调】工程 制图 ★」  vs  「工程制图」
 *   「1-16周」            vs  「1,2,3,…,16」
 *   「西校区 科技楼302」   vs  「科技楼302」
 * 这些都应当认成同一节，否则就会出现重复课程。
 */
public class CourseKey {

    /** 课名归一：去【调】这类标记、★☆、空格、标点 */
    public static String name(String n) {
        if (n == null) return "";
        String s = n;
        s = s.replaceAll("[\\s\\u3000\\u00a0]+", "");
        s = ImportQA.stripTags(s);
        s = s.replaceAll("[★☆◆■●◎▪▫*·•※]+", "");
        s = s.replaceAll("[（(]\\s*[）)]", "");
        s = roman(s);
        s = s.replaceAll("[,，、;；:：。.\\\\/|]+", "");
        if (s.length() > 0 && s.charAt(0) == '【') s = s.substring(1);
        return s.toLowerCase();
    }

    /** 罗马数字统一：大学体育Ⅴ = 大学体育V */
    static String roman(String s) {
        String[][] map = {{"Ⅰ","I"},{"Ⅱ","II"},{"Ⅲ","III"},{"Ⅳ","IV"},{"Ⅴ","V"},
                {"Ⅵ","VI"},{"Ⅶ","VII"},{"Ⅷ","VIII"},{"Ⅸ","IX"},{"Ⅹ","X"},
                {"Ⅺ","XI"},{"Ⅻ","XII"},{"ⅰ","i"},{"ⅴ","v"}};
        for (int i = 0; i < map.length; i++) s = s.replace(map[i][0], map[i][1]);
        return s;
    }

    /** 周数归一：展开成集合，跟写法无关（含单双周） */
    public static String weeks(String spec) {
        TreeSet<Integer> set = new TreeSet<Integer>();
        if (spec != null) {
            Store.WSpec w = Store.parseWeeks(spec);
            if (w != null) {
                for (Integer v : w.weeks) {
                    if (w.parity == 1 && v % 2 == 0) continue;
                    if (w.parity == 2 && v % 2 == 1) continue;
                    set.add(v);
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (Integer v : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(v);
        }
        return sb.toString();
    }

    /** 场地归一：去空格、去校区前缀（西校区/东校区…） */
    public static String room(String r) {
        if (r == null) return "";
        String s = r.replaceAll("[\\s\\u3000\\u00a0@]+", "");
        s = s.replace("西校区", "").replace("东校区", "").replace("南校区", "")
                .replace("北校区", "").replace("新校区", "").replace("校本部", "");
        return s;
    }

    /** 教师归一：去空格和星号 */
    public static String teacher(String t) {
        if (t == null) return "";
        return t.replaceAll("[\\s\\u3000\\u00a0*＊]+", "");
    }

    /** 场地是否“说的是同一个地方”：相同，或一方是另一方的子串（国401 / 西校区国401） */
    public static boolean roomSame(String a, String b) {
        String x = room(a), y = room(b);
        if (x.equals(y)) return true;
        if (x.length() == 0 || y.length() == 0) return true;   // 一方缺失视为可互补
        return x.contains(y) || y.contains(x);
    }

    /** 教师是否“说的是同一位”：相同，或一方缺失 */
    public static boolean teacherSame(String a, String b) {
        String x = teacher(a), y = teacher(b);
        if (x.equals(y)) return true;
        if (x.length() == 0 || y.length() == 0) return true;
        return x.contains(y) || y.contains(x);
    }

    /** 完整签名：课名|星期|节次|周数|场地|教师 */
    public static String sig(String name, int day, int start, int end, String weeks,
                             String room, String teacher) {
        return name(name) + "|" + day + "|" + start + "-" + end + "|" + weeks(weeks)
                + "|" + room(room) + "|" + teacher(teacher);
    }

    public static boolean same(Store.Course a, Store.Course b) {
        if (a == null || b == null) return false;
        if (a.day != b.day || a.start != b.start || a.end != b.end) return false;
        if (!name(a.name).equals(name(b.name))) return false;
        if (!weeks(a.weekSpec).equals(weeks(b.weekSpec))) return false;
        if (!roomSame(a.room, b.room)) return false;
        if (!teacherSame(a.teacher, b.teacher)) return false;
        return true;
    }

    /** 挑信息更全的那条留着 */
    public static void richer(Store.Course keep, Store.Course other) {
        int ks = len(keep.room) + len(keep.teacher) + len(keep.weekSpec) + len(keep.name);
        int os = len(other.room) + len(other.teacher) + len(other.weekSpec) + len(other.name);
        if (os > ks) {
            keep.name = cleanName(other.name);
            keep.room = other.room;
            keep.teacher = other.teacher;
            keep.weekSpec = other.weekSpec;
            if (other.note != null && (keep.note == null || other.note.length() > keep.note.length())) {
                keep.note = other.note;
            }
            keep.color = other.color;
            return;
        }
        if (len(keep.room) == 0) keep.room = other.room;
        if (len(keep.teacher) == 0) keep.teacher = other.teacher;
        if (len(keep.weekSpec) < len(other.weekSpec)) keep.weekSpec = other.weekSpec;
    }

    /** 展示用名字：去掉【调】、★☆ 等标记 */
    public static String cleanName(String n) {
        if (n == null) return "";
        String s = ImportQA.stripTags(n);
        s = s.replaceAll("[★☆◆■●◎▪▫*※]+", "");
        s = s.replaceAll("\\s+", " ").trim();
        return s;
    }

    private static int len(String s) {
        return s == null ? 0 : s.length();
    }
}
