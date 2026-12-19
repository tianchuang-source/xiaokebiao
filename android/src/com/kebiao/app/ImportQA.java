/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import java.util.ArrayList;
import java.util.TreeSet;

/**
 * 导入体检：在把课程写进课表之前，把“会出错的那种数据”自动修掉并记一条提示。
 * 目的和主流课表 App 一样——导入不能默默丢课、不能把“第3-4节”留在课名里、不能节次越界。
 */
public class ImportQA {

    public static final class Report {
        public final ArrayList<String> warns = new ArrayList<String>();
        public int fixed = 0;
        public int merged = 0;
        public int added = 0;
        public int dup = 0;
    }

    /** 条目上的标记：停 / 调 / 补 / 空。停课不上，其余要看周次决定 */
    public static String tagOf(String name, String note) {
        String t = (name == null ? "" : name) + " " + (note == null ? "" : note);
        if (tagContains(t, "停") || t.contains("停课")) return "停";
        if (tagContains(t, "调") || t.contains("调课")) return "调";
        if (tagContains(t, "补") || t.contains("补课")) return "补";
        return "";
    }

    /** 方括号标签里是否含某个字（不用正则，避免中文括号的字符类转义坑） */
    static boolean tagContains(String s, String word) {
        String opens = "【[［", closes = "】]］";
        int i = 0;
        while (i < s.length()) {
            if (opens.indexOf(s.charAt(i)) >= 0) {
                int j = i + 1, close = -1;
                while (j < s.length() && j - i <= 8) {
                    if (closes.indexOf(s.charAt(j)) >= 0) { close = j; break; }
                    j++;
                }
                if (close > 0) {
                    if (s.substring(i + 1, close).indexOf(word) >= 0) return true;
                    i = close + 1;
                    continue;
                }
            }
            i++;
        }
        return false;
    }

    /** 逐条清洗：越界节次、空周次、课名残留（能从课名里救回的信息先救） */
    public static void clean(ArrayList<Store.Course> list, int periodsPerDay, Report rep) {
        if (list == null) return;
        for (int i = list.size() - 1; i >= 0; i--) {
            Store.Course c = list.get(i);
            if (c == null || c.name == null || c.name.trim().length() == 0) {
                list.remove(i);
                rep.fixed++;
                rep.warns.add("丢掉 1 条没有名字的记录");
                continue;
            }
            String raw = c.name;
            String tag = tagOf(raw, c.note);
            if ("停".equals(tag)) {
                list.remove(i);
                rep.fixed++;
                rep.warns.add("「" + stripTags(raw).trim() + "」是停课，不计入课表");
                continue;
            }
            c.name = Dict.trimName(tidyName(raw));
            if (c.name.length() == 0 || !Dict.nameOk(c.name)) {
                list.remove(i);
                rep.fixed++;
                if (raw.trim().length() > 0) {
                    rep.warns.add("丢弃一条不像课程名的记录：「" + cut(raw.trim()) + "」");
                }
                continue;
            }
            if (c.teacher != null && c.teacher.trim().length() > 0 && !Dict.teacherOk(c.teacher)) {
                rep.warns.add("「" + c.name + "」的教师“" + c.teacher.trim() + "”不像人名，已清空");
                c.teacher = "";
            }
            c.day = Math.max(1, Math.min(7, c.day));
            if (c.room != null) {
                String fr = RoomRule.fix(c.room);
                if (fr.length() == 0 && c.room.trim().length() > 0) {
                    rep.warns.add("「" + c.name + "」的“" + c.room.trim()
                            + "”不是楼名+房间号，已按没有教室处理");
                }
                c.room = fr;
            }

            // 节次越界时，看看课名里那个 “(3-4节)” 才是对的
            int s0 = c.start, e0 = c.end;
            if (c.start < 1 || c.end > periodsPerDay || c.end < c.start) {
                int[] p = inNamePeriods(raw, periodsPerDay);
                if (p != null) {
                    c.start = p[0];
                    c.end = p[1];
                    rep.fixed++;
                    rep.warns.add("「" + c.name + "」节次取自课名里的 " + p[0] + "-" + p[1] + " 节");
                }
            }
            c.start = Math.max(1, Math.min(periodsPerDay, c.start));
            c.end = Math.max(c.start, Math.min(periodsPerDay, c.end));
            if (c.end != e0 && c.start == s0) {
                rep.fixed++;
                rep.warns.add("「" + c.name + "」节次越界，已收到 " + c.start + "-" + c.end + " 节");
            }

            // 周次为空时，从课名残留里救回来
            if (c.weekSpec == null || c.weekSpec.trim().length() == 0) {
                String w = inNameWeeks(raw, periodsPerDay);
                if (w != null) {
                    c.weekSpec = w;
                    rep.fixed++;
                } else {
                    c.weekSpec = "1-16";
                    rep.fixed++;
                    rep.warns.add("「" + c.name + "」没读到周次，先按 1-16 周");
                }
            }
        }
        // 【调】的课不一律丢：覆盖整学期的按它自己的周次正常导入；
        // 只占少数几周的，视为把某几周做临时调整——那几周归它，原课在那些周让位
        splitAdjusted(list, rep);

        int removed = collapse(list);
        if (removed > 0) {
            rep.merged += removed;
            rep.warns.add("合并了 " + removed + " 条重复课程");
        }
    }

    /** 周次字符串 → 周次集合 */
    public static TreeSet<Integer> weekSet(String spec) {
        TreeSet<Integer> set = new TreeSet<Integer>();
        collect(spec, set);
        return set;
    }

    static String weeksToSpec(TreeSet<Integer> set) {
        StringBuilder sb = new StringBuilder();
        for (Integer w : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(w);
        }
        return Ics.compact(sb.toString());
    }

    /**
     * 同名课程里，若有一条覆盖大半个学期、而另一条只落在少数几周且时间/地点不同，
     * 那么后者就是那几周真正的课：原课从这几周里扣掉，避免“同一节两门课”。
     */
    public static void splitAdjusted(ArrayList<Store.Course> list, Report rep) {
        if (list == null || list.size() < 2) return;
        for (int i = 0; i < list.size(); i++) {
            Store.Course wide = list.get(i);
            if (wide == null) continue;
            TreeSet<Integer> wideSet = weekSet(wide.weekSpec);
            if (wideSet.size() < 6) continue;                 // 自己都不到 6 周，不看作“整学期的课”
            for (int j = list.size() - 1; j >= 0 && j < list.size(); j--) {
                if (j == i) continue;
                Store.Course narrow = list.get(j);
                if (narrow == null) continue;
                if (!CourseKey.name(wide.name).equals(CourseKey.name(narrow.name))) continue;
                TreeSet<Integer> nSet = weekSet(narrow.weekSpec);
                if (nSet.isEmpty() || nSet.size() > 4) continue;   // 只处理“少数几周”的调整
                if (!wideSet.containsAll(nSet)) continue;         // 必须落在原课周次之内
                boolean moved = narrow.start != wide.start || narrow.end != wide.end;
                if (!moved) {
                    String r1 = CourseKey.room(wide.room), r2 = CourseKey.room(narrow.room);
                    moved = r1.length() > 0 && r2.length() > 0 && !r1.equals(r2);
                }
                if (!moved) continue;
                TreeSet<Integer> left = new TreeSet<Integer>(wideSet);
                left.removeAll(nSet);
                if (left.isEmpty()) continue;
                wide.weekSpec = weeksToSpec(left);
                wideSet = left;
                rep.fixed++;
                rep.warns.add("「" + wide.name + "」第 " + weeksToSpec(nSet)
                        + " 周被调整到 " + (moved ? "别的时间/地点" : "另行安排") + "，原课已让出这几周");
            }
        }
    }

    static String cut(String s) {
        String n = s.replaceAll("[\\s]+", " ");
        return n.length() <= 24 ? n : n.substring(0, 24) + "…";
    }

    /** 同一天里“节次重叠 + 周次有交集”的两条不能共存，返回处理掉几条 */
    public static int resolveConflicts(ArrayList<Store.Course> list) {
        int fixed = 0;
        for (int day = 1; day <= 7; day++) {
            for (int i = 0; i < list.size(); i++) {
                Store.Course a = list.get(i);
                if (a == null || a.day != day) continue;
                for (int j = list.size() - 1; j > i; j--) {
                    Store.Course b = list.get(j);
                    if (b == null || b.day != day) continue;
                    if (b.end < a.start || b.start > a.end) continue;
                    if (!GluedImporter.weeksCross(a.weekSpec, b.weekSpec)) continue;
                    if (CourseKey.name(a.name).equals(CourseKey.name(b.name))) {
                        a.weekSpec = unionWeeks(a.weekSpec, b.weekSpec);
                        if (a.room == null || a.room.length() == 0) a.room = b.room;
                        if (a.teacher == null || a.teacher.length() == 0) a.teacher = b.teacher;
                        list.remove(j);
                        fixed++;
                        continue;
                    }
                    int sa = weight(a), sb = weight(b);
                    list.remove(sb > sa ? a : b);
                    fixed++;
                }
            }
        }
        return fixed;
    }

    static int weight(Store.Course c) {
        int s = c.name == null ? 0 : c.name.length();
        if (c.room != null && c.room.length() > 0) s += 6;
        if (c.teacher != null && c.teacher.length() > 0) s += 6;
        return s;
    }

    /** 列表内按“同一节课”折叠重复，返回删掉几条 */
    public static int collapse(ArrayList<Store.Course> list) {
        if (list == null) return 0;
        int removed = 0;
        for (int i = 0; i < list.size(); i++) {
            Store.Course a = list.get(i);
            if (a == null) continue;
            for (int j = list.size() - 1; j > i; j--) {
                Store.Course b = list.get(j);
                if (b == null) continue;
                if (CourseKey.same(a, b)) {
                    CourseKey.richer(a, b);
                    list.remove(j);
                    removed++;
                }
            }
        }
        return removed;
    }

    /** 从课名里抓 “(3-4节)” / “第9-10节” */
    static int[] inNamePeriods(String raw, int max) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d{1,2})\\s*[-–—－~～至]\\s*(\\d{1,2})\\s*节").matcher(raw);
        if (m.find()) {
            try {
                int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2));
                if (a >= 1 && b >= a && b <= max) return new int[]{a, b};
            } catch (Exception ignored) {}
        }
        return null;
    }

    /** 从课名里抓 “1-16周” “第1-15周(单)” */
    static String inNameWeeks(String raw, int max) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d{1,2})\\s*[-–—－~～至]\\s*(\\d{1,2})\\s*周\\s*[(（]?([单双])?")
                .matcher(raw);
        if (m.find()) {
            try {
                int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2));
                if (a >= 1 && b >= a && b <= 40) {
                    String p = m.group(3);
                    return a + "-" + b + "周" + (p == null ? "" : "(" + p + ")");
                }
            } catch (Exception ignored) {}
        }
        return null;
    }

    /** 把粘连在课名里的 “(3-4节)1-16周”“★”“【调】” 等清掉 */
    static String tidyName(String raw) {
        String n = raw.trim();
        n = stripTags(n);
        n = n.replaceAll("[（(]\\s*\\d{1,2}\\s*([-–—－~～至]\\s*\\d{1,2})?\\s*节\\s*[)）]", "");
        n = n.replaceAll("\\d{1,2}\\s*[-–—－~～]\\s*\\d{1,2}\\s*节", "");
        n = n.replaceAll("(第?\\d{1,2}(\\s*[-–—－~～至]\\s*\\d{1,2})?\\s*周(\\s*[(（]?[单双][)）]?)?[,，、]?)+", "");
        n = n.replaceAll("[★☆◆■●◎▪▫]+", "");
        n = n.replaceAll("[/／]?\\s*(校区|场地|教师|教学班|学时组成|考核方式)[:：].*$", "");
        n = n.replaceAll("\\s+", " ").trim();
        if (n.length() > 40) n = n.substring(0, 40);
        return n;
    }

    /** 去掉【调】[调]［调］这类方括号标签（不用正则，避免中文括号转义问题） */
    static String stripTags(String s) {
        String opens = "【[［", closes = "】]］";
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            int o = opens.indexOf(s.charAt(i));
            if (o >= 0) {
                int j = i + 1;
                int close = -1;
                while (j < s.length() && j - i <= 8) {
                    int c = closes.indexOf(s.charAt(j));
                    if (c >= 0) { close = j; break; }
                    j++;
                }
                if (close > 0) {
                    String inner = s.substring(i + 1, close);
                    boolean tag = inner.length() <= 3 && inner.matches(".*[调停补改选].*");
                    if (tag) { i = close + 1; continue; }   // 【调】【停课】这类标记才去掉
                    out.append(s.substring(i, close + 1));  // “（双语）”这种正常名字保留
                    i = close + 1;
                    continue;
                }
            }
            out.append(s.charAt(i));
            i++;
        }
        return out.toString();
    }

    /** 解析不到课程时，判断"到底卡在哪一步"，给一句能照做的建议 */
    public static String diagnose(String html, String whyEmpty) {
        if (html == null || html.trim().length() == 0) {
            return "读到的内容是空的（0 字）——文件没存对，或读文件权限被拦。";
        }
        String low = html.toLowerCase();
        if (html.contains("验证码") || low.contains("password") || html.contains("用户登录")
                || html.contains("统一身份认证")) {
            return "这是登录页，登录态已经失效，需要重新登录。";
        }
        int bad = 0;
        for (int i = 0; i < html.length(); i++) if (html.charAt(i) == '\uFFFD') bad++;
        if (html.length() > 400 && bad * 100 / html.length() > 1) {
            return "编码不对：中文大量变成乱码（异常字符约 " + (bad * 100 / html.length())
                    + "%），请另存为 UTF-8 后再导。";
        }
        boolean hasWeek = html.contains("星期") || html.contains("周一") || html.contains("周1")
                || html.contains("星期一");
        if (!hasWeek) {
            return html.contains("课表")
                    ? "源码里有“课表”字样但没有“星期X”，多半复制到的是外层框架页；请在表格内右键“查看框架的源代码”。"
                    : "源码里既没有“星期X”也没有“课表”，这个文件大概不是课表页。";
        }
        if (!low.contains("<table") && !low.contains("<td") && !low.contains("<div")) {
            return "只有文字没有表格结构，可能是纯文本课表；可试试「文本/剪贴板导入」。";
        }
        if (low.contains("<table") || low.contains("<td")) {
            return "有表格也有“星期X”，但每格里没读出“节次+周次”的组合；可能表格用了图片或异步渲染，建议改用「导出PDF」那条路。";
        }
        return "结构没认出来（页面可能用 JS 动态绘制表格），建议改用「导出PDF」或让页面完整显示后再导入。";
    }

    /* ---------------- 合并导入 ---------------- */

    /** 同名 + 同星期 + 同节次 视为同一门课：周次取并集，地点/教师互补 */
    public static Report mergeInto(Store st, ArrayList<Store.Course> list,
                                   boolean clearFirst, int periodsPerDay) {
        Report rep = new Report();
        clean(list, periodsPerDay, rep);
        if (clearFirst) st.courses.clear();

        for (int i = 0; i < list.size(); i++) {
            Store.Course c = list.get(i);
            Store.Course old = null;
            for (int j = 0; j < st.courses.size(); j++) {
                Store.Course x = st.courses.get(j);
                if (CourseKey.same(x, c)) { old = x; break; }
            }
            if (old == null) {
                st.courses.add(c);
                rep.added++;
                continue;
            }
            String union = unionWeeks(old.weekSpec, c.weekSpec);
            boolean changed = !union.equals(normWeeks(old.weekSpec));
            if (old.room == null || old.room.length() == 0) {
                old.room = c.room;
                changed = true;
            }
            if (old.teacher == null || old.teacher.length() == 0) {
                old.teacher = c.teacher;
                changed = true;
            }
            if (changed) {
                old.weekSpec = union;
                rep.merged++;
            } else {
                CourseKey.richer(old, c);
                rep.dup++;
            }
        }
        // 收尾①：课表绝不冲突——同一天同节次且周次有交集，只留一条
        int clash = resolveConflicts(st.courses);
        if (clash > 0) {
            rep.warns.add("清理了 " + clash + " 处时间冲突（同一天同一节不可能有两门课，已按信息更全的一条保留）");
        }
        // 收尾②：整张表再按“同一节课”签名去一次重（多路解析出来的重复都在这清掉）
        int removed = collapse(st.courses);
        if (removed > 0) {
            rep.merged += removed;
            rep.warns.add("合并了 " + removed + " 条重复课程（课名/时间/周数/教室/教师完全一致）");
        }
        // 课程排到第 18 周、但“总周数”还停在 16 周 → 后面几周会整周空白，这里自动补齐
        int maxW = 0;
        for (int j = 0; j < st.courses.size(); j++) {
            Store.WSpec w = Store.parseWeeks(st.courses.get(j).weekSpec);
            if (w != null && !w.weeks.isEmpty()) maxW = Math.max(maxW, w.weeks.last());
        }
        if (maxW > st.totalWeeks) {
            rep.warns.add("有课程排到第 " + maxW + " 周，总周数已从 " + st.totalWeeks
                    + " 周扩到 " + Math.min(30, maxW) + " 周");
            st.totalWeeks = Math.min(30, maxW);
        }
        st.save();
        // 冲突体检：同一天同一节次挤了 3 门以上，多半是解析把格子串了
        for (int d = 1; d <= 7; d++) {
            for (int p = 1; p <= periodsPerDay; p++) {
                int n = 0;
                for (int j = 0; j < st.courses.size(); j++) {
                    Store.Course x = st.courses.get(j);
                    if (x.day == d && p >= x.start && p <= x.end) n++;
                }
                if (n >= 3) {
                    rep.warns.add("周" + Store.WD[d - 1] + " 第" + p + "节 有 " + n + " 门课重叠，请检查是否串格");
                    break;
                }
            }
        }
        return rep;
    }

    public static String unionWeeks(String a, String b) {
        TreeSet<Integer> set = new TreeSet<Integer>();
        collect(a, set);
        collect(b, set);
        if (set.isEmpty()) return a == null || a.length() == 0 ? "1-16" : a;
        StringBuilder sb = new StringBuilder();
        for (Integer w : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(w);
        }
        return Ics.compact(sb.toString());
    }

    private static void collect(String spec, TreeSet<Integer> set) {
        if (spec == null) return;
        Store.WSpec w = Store.parseWeeks(spec);
        if (w != null) set.addAll(w.weeks);
    }

    private static String normWeeks(String spec) {
        TreeSet<Integer> set = new TreeSet<Integer>();
        collect(spec, set);
        if (set.isEmpty()) return spec;
        StringBuilder sb = new StringBuilder();
        for (Integer w : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(w);
        }
        return Ics.compact(sb.toString());
    }
}
