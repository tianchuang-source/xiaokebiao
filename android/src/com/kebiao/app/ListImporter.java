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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 「列表」视图专用解析。教务系统切到“列表”后，页面结构是：
 *   星期 | 节次 | 课表信息
 *   星期一 | 1-2 | 【调】材料科学与工程基础★  周数：1-9周,11-16周 校区:西校区  上课地点：国101  教师：王亚丽 …
 * 这种排版每门课是一个“块”，字段带中文冒号，比表格视图好认得多，优先走这里。
 */
public class ListImporter {

    /** 块里的字段行：带冒号/中文冒号的都算字段，不是课名 */
    private static final String[] FIELDS = {
        "周数", "周次", "开课周次", "上课周次", "校区", "上课地点", "教学地点", "地点",
        "教室", "上课教室", "场地", "教师", "任课教师", "上课教师", "主讲教师", "授课教师",
        "教学班", "考核方式", "选课备注", "课程学时组成", "周学时", "总学时", "学分", "备注",
        "学时", "节次", "上课节次", "时间", "上课时间", "星期"
    };

    /** 周次字段的几种写法（周数 / 周次 / 开课周次…） */
    static final String WEEK_KEYS = "周数|周次|开课周次|上课周次";
    static final String ROOM_KEYS = "上课地点|教学地点|地点|教室|上课教室|场地";
    static final String TEACHER_KEYS = "教师|任课教师|上课教师|主讲教师|授课教师|教师姓名|任课老师|老师";

    public static boolean looksLikeList(String text) {
        if (text == null) return false;
        if (text.indexOf("课表信息") >= 0) return true;
        return Pattern.compile("(周数|周次|开课周次)\\s*[：:]").matcher(text).find();
    }

    public static ArrayList<HtmlImporter.Item> parse(String html, String text, int maxPeriod) {
        return parse(html, text, maxPeriod, null, null);
    }

    /** 带上作息表：只写“上课时间 08:00-09:40”、没写节次时按时间反推节次 */
    public static ArrayList<HtmlImporter.Item> parse(String html, String text, int maxPeriod,
                                                     String[] starts, String[] ends) {
        ArrayList<HtmlImporter.Item> out = new ArrayList<HtmlImporter.Item>();
        if (html != null && html.length() > 20) {
            ArrayList<ArrayList<String>> rows = rows(html);

            // ① 先读“星期”：靠左那一列，跨行合并的格子（rowspan）沿用上一行
            int day = 0;
            int[] dayOfRow = new int[rows.size()];
            for (int r = 0; r < rows.size(); r++) {
                ArrayList<String> cells = rows.get(r);
                int found = 0;
                for (int c = 0; c < cells.size() && found == 0; c++) {
                    String cell = cells.get(c);
                    if (cell.indexOf("周数") >= 0) break;
                    int d = dayOf(cell);
                    if (d > 0 && cell.length() <= 12) found = d;
                }
                if (found > 0) day = found;
                dayOfRow[r] = day;
            }

            // ② 再读“节次”：同一天内的 1-2 节、3-4 节，跨行合并的格子同样沿用上一行
            int start = 0, end = 0;
            int[] startOfRow = new int[rows.size()];
            int[] endOfRow = new int[rows.size()];
            for (int r = 0; r < rows.size(); r++) {
                ArrayList<String> cells = rows.get(r);
                for (int c = 0; c < cells.size(); c++) {
                    String cell = cells.get(c);
                    if (cell.indexOf("周数") >= 0 || cell.indexOf("课表信息") >= 0) continue;
                    int[] pr = periodOf(cell, maxPeriod, starts, ends);
                    if (pr != null) { start = pr[0]; end = pr[1]; break; }
                }
                startOfRow[r] = start;
                endOfRow[r] = end;
            }

            // ③ 最后读“课程具体内容”：按 星期 → 节次 已经定好的位置挂上去
            for (int r = 0; r < rows.size(); r++) {
                if (dayOfRow[r] <= 0 || startOfRow[r] <= 0) continue;
                ArrayList<String> cells = rows.get(r);
                for (int c = 0; c < cells.size(); c++) {
                    String cell = cells.get(c);
                    if (!Pattern.compile("(" + WEEK_KEYS + "|" + ROOM_KEYS + ")\\s*[：:]").matcher(cell).find())
                        continue;
                    parseBlock(cell, dayOfRow[r], startOfRow[r], endOfRow[r], maxPeriod, starts, ends, out);
                }
            }
        }
        if (out.isEmpty() && text != null) {
            // 纯文本兜底：按“第X周…星期…”的顺序推进
            parseBlock(text, 0, 0, 0, maxPeriod, starts, ends, out);
        }
        // 输出按“周一 → 周日、当天从第 1 节起”排好
        java.util.Collections.sort(out, new java.util.Comparator<HtmlImporter.Item>() {
            @Override public int compare(HtmlImporter.Item a, HtmlImporter.Item b) {
                if (a.day != b.day) return a.day - b.day;
                if (a.start != b.start) return a.start - b.start;
                return a.end - b.end;
            }
        });
        return out;
    }

    // ---------- HTML 结构化 ----------

    private static ArrayList<ArrayList<String>> rows(String html) {
        ArrayList<ArrayList<String>> out = new ArrayList<ArrayList<String>>();
        String low = html.toLowerCase();
        int i = 0;
        while (true) {
            int tr = low.indexOf("<tr", i);
            if (tr < 0) break;
            int trEnd = low.indexOf(">", tr);
            int trClose = low.indexOf("</tr", trEnd < 0 ? tr : trEnd);
            if (trEnd < 0) break;
            String seg = trClose > 0 ? html.substring(trEnd + 1, trClose)
                    : html.substring(trEnd + 1);
            ArrayList<String> cells = new ArrayList<String>();
            int p = 0;
            String sLow = seg.toLowerCase();
            while (true) {
                int td = sLow.indexOf("<td", p);
                if (td < 0) break;
                int tdEnd = sLow.indexOf(">", td);
                int tdClose = sLow.indexOf("</td", tdEnd < 0 ? td : tdEnd);
                if (tdEnd < 0) break;
                String inner = tdClose > 0 ? seg.substring(tdEnd + 1, tdClose)
                        : seg.substring(tdEnd + 1);
                cells.add(toText(inner));
                p = tdClose > 0 ? tdClose + 5 : sLow.length();
            }
            if (!cells.isEmpty()) out.add(cells);
            i = trClose > 0 ? trClose + 5 : trEnd + 1;
        }
        return out;
    }

    /** 表格单元格 → 逐行文本（<br> 和 </div> 都当换行，字段之间留空格） */
    static String toText(String h) {
        if (h == null) return "";
        String s = h;
        s = Pattern.compile("(?i)<br\\s*/?>").matcher(s).replaceAll("\n");
        s = Pattern.compile("(?i)</(div|p|li|span|a|b|strong|em|td|tr|h\\d)>").matcher(s).replaceAll("\n");
        s = Pattern.compile("(?i)<[^>]+>").matcher(s).replaceAll(" ");
        s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
             .replace("&gt;", ">").replace("&quot;", "\"");
        s = s.replace('\u00a0', ' ').replace('\u3000', ' ');
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') { sb.append('\n'); continue; }
            if (c == ' ') {
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ' '
                        && sb.charAt(sb.length() - 1) != '\n') sb.append(' ');
                continue;
            }
            sb.append(c);
        }
        return sb.toString().trim();
    }

    private static String join(ArrayList<String> cells) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(cells.get(i));
        }
        return sb.toString();
    }

    static int dayOf(String s) {
        if (s == null) return 0;
        String[] w = {"一", "二", "三", "四", "五", "六", "日"};
        for (int i = 0; i < w.length; i++) {
            if (s.indexOf("星期" + w[i]) >= 0) return i + 1;
            if (s.indexOf("周" + w[i]) >= 0) return i + 1;
        }
        if (s.indexOf("星期天") >= 0) return 7;
        return 0;
    }

    /** 节次：1-2 / 1~2 / 单节 3；只在“纯节次”的短文本里认，避免把“第17周”当节次 */
    static int[] periodOf(String s, int maxPeriod) {
        return periodOf(s, maxPeriod, null, null);
    }

    static int[] periodOf(String s, int maxPeriod, String[] starts, String[] ends) {
        if (s == null) return null;
        String joined = s.replaceAll("([0-9])\\s*[-~—]\\s*\\n\\s*([0-9])", "$1-$2");
        String[] lines = joined.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].trim().replace(" ", "");
            if (t.length() == 0 || t.length() > 9) continue;
            if (t.indexOf("周") >= 0 || t.indexOf("星") >= 0) continue;
            // “1-2节”“第1-2节”都要认（各校写法不同）
            String tt = t.replace("节", "").replace("第", "");
            Matcher m = Pattern.compile("^(\\d{1,2})[-~—至](\\d{1,2})$").matcher(tt);
            if (m.matches()) {
                int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2));
                if (a >= 1 && b >= a && b <= maxPeriod) return new int[]{a, b};
            }
            if (tt.matches("^\\d{1,2}$")) {
                int a = Integer.parseInt(tt);
                if (a >= 1 && a <= maxPeriod) return new int[]{a, a};
            }
        }
        // 这一格没写节次，但写了时间（08:00-09:40）：按作息表反推节次
        if (starts != null && ends != null) {
            int[] byT = TimeMap.periods(joined, starts, ends, maxPeriod);
            if (byT != null) return byT;
        }
        return null;
    }

    // ---------- 块解析 ----------

    /** 一个“课表信息”格子里可能挤了多门课，按“周数”重新切块 */
    static void parseBlock(String block, int day, int start, int end, int maxPeriod,
                           ArrayList<HtmlImporter.Item> out) {
        parseBlock(block, day, start, end, maxPeriod, null, null, out);
    }

    static void parseBlock(String block, int day, int start, int end, int maxPeriod,
                           String[] starts, String[] ends, ArrayList<HtmlImporter.Item> out) {
        ArrayList<String> chunks = splitCourses(block);
        String last = null;
        for (int i = 0; i < chunks.size(); i++) {
            HtmlImporter.Item it = parseOne(chunks.get(i), day, start, end, maxPeriod, starts, ends, last);
            if (it != null) { out.add(it); last = it.name; }
        }
    }

    /** 切块：每次遇到一条新的“课名行”（挨着后面的 周数：）就另起一门 */
    static ArrayList<String> splitCourses(String block) {
        ArrayList<String> out = new ArrayList<String>();
        String[] lines = block.split("\n");
        StringBuilder cur = new StringBuilder();
        boolean curHasWeeks = false;
        for (int i = 0; i < lines.length; i++) {
            String ln = lines[i].trim();
            if (ln.length() == 0) continue;
            if (isJunkLine(ln)) continue;
            boolean field = isFieldLine(ln);
            boolean newWeeks = Pattern.compile("(" + WEEK_KEYS + ")\\s*[：:]").matcher(ln).find();
            if (!field && curHasWeeks && looksLikeName(ln) || (newWeeks && curHasWeeks)) {
                out.add(cur.toString());
                cur.setLength(0);
                curHasWeeks = false;
            }
            if (cur.length() > 0) cur.append('\n');
            cur.append(ln);
            if (newWeeks || ln.indexOf("周数") >= 0) curHasWeeks = true;
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    /** 页面顶部的说明文字（课表标题/学号/图例/筛选说明），不是课 */
    static boolean isJunkLine(String ln) {
        if (ln == null) return true;
        String t = ln.trim();
        if (t.length() == 0) return true;
        if (t.indexOf("学号") >= 0 || t.indexOf("课表") >= 0) return true;
        if (t.indexOf("待筛选") >= 0 || t.indexOf("已选上") >= 0) return true;
        if (t.indexOf("红色斜体") >= 0) return true;
        if (t.matches("^注\\s*[：:].*")) return true;
        if (t.matches("^\\d{4}\\s*[-–—]\\s*\\d{4}.*")) return true;          // 2026-2027学年…
        if (t.matches("^第?\\d+\\s*学期.*")) return true;
        if (t.indexOf("★-") >= 0 || t.indexOf("■-") >= 0
                || t.indexOf("◆-") >= 0 || t.indexOf("☆-") >= 0) return true;   // 图例
        return false;
    }

    static boolean isFieldLine(String ln) {
        if (ln.indexOf('：') >= 0 || ln.indexOf(':') >= 0) return true;
        for (int i = 0; i < FIELDS.length; i++) {
            if (ln.startsWith(FIELDS[i])) return true;
        }
        return false;
    }

    static boolean looksLikeName(String ln) {
        if (ln.length() < 2 || ln.length() > 40) return false;
        if (ln.indexOf("★") >= 0 || ln.indexOf("☆") >= 0) return true;
        String t = ImportQA.stripTags(ln).trim();
        if (t.length() < 2) return false;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fa5') return true;
        }
        return false;
    }

    static HtmlImporter.Item parseOne(String chunk, int day, int start, int end, int maxPeriod,
                                      String defaultName) {
        return parseOne(chunk, day, start, end, maxPeriod, null, null, defaultName);
    }

    static HtmlImporter.Item parseOne(String chunk, int day, int start, int end, int maxPeriod,
                                      String[] starts, String[] ends, String defaultName) {
        boolean hasWeek = Pattern.compile("(" + WEEK_KEYS + ")\\s*[：:]").matcher(chunk).find();
        boolean hasRoom = Pattern.compile("(" + ROOM_KEYS + ")\\s*[：:]").matcher(chunk).find();
        boolean hasTime = Pattern.compile("(时间)\\s*[：:]").matcher(chunk).find();
        if (!hasWeek && !hasRoom && !hasTime) return null;
        return parseOne2(chunk, day, start, end, maxPeriod, starts, ends, defaultName);
    }

    static HtmlImporter.Item parseOne2(String chunk, int day, int start, int end, int maxPeriod,
                                      String defaultName) {
        return parseOne2(chunk, day, start, end, maxPeriod, null, null, defaultName);
    }

    static HtmlImporter.Item parseOne2(String chunk, int day, int start, int end, int maxPeriod,
                                      String[] starts, String[] ends, String defaultName) {
        HtmlImporter.Item it = new HtmlImporter.Item();
        String[] lines = chunk.split("\n");

        // 课名：第一行（去掉 ★、方括号标记）
        String name = defaultName == null ? "" : defaultName;
        for (int i = 0; i < lines.length && name.length() == 0; i++) {
            String ln = lines[i].trim();
            if (isJunkLine(ln)) continue;
            String head = untilField(ln);
            if (head.length() == 0) head = ln;
            head = ImportQA.stripTags(head).replace("★", "").replace("☆", "").trim();
            if (head.length() == 0 || isFieldLine(head)) continue;
            if (!Dict.nameOk(Dict.trimName(head))) continue;      // 标题/学号/图例都过不了这一关
            name = head;
        }
        if (name.length() == 0) return null;
        name = Dict.trimName(name);
        if (name.length() == 0) return null;
        it.name = name;

        // 周数
        Matcher w = Pattern.compile("(?:" + WEEK_KEYS + ")\\s*[：:]\\s*([^\\n]+)").matcher(chunk);
        if (w.find()) {
            String spec = readWeeks(untilField(w.group(1)));
            if (spec != null) it.weekSpec = spec;
        }
        if (it.weekSpec == null) it.weekSpec = "1-16";

        // 地点（必须是“楼名+房间号”，交给 RoomRule 判定）
        Matcher rm = Pattern.compile("(?:" + ROOM_KEYS + ")\\s*[：:]\\s*([^\\n]+)").matcher(chunk);
        if (rm.find()) it.room = RoomRule.fix(untilField(rm.group(1)));
        if (it.room == null) it.room = "";

        // 教师
        Matcher tm = Pattern.compile("(?:" + TEACHER_KEYS + ")\\s*[：:]\\s*([^\\n]+)").matcher(chunk);
        if (tm.find()) {
            String t = untilField(tm.group(1)).replaceAll("\\s+", "");
            if (Dict.teacherOk(t)) it.teacher = t;
        }
        if (it.teacher == null) it.teacher = "";

        // 节次：块里若写着“节次 1-2”以它为准
        Matcher pm = Pattern.compile("(?:节次|上课节次)\\s*[：:]\\s*(\\d{1,2})\\s*[-~—]\\s*(\\d{1,2})").matcher(chunk);
        int s = start, e = end;
        if (pm.find()) {
            s = Integer.parseInt(pm.group(1));
            e = Integer.parseInt(pm.group(2));
        }
        // 只写了上课时间（08:00-09:40）：按作息表反推节次
        if (s < 1 || e < s) {
            Matcher timeM = Pattern.compile("(?:上课时间|时间)\\s*[：:]\\s*([^\\n]+)").matcher(chunk);
            if (timeM.find()) {
                int[] byT = TimeMap.periods(timeM.group(1), starts, ends, maxPeriod);
                if (byT != null) { s = byT[0]; e = byT[1]; }
            }
        }
        if (s < 1 || e < s) return null;
        it.start = s;
        it.end = Math.min(maxPeriod, e);
        it.day = day;
        return it;
    }

    /** 一段字段值可能和后面的字段挤在一行：截到下一个“字段：”之前 */
    static String untilField(String s) {
        if (s == null) return "";
        String t = s.trim();
        int best = t.length();
        for (int i = 0; i < FIELDS.length; i++) {
            String key = FIELDS[i];
            int from = 0;
            while (true) {
                int at = t.indexOf(key, from);
                if (at < 0) break;
                int after = at + key.length();
                if (after < t.length() && (t.charAt(after) == '：' || t.charAt(after) == ':')) {
                    if (at < best) best = at;
                    break;
                }
                from = after;
            }
        }
        return t.substring(0, best).trim();
    }

    /** “1-9周,11-16周” / “1-16周(单)” / “第3-4周” → 课程周次串 */
    static String readWeeks(String s) {
        if (s == null) return null;
        String t = untilField(s).replace(" ", "").replace("第", "").replace("周", "");
        int cut = t.indexOf("校区");
        if (cut > 0) t = t.substring(0, cut);
        Matcher m = Pattern.compile("([0-9]{1,2}(?:[-~—][0-9]{1,2})?(?:[（(][单双][)）])?)").matcher(t);
        TreeSet<Integer> set = new TreeSet<Integer>();
        boolean odd = false, even = false, hasParity = false;
        StringBuilder raw = new StringBuilder();
        while (m.find()) {
            String g = m.group(1);
            if (raw.length() > 0) raw.append(',');
            raw.append(g);
            String digits = g.replaceAll("[^0-9\\-~—]", "");
            boolean o = g.indexOf("单") >= 0, ev = g.indexOf("双") >= 0;
            if (o) { odd = true; hasParity = true; }
            if (ev) { even = true; hasParity = true; }
            int dash = digits.indexOf('-');
            if (dash < 0) dash = digits.indexOf('~');
            if (dash < 0) dash = digits.indexOf('—');
            try {
                if (dash > 0) {
                    int a = Integer.parseInt(digits.substring(0, dash));
                    int b = Integer.parseInt(digits.substring(dash + 1));
                    for (int k = a; k <= b && k <= 30; k++) {
                        if (o && k % 2 == 0) continue;
                        if (ev && k % 2 == 1) continue;
                        set.add(k);
                    }
                } else if (digits.length() > 0) {
                    int a = Integer.parseInt(digits);
                    if (o && a % 2 == 0) continue;
                    if (ev && a % 2 == 1) continue;
                    set.add(a);
                }
            } catch (Exception ignore) {
            }
        }
        if (set.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (Integer k : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(k);
        }
        String out = Ics.compact(sb.toString());
        if (hasParity && odd && !even) out = out + "(单)";
        if (hasParity && even && !odd) out = out + "(双)";
        return out;
    }
}
