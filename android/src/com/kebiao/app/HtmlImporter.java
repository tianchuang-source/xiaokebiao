/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从教务系统课表页面（HTML 表格）里提取课程。
 * 纯 Java 实现，不依赖 Android，便于在桌面上回归测试。
 *
 * 支持的常见排版：
 *  - 正方教务：首列“第1-2节”，其后每列一个“星期X”，单元格里是 课程名/教师/周次/地点（用 <br> 分隔）
 *  - 强智/URP：首列“1..12”，单元格用 rowspan 合并小节
 */
public class HtmlImporter {

    public static class Item {
        public String name = "";
        public String teacher = "";
        public String room = "";
        public String weekSpec = "1-30";
        public String note = "";
        public int day = 1, start = 1, end = 1;
    }

    private static final Pattern ROW = Pattern.compile("<tr[^>]*>(.*?)</tr>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern CELL = Pattern.compile("<t([dh])([^>]*)>(.*?)</t[dh]>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern ROOM = Pattern.compile(
            "楼|室|馆|场|厅|中心|机房|实验|基地|校区|教\\s*\\d|[A-Za-z]\\d{3}|\\d{3,4}号?");
    private static final Pattern TEACHER = Pattern.compile(
            "^[\\u4e00-\\u9fa5]{2,4}([、,，/／ ]{1}[\\u4e00-\\u9fa5]{2,4}){0,5}$");
    /** 表头/图例文字，绝不是课程 */
    private static final Pattern LEGEND = Pattern.compile(
            "^(实验内容|消耗耗材|仪器设备.*|实验人员|实验时间.*|实验房间.*|实验场地.*|场地校.*|"
                    + "备注|说明|提示|合计|小计|周学时|总学时|学分|考核方式|选课备注|打印时间)$");
    /** 单元格里“课程名”之后的正文起点：(5-6节) / 3-4节 / 第13周 / 1-16周 */
    private static final Pattern BODY_START = Pattern.compile(
            "[（(]\\s*\\d{1,2}\\s*([-–—~至]\\s*\\d{1,2})?\\s*节"
                    + "|\\d{1,2}\\s*[-–—~]\\s*\\d{1,2}\\s*节"
                    + "|第\\s*\\d{1,2}\\s*周"
                    + "|\\d{1,2}\\s*[-–—~]\\s*\\d{1,2}\\s*周");
    /** 周次串 */
    private static final Pattern WEEKTOK = Pattern.compile(
            "第?\\d{1,2}(\\s*[-–—－~～﹘至]\\s*\\d{1,2})?\\s*周"
                    + "(\\s*[(（]\\s*[单双]\\s*(周)?\\s*[)）]|\\s*[单双]\\s*周)?"
                    + "(\\s*[,，、;；]\\s*第?\\d{1,2}(\\s*[-–—－~～﹘至]\\s*\\d{1,2})?\\s*周"
                    + "(\\s*[(（]?\\s*[单双]\\s*(周)?\\s*[)）]?)?)*");
    /** 单元格里自己写的节次：(5-6节) / 第9-10节 / 3-4节 */
    private static final Pattern IN_CELL_PERIOD = Pattern.compile(
            "[（(]?\\s*第?\\s*(\\d{1,2})\\s*[-–—－~～﹘至,、]\\s*(\\d{1,2})\\s*节");
    private static final Pattern IN_CELL_ONE = Pattern.compile(
            "第\\s*(\\d{1,2})\\s*节");
    private static final String SEP = "---SEP---";
    /** 一天最多 12 节（App 的节次上限）。解析结果一律收敛到这个范围，
     *  否则“13-14 节”这种脏数据会画到表格外面、甚至下标越界。 */
    static final int MAX_PERIOD = 12;

    private static class Cell {
        String text = "";
        int rowspan = 1, colspan = 1;
    }

    private static class Row {
        final ArrayList<Cell> cells = new ArrayList<Cell>();
    }

    /* ---------------- 入口 ---------------- */

    /** 多路识别：表格结构 + 逐表、表格文字分列、页面文字分列，结果并集去重 */
    public static ArrayList<Item> parseAll(String html, String text) {
        return parseAll(html, text, null, null);
    }

    /**
     * 同上，但带上用户设置的作息表：页面只写“08:00-09:40”这种时间、没写“第1-2节”时，
     * 按作息表反推节次（比按行号往后数可靠，有午休/大课间也不会错位）。
     */
    public static ArrayList<Item> parseAll(String html, String text, String[] starts, String[] ends) {
        ArrayList<Item> out = parseHtml(html, starts, ends);
        // 竖表（一行一门课：课程/星期/节次/周次/教师/地点）单独走列名对齐
        out = union(out, parseListTable(html, starts, ends));
        out = union(out, parseGridText(toText(html == null ? "" : html), starts, ends));
        out = union(out, parseGridText(text, starts, ends));
        out = union(out, parseCardText(text, starts, ends));
        return dedupe(out);
    }

    /** 按作息表把时间段换成节次；没有时间或没有作息表就返回 null */
    static int[] byTime(String text, String[] starts, String[] ends) {
        if (starts == null || ends == null) return null;
        return TimeMap.periods(text, starts, ends, MAX_PERIOD);
    }

    /**
     * 卡片/列表式课表（不是表格）：一行里带“周三 3-4节”，
     * 上一行是课名，后面几行是周次/地点/教师。很多新版教务的“课表详情”就是这种。
     */
    public static ArrayList<Item> parseCardText(String txt) {
        return parseCardText(txt, null, null);
    }

    public static ArrayList<Item> parseCardText(String txt, String[] starts, String[] ends) {
        ArrayList<Item> out = new ArrayList<Item>();
        if (txt == null) return out;
        String[] lines = txt.replace('\u00a0', ' ').split("\n");
        for (int i = 0; i < lines.length; i++) {
            String head = lines[i].trim();
            if (head.isEmpty()) continue;
            if (head.length() > 24) continue;
            int day = dayOf(head);
            int[] pr = periodsOf(head);
            if (pr == null) pr = byTime(head, starts, ends);      // “周三 08:00-09:40”
            if (day <= 0 || pr == null) continue;
            if (!head.matches(".*(星期|周|礼拜)[一二三四五六日天].*")) continue;

            ArrayList<String> body = new ArrayList<String>();
            // 行内还带其它信息（周次/地点）先收进来
            String rest = head.replaceAll("(星期|周|礼拜)[一二三四五六日天]", " ")
                    .replaceAll("第?\\d{1,2}\\s*[-–—－~～至]\\s*\\d{1,2}\\s*节", " ")
                    .replaceAll("\\d{1,2}[:：]\\d{2}([-—–~～]\\d{1,2}[:：]\\d{2})?", " ").trim();
            if (rest.length() > 0 && rest.length() < 60) body.add(rest);
            for (int j = i + 1; j < lines.length && j <= i + 5; j++) {
                String s = lines[j].trim();
                if (s.isEmpty()) break;
                if (dayOf(s) > 0 && periodsOf(s) != null) break;
                body.add(s);
            }
            // 课名：往上找第一行“像课名”的
            String name = null;
            for (int k = i - 1; k >= 0 && k >= i - 2; k--) {
                String s = lines[k].trim();
                if (s.isEmpty()) continue;
                if (dayOf(s) > 0 && periodsOf(s) != null) break;
                if (looksLikeCourseName(s)) { name = s; break; }
            }
            if (name == null) continue;
            ArrayList<String> g = new ArrayList<String>();
            g.add(name);
            for (int k = 0; k < body.size(); k++) g.add(body.get(k));
            Item it = group(g, day, pr[0], pr[1]);
            if (it != null) out.add(it);
        }
        return dedupe(out);
    }

    /** 合并两批结果，同一门课（星期+节次+课名）只留信息更全的那条 */
    static ArrayList<Item> union(ArrayList<Item> a, ArrayList<Item> b) {
        ArrayList<Item> out = new ArrayList<Item>(a);
        if (b == null) return out;
        for (int i = 0; i < b.size(); i++) {
            Item n = b.get(i);
            Item hit = null;
            for (int j = 0; j < out.size(); j++) {
                Item o = out.get(j);
                if (o.day == n.day && o.start == n.start && o.end == n.end
                        && o.name.equals(n.name)) { hit = o; break; }
            }
            if (hit == null) { out.add(n); continue; }
            if (hit.room.length() == 0) hit.room = n.room;
            if (hit.teacher.length() == 0) hit.teacher = n.teacher;
            if (hit.note.length() == 0) hit.note = n.note;
            if (hit.weekSpec.length() < n.weekSpec.length()) hit.weekSpec = n.weekSpec;
        }
        return out;
    }

    public static ArrayList<Item> parseHtml(String raw) {
        return parseHtml(raw, null, null);
    }

    public static ArrayList<Item> parseHtml(String raw, String[] starts, String[] ends) {
        ArrayList<Item> out = new ArrayList<Item>();
        if (raw == null) return out;
        String html = cleanDocument(raw);

        // 页面上常有导航表、图例表、课表表混在一起，行号/列号会互相干扰：
        // 逐张表单独解析，取识别出课程最多的那张；再把别的表里独有的课补上
        ArrayList<String> tabs = splitTables(html);
        for (int i = 0; i < tabs.size(); i++) {
            ArrayList<Item> r = parseTable(tabs.get(i), starts, ends);
            if (r.size() > out.size()) out = r;
            else if (!r.isEmpty()) out = union(out, r);
        }
        if (tabs.isEmpty()) return parseTable(html, starts, ends);
        return out;
    }

    /** 用 <table>…</table> 配对切分（支持嵌套计数） */
    static ArrayList<String> splitTables(String html) {
        ArrayList<String> out = new ArrayList<String>();
        String low = html.toLowerCase();
        int i = 0;
        while (true) {
            int st = low.indexOf("<table", i);
            if (st < 0) break;
            int depth = 0, j = st;
            int end = -1;
            while (true) {
                int a = low.indexOf("<table", j);
                int b = low.indexOf("</table", j);
                if (b < 0) break;
                if (a >= 0 && a < b) { depth++; j = a + 6; continue; }
                depth--;
                j = b + 7;
                int gt = low.indexOf('>', b);
                j = gt > 0 ? gt + 1 : b + 7;
                if (depth <= 0) { end = j; break; }
            }
            if (end < 0) break;
            out.add(html.substring(st, end));
            i = end;
        }
        return out;
    }

    static ArrayList<Item> parseTable(String html) {
        return parseTable(html, null, null);
    }

    static ArrayList<Item> parseTable(String html, String[] starts, String[] ends) {
        ArrayList<Item> out = new ArrayList<Item>();

        ArrayList<Row> rows = new ArrayList<Row>();
        Matcher rm = ROW.matcher(html);
        while (rm.find()) {
            Row row = new Row();
            Matcher cm = CELL.matcher(rm.group(1));
            while (cm.find()) {
                Cell c = new Cell();
                String attrs = cm.group(2) == null ? "" : cm.group(2);
                c.rowspan = Math.max(1, Math.min(20, attr(attrs, "rowspan")));
                c.colspan = Math.max(1, Math.min(8, attr(attrs, "colspan")));
                c.text = toText(cm.group(3));
                row.cells.add(c);
            }
            if (!row.cells.isEmpty()) rows.add(row);
        }
        if (rows.isEmpty()) return out;

        // 找表头（星期X 所在行），按出现顺序记下 7 天
        int headerIdx = -1;
        ArrayList<Integer> dayList = null;
        for (int i = 0; i < rows.size(); i++) {
            ArrayList<Integer> ds = dayList(rows.get(i));
            if (ds != null) { headerIdx = i; dayList = ds; break; }
        }
        if (headerIdx < 0 || dayList == null) {
            // 没有“星期表头”：再试转置表（星期在行首、节次在表头，URP/新教务常见）
            return parseTransposedTable(rows, starts, ends);
        }

        // 表格实际列宽（总和），天数按“最右侧 N 列”对齐：
        // 教务表格左侧常有多余的“上午/下午”分组列，不能按表头列号硬对
        int nCols = 0;
        for (Row row : rows) {
            int w = 0;
            for (Cell cell : row.cells) w += cell.colspan;
            nCols = Math.max(nCols, w);
        }
        int offset = Math.max(0, nCols - dayList.size());

        boolean[][] occ = new boolean[rows.size()][nCols + 2];
        int lastEnd = 0;

        for (int r = headerIdx + 1; r < rows.size(); r++) {
            Row row = rows.get(r);
            if (row.cells.isEmpty()) continue;

            ArrayList<int[]> cols = new ArrayList<int[]>();
            ArrayList<Cell> list = new ArrayList<Cell>();
            int c = 0;
            for (Cell cell : row.cells) {
                while (c < nCols && occ[r][c]) c++;
                if (c >= nCols) break;
                int cs = Math.min(cell.colspan, nCols - c);
                int rs = Math.min(cell.rowspan, rows.size() - r);
                for (int dr = 0; dr < rs; dr++)
                    for (int dc = 0; dc < cs; dc++) occ[r + dr][c + dc] = true;
                cols.add(new int[]{c, rs});
                list.add(cell);
                c += cs;
            }

            // 本行节次：优先取“第1-2节”这类标签
            int sp = 0, ep = 0, labelIdx = -1;
            for (int i = 0; i < list.size() && i <= 1; i++) {
                String lt = list.get(i).text == null ? "" : list.get(i).text.trim();
                if (lt.length() > 16) continue;          // 课程格子不会这么短
                int[] pr = periodsOf(lt);
                if (pr != null) { sp = pr[0]; ep = pr[1]; labelIdx = i; break; }
            }
            if (labelIdx < 0) {
                // 行首有时是时间而不是节次（“08:00-09:40”）：按作息表换算，别按行号硬数
                int[] tp = list.isEmpty() ? null : byTime(list.get(0).text, starts, ends);
                if (tp != null) {
                    sp = tp[0];
                    ep = tp[1];
                    labelIdx = 0;
                } else {
                    sp = lastEnd + 1;
                    ep = sp;
                }
            }
            lastEnd = Math.max(lastEnd, ep);

            for (int i = 0; i < list.size(); i++) {
                if (i == labelIdx) continue;
                int col = cols.get(i)[0];
                int rs = cols.get(i)[1];
                int day = col >= offset && col - offset < dayList.size() ? dayList.get(col - offset) : 0;
                if (day <= 0) continue;
                String txt = list.get(i).text;
                String flat = txt.trim();
                if (flat.isEmpty() || isSeparator(flat)) continue;
                int endP = ep > sp ? ep : Math.max(sp, sp + rs - 1);
                parseCell(txt, day, sp, endP, out);
            }
        }
        return dedupe(out);
    }

    /* ---------------- 表格结构 ---------------- */

    /**
     * 退化方案：只剩纯文本（页面 innerText）时，按 tab 分列还原课表。
     * 有的学校课表在 iframe / 异步渲染里，拿不到 table 标签，但文字是对的。
     */
    public static ArrayList<Item> parseGridText(String txt) {
        return parseGridText(txt, null, null);
    }

    public static ArrayList<Item> parseGridText(String txt, String[] starts, String[] ends) {
        ArrayList<Item> out = new ArrayList<Item>();
        if (txt == null) return out;
        String t = txt.replace('\u00a0', ' ');
        String[] lines = t.split("\n");

        int[][] dayCols = null;
        int hi = -1;
        for (int i = 0; i < Math.min(lines.length, 120); i++) {
            String[] cols = lines[i].split("\t");
            ArrayList<int[]> pairs = new ArrayList<int[]>();
            for (int c = 0; c < cols.length; c++) {
                int d = dayOf(cols[c]);
                if (d > 0) pairs.add(new int[]{d, c});
            }
            if (pairs.size() >= 4) {
                dayCols = pairs.toArray(new int[pairs.size()][]);
                hi = i;
                break;
            }
        }
        if (dayCols == null) return parseTransposed(lines, starts, ends);

        int sp = 0, ep = 0, lastEnd = 0;
        ArrayList<String> row = null;
        for (int i = hi + 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.trim().isEmpty()) continue;
            String[] cols = line.split("\t");
            int[] pr = cols.length > 0 ? periodsOf(cols[0]) : null;
            if (pr == null && cols.length > 0) pr = byTime(cols[0], starts, ends);
            // 以 tab 开头 = 同一行里某些单元格的续行（单元格内 <br> 造成的），按列合并
            if (row != null && cols.length > 1 && cols[0].trim().isEmpty()) {
                for (int c = 0; c < cols.length && c < row.size(); c++) {
                    String piece = cols[c].trim();
                    if (piece.isEmpty()) continue;
                    String had = row.get(c);
                    row.set(c, had == null || had.trim().isEmpty() ? piece : had + "\n" + piece);
                }
                continue;
            }
            if (pr != null || cols.length >= dayCols.length) {
                if (row != null && sp > 0) flushRow(row, dayCols, sp, ep, out);
                row = new ArrayList<String>();
                for (int c = 0; c < cols.length; c++) row.add(cols[c]);
                if (pr != null) { sp = pr[0]; ep = pr[1]; }
                else { sp = lastEnd + 1; ep = sp; }
                lastEnd = Math.max(lastEnd, ep);
            } else if (row != null) {
                // 单元格里换行造成的续行，并回本行最后一个非空列
                int idx = row.size() - 1;
                while (idx > 0 && row.get(idx).trim().isEmpty()) idx--;
                if (idx >= 0) row.set(idx, row.get(idx) + "\n" + line);
            }
        }
        if (row != null && sp > 0) flushRow(row, dayCols, sp, ep, out);
        return dedupe(out);
    }

    /**
     * 转置表：星期在行首、节次在表头（URP / 部分新教务的“按周课表”就是这么排的）。
     * 只在上面的“星期表头”路子失败时才走这里。
     */
    private static ArrayList<Item> parseTransposed(String[] lines, String[] starts, String[] ends) {
        ArrayList<Item> out = new ArrayList<Item>();
        int hi = -1;
        int[] ps = null, pe = null;
        for (int i = 0; i < Math.min(lines.length, 80); i++) {
            String[] cols = lines[i].split("\t");
            if (cols.length < 4) continue;
            int[] xs = new int[cols.length], xe = new int[cols.length];
            int n = 0;
            for (int c = 0; c < cols.length; c++) {
                int[] pr = periodsOf(cols[c]);
                if (pr == null) pr = byTime(cols[c], starts, ends);
                if (pr != null && pr[0] > 0) { xs[c] = pr[0]; xe[c] = Math.max(pr[0], pr[1]); n++; }
            }
            if (n >= 3) { hi = i; ps = xs; pe = xe; break; }
        }
        if (hi < 0) return out;

        for (int i = hi + 1; i < lines.length; i++) {
            String[] cols = lines[i].split("\t");
            if (cols.length < 2) continue;
            int day = dayOf(cols[0]);
            if (day <= 0) continue;
            for (int c = 1; c < cols.length && c < ps.length; c++) {
                if (ps[c] <= 0) continue;
                String s = cols[c].trim();
                if (s.isEmpty() || isSeparator(s)) continue;
                parseCell(s, day, ps[c], pe[c], out);
            }
        }
        return dedupe(out);
    }

    /**
     * 转置表：每一行是「星期X + 各节的课」，表头一行是「第1-2节 / 第3-4节 …」。
     * 只在常规（星期在表头）识别失败时才走，避免把正常课表读错。
     */
    private static ArrayList<Item> parseTransposedTable(ArrayList<Row> rows,
                                                        String[] starts, String[] ends) {
        ArrayList<Item> out = new ArrayList<Item>();
        if (rows == null) return out;

        // 表头：至少 3 个格子能认出节次
        int hi = -1;
        int[] ps = null, pe = null;
        for (int r = 0; r < rows.size(); r++) {
            Row row = rows.get(r);
            if (row.cells.size() < 3) continue;
            int[] xs = new int[row.cells.size()], xe = new int[row.cells.size()];
            int n = 0;
            for (int c = 0; c < row.cells.size(); c++) {
                String t = row.cells.get(c).text == null ? "" : row.cells.get(c).text.trim();
                int[] pr = t.length() <= 18 ? periodsOf(t) : null;
                if (pr == null && t.length() <= 18) pr = byTime(t, starts, ends);
                if (pr != null && pr[0] > 0) { xs[c] = pr[0]; xe[c] = Math.max(pr[0], pr[1]); n++; }
            }
            if (n >= 3) { hi = r; ps = xs; pe = xe; break; }
        }
        if (hi < 0 || ps == null) return out;

        int dayRows = 0;
        for (int r = hi + 1; r < rows.size(); r++) {
            Row row = rows.get(r);
            if (row.cells.isEmpty()) continue;
            String first = row.cells.get(0).text == null ? "" : row.cells.get(0).text.trim();
            int day = first.length() <= 10 ? dayOf(first) : 0;
            if (day <= 0) continue;
            dayRows++;
            for (int c = 1; c < row.cells.size() && c < ps.length; c++) {
                if (ps[c] <= 0) continue;
                String s2 = row.cells.get(c).text;
                if (s2 == null) continue;
                s2 = s2.trim();
                if (s2.isEmpty() || isSeparator(s2)) continue;
                parseCell(s2, day, ps[c], pe[c], out);
            }
        }
        // 太少说明这根本不是课表（比如只有一行“星期一 …”的说明文字），别乱认
        if (dayRows < 2) out.clear();
        return dedupe(out);
    }

    private static void flushRow(ArrayList<String> row, int[][] dayCols, int sp, int ep,
                                 ArrayList<Item> out) {
        if (row == null || sp <= 0) return;
        for (int k = 0; k < dayCols.length; k++) {
            int day = dayCols[k][0], c = dayCols[k][1];
            if (c >= row.size()) continue;
            String s = row.get(c);
            if (s == null) continue;
            s = s.trim();
            if (s.isEmpty() || isSeparator(s)) continue;
            parseCell(s, day, sp, ep, out);
        }
    }

    private static int attr(String attrs, String key) {
        Matcher m = Pattern.compile(key + "\\s*=\\s*[\"']?(\\d+)", Pattern.CASE_INSENSITIVE).matcher(attrs);
        return m.find() ? parseInt(m.group(1), 1) : 1;
    }

    private static ArrayList<Integer> dayList(Row row) {
        ArrayList<Integer> ds = new ArrayList<Integer>();
        for (Cell cell : row.cells) {
            int d = dayOf(cell.text);
            if (d > 0) ds.add(d);
        }
        return ds.size() >= 4 ? ds : null;
    }

    /** 单元格是否是“周一/星期一/一” */
    static int dayOf(String s) {
        if (s == null) return 0;
        String t = s.replaceAll("\\s", "");
        Matcher m = Pattern.compile("(星期|周|礼拜)([一二三四五六日天])").matcher(t);
        if (m.find()) return dayIdx(m.group(2));
        // “星期1 / 周1 / 星期 7”
        Matcher m2 = Pattern.compile("(星期|周|礼拜)\\s*([1-7])\\b").matcher(t);
        if (m2.find()) return parseInt(m2.group(2), 0);
        if (t.matches("[一二三四五六日天]")) return dayIdx(t);
        // 英文表头：Mon / Monday / TUE. / Mon(12/07)
        String e = t.toUpperCase();
        String[][] en = {{"MON", "1"}, {"TUE", "2"}, {"WED", "3"}, {"THU", "4"}, {"FRI", "5"},
                {"SAT", "6"}, {"SUN", "7"}};
        for (int i = 0; i < en.length; i++) {
            if (e.startsWith(en[i][0])) return parseInt(en[i][1], 0);
        }
        if (t.matches("\\d{1,2}/\\d{1,2}.*")) {
            // “12/07” 这种日期型表头：交给日期差判断，这里不处理
            return 0;
        }
        return 0;
    }

    private static int dayIdx(String cn) {
        if ("一".equals(cn)) return 1;
        if ("二".equals(cn)) return 2;
        if ("三".equals(cn)) return 3;
        if ("四".equals(cn)) return 4;
        if ("五".equals(cn)) return 5;
        if ("六".equals(cn)) return 6;
        return 7;
    }

    /** “第1-2节” / “第1-2节 08:00-09:40” / “3,4” / “5” / “3-4节” → {3,4} */
    static int[] periodsOf(String label) {
        if (label == null) return null;
        String s = label.replaceAll("\\s", "").replace('\u00a0', ' ');
        s = s.replaceAll("(星期|周|礼拜)[一二三四五六日天]", "");  // “周三 1-2节”先去掉星期
        // 节次格里常带上课时间，先把时间切掉；切完变空说明这就是时间列
        s = s.replaceAll("\\d{1,2}[:：]\\d{2}([-—–~]\\d{1,2}[:：]\\d{2})?", "");
        if (s.length() == 0) return null;
        if (s.contains("周") && !s.contains("节")) return null;  // “1-16周”是周次，不是节次
        if (s.contains("上午") || s.contains("下午") || s.contains("晚上")) return null;
        s = cnNum(s);
        s = s.replaceAll("第|节|小节|大节|小", "");
        Matcher m = Pattern.compile("(\\d+)\\s*[-—–－~～﹘至,、]\\s*(\\d+)").matcher(s);
        if (m.find()) {
            int a = parseInt(m.group(1), 0), b = parseInt(m.group(2), 0);
            if (a >= 1 && b >= a) return new int[]{a, Math.min(b, 16)};
        }
        Matcher m2 = Pattern.compile("(\\d+)").matcher(s);
        if (m2.find()) {
            int a = parseInt(m2.group(1), 0);
            if (a >= 1 && a <= 16) return new int[]{a, a};
        }
        return null;
    }

    /** 罗马数字 Ⅰ…Ⅻ → 1…12（部分教务系统的节次用罗马数字） */
    static String roman(String s) {
        String r = s;
        String[] rn = {"Ⅻ", "Ⅺ", "Ⅹ", "Ⅸ", "Ⅷ", "Ⅶ", "Ⅵ", "Ⅴ", "Ⅳ", "Ⅲ", "Ⅱ", "Ⅰ"};
        for (int i = 0; i < rn.length; i++) r = r.replace(rn[i], String.valueOf(12 - i));
        return r;
    }

    private static String cnNum(String s) {
        String[][] t = {
                {"十二", "12"}, {"十一", "11"}, {"十", "10"},
                {"九", "9"}, {"八", "8"}, {"七", "7"}, {"六", "6"}, {"五", "5"},
                {"四", "4"}, {"三", "3"}, {"二", "2"}, {"一", "1"}
        };
        String r = s;
        for (String[] p : t) r = r.replace(p[0], p[1]);
        return r;
    }

    /* ---------------- 单元格内容 ---------------- */

    static void parseCell(String text, int day, int sp, int ep, ArrayList<Item> out) {
        String[] raw = text.split("\n");
        ArrayList<String> lines = new ArrayList<String>();
        for (String l : raw) {
            String s0 = l.trim();
            if (SEP.equals(s0)) { lines.add(SEP); continue; }
            String s = cleanIcons(s0);
            if (s.isEmpty()) continue;
            lines.add(isSeparator(s) ? SEP : s);
        }
        ArrayList<String> cur = new ArrayList<String>();
        ArrayList<ArrayList<String>> groups = new ArrayList<ArrayList<String>>();
        for (int i = 0; i < lines.size(); i++) {
            String s = lines.get(i);
            if (SEP.equals(s)) {
                if (!cur.isEmpty()) { groups.add(cur); cur = new ArrayList<String>(); }
                continue;
            }
            // 有的学校同一格里排了两门课，中间只隔一个空行（没有分隔线）：
            // “课名 / 周次 / 课名 / 周次” —— 在第二门课名处断开，否则第二门会被吞掉
            if (!cur.isEmpty() && hasWeek(cur) && i + 1 < lines.size()
                    && isWeekLine(lines.get(i + 1)) && !isWeekLine(s)
                    && !isSeparator(s) && looksLikeCourseName(s)) {
                groups.add(cur);
                cur = new ArrayList<String>();
            }
            cur.add(s);
        }
        if (!cur.isEmpty()) groups.add(cur);

        for (ArrayList<String> g : groups) {
            Item it = group(g, day, sp, ep);
            if (it != null) out.add(it);
        }
    }

    private static boolean hasWeek(ArrayList<String> g) {
        for (int i = 0; i < g.size(); i++) if (findWeeks(g.get(i)) != null) return true;
        return false;
    }

    private static boolean isWeekLine(String s) {
        return s != null && s.length() <= 20 && findWeeks(s) != null
                && !s.matches(".*\\d{1,2}:\\d{2}.*");
    }

    /** 去掉行首行尾的图标/装饰符（正方新版每个字段前面都有 ⏱📍👤🏠📚💡📊） */
    static String cleanIcons(String s) {
        if (s == null) return "";
        String r = s.replaceAll("^[^\\u4e00-\\u9fa5A-Za-z0-9(（\\u2160-\\u216B]+", "");
        r = r.replaceAll("[^\\u4e00-\\u9fa5A-Za-z0-9)）%。\\u2160-\\u216B]+$", "");
        return r.trim();
    }

    /** 像课程名：4 个以上汉字，不含地方/教师/节次/周次这类词 */
    private static boolean looksLikeCourseName(String s) {
        if (s == null) return false;
        String t = s.replaceAll("\\s", "");
        if (t.length() < 4 || t.length() > 30) return false;
        if (!t.matches("[\\u4e00-\\u9fa5A-Za-z0-9()（）ⅤⅥⅦⅡⅢⅠ\\-]+")) return false;
        String[] bad = {"校区", "楼", "室", "馆", "场", "教师", "老师", "周", "节", "学分", "学时"};
        for (int i = 0; i < bad.length; i++) if (t.contains(bad[i])) return false;
        return true;
    }

    private static Item group(ArrayList<String> g, int day, int sp, int ep) {
        if (g.isEmpty()) return null;

        // 第一行可能把「课程名 + (5-6节)1-15周…」黏在一起，先切开
        String firstLine = cleanIcons(g.get(0));
        String namePart = firstLine;
        StringBuilder body = new StringBuilder();
        Matcher bm = BODY_START.matcher(firstLine);
        if (bm.find() && bm.start() > 0) {
            namePart = firstLine.substring(0, bm.start());
            body.append(firstLine.substring(bm.start())).append('\n');
        }
        for (int i = 1; i < g.size(); i++) body.append(g.get(i)).append('\n');
        String bodyText = body.toString();

        // 【调】【重修】这类标记：从名字里拿出来放进备注
        StringBuilder tags = new StringBuilder();
        Matcher tag = Pattern.compile("[【\\[［]([^】\\]］]{1,4})[】\\]］]").matcher(namePart);
        while (tag.find()) {
            if (tags.length() > 0) tags.append(' ');
            tags.append(tag.group(1));
        }
        String name = tag.replaceAll("");
        name = cleanName(name).replaceAll("[★☆◆■●◎]+$", "").trim();
        if (name.length() < 2) return null;
        if (LEGEND.matcher(name).matches()) return null;      // 「实验内容 / 消耗耗材」这类表头
        if (looksLikeLabel(name)) return null;

        Item it = new Item();
        it.day = day;
        // 正方常把“第1-2节”写在每个课程格子里，比行标签更可信
        int[] own = inCellPeriod(bodyText.length() > 0 ? bodyText : firstLine);
        if (own != null) {
            it.start = own[0];
            it.end = Math.max(own[0], own[1]);
        } else {
            it.start = sp;
            it.end = Math.max(sp, ep);
        }
        it.name = name;
        it.note = tags.toString();

        // 场地 / 教师：优先读「/场地:xxx /教师:yyy」这种带标签的写法
        Matcher rm = Pattern.compile("[/／]?\\s*(?:场地|地点|教室|上课地点)[:：]\\s*([^/／\\n]+)").matcher(bodyText);
        if (rm.find()) it.room = rm.group(1).trim();
        Matcher tm = Pattern.compile("[/／]?\\s*教师[:：]\\s*([^/／\\n]+)").matcher(bodyText);
        if (tm.find()) it.teacher = tm.group(1).trim();

        // 没有标签就按行猜
        if (it.room.isEmpty() || it.teacher.isEmpty()) {
            String[] lines = bodyText.split("\n");
            for (int i = 0; i < lines.length; i++) {
                String s = lines[i].trim();
                if (s.isEmpty()) continue;
                if (s.contains("场地") || s.contains("教师") || s.contains("教学班")
                        || s.contains("学时") || s.contains("备注")
                        || s.contains("考核") || s.contains("组成") || s.contains("周")) continue;
                if (it.room.isEmpty() && ROOM.matcher(s).find() && s.length() <= 24) {
                    it.room = s;
                    continue;
                }
                if (it.teacher.isEmpty() && TEACHER.matcher(s).matches()) it.teacher = s;
            }
        }

        // 纯文字课表（iframe innerText / 复制粘贴）里，一门课常被压成一行：
        // “高等数学A 张建国 1-16周 教三楼201” —— 空格就是字段边界，再去掉周次后逐个认。
        if (it.room.isEmpty() || it.teacher.isEmpty()) {
            String rest = bodyText
                    .replaceAll(WEEKTOK.pattern(), " ")
                    .replaceAll("[（(]\\s*\\d{1,2}\\s*[-–—~至]\\s*\\d{1,2}\\s*节\\s*[)）]", " ")
                    .replace("节", " ");
            String[] toks = rest.split("[\\s/／,，;；|]+");
            for (int i = 0; i < toks.length; i++) {
                String tok = toks[i].trim();
                if (tok.length() == 0 || tok.length() > 24) continue;
                if (it.room.isEmpty() && ROOM.matcher(tok).find()) { it.room = tok; continue; }
                if (it.teacher.isEmpty() && TEACHER.matcher(tok).matches()) it.teacher = tok;
            }
        }
        // 课名后面黏着教师名（单行写法）：把末尾 2-4 个汉字拆成教师
        if (it.teacher.isEmpty() && it.name.indexOf(' ') > 0) {
            String[] ps = it.name.split("\\s+");
            String tail = ps[ps.length - 1];
            if (ps.length >= 2 && tail.matches("[\\u4e00-\\u9fa5]{2,4}") && !isSubjectWord(tail)) {
                StringBuilder nb = new StringBuilder();
                for (int i = 0; i < ps.length - 1; i++) {
                    if (nb.length() > 0) nb.append(' ');
                    nb.append(ps[i]);
                }
                it.name = nb.toString();
                it.teacher = tail;
            }
        }

        // 周次：整段里找，找不到再退回整行
        String weeks = findWeeks(bodyText);
        if (weeks == null) weeks = findWeeks(firstLine);
        if (weeks == null) {
            // 没有周次信息：只有确实带场地/教师节次的才算课程，图例一律丢掉
            if (it.room.isEmpty() && it.teacher.isEmpty()) return null;
            weeks = "1-30";
        } else if (!weeks.matches(".*[（(]\\s*[单双]\\s*[)）].*")) {
            // “单双周”= 每周都上，不能加成“双周”；只有明确写单/双周才加后缀
            boolean both = bodyText.contains("单双周") || bodyText.contains("单双");
            if (!both) {
                boolean odd = bodyText.contains("单周"), even = bodyText.contains("双周");
                if (odd && !even) weeks = weeks + "单";
                else if (even && !odd) weeks = weeks + "双";
            }
        }
        it.weekSpec = weeks;

        // 节次收敛到 1–12，越界的脏数据直接丢掉
        if (it.start < 1) it.start = 1;
        if (it.end > MAX_PERIOD) it.end = MAX_PERIOD;
        if (it.end < it.start) it.end = it.start;
        if (it.start > MAX_PERIOD) return null;

        // “西校区”这类被误判成教师的，挪回地点
        if (it.room.isEmpty() && (it.teacher.contains("校区") || it.teacher.contains("楼")
                || it.teacher.contains("室") || it.teacher.contains("区"))) {
            it.room = it.teacher;
            it.teacher = "";
        }
        return it;
    }

    /** 常见学科词：不能被当成教师名拆走 */
    private static boolean isSubjectWord(String s) {
        String[] w = {"英语", "数学", "物理", "化学", "体育", "思政", "历史", "地理", "生物",
                "语文", "高数", "线代", "概论", "原理", "实验", "设计", "基础", "技术",
                "工程", "材料", "力学", "导论", "听说", "读写", "翻译"};
        for (int i = 0; i < w.length; i++) if (w[i].equals(s)) return true;
        return false;
    }

    /** 单元格内自带的节次，如 (5-6节) / 第9-10节 / 第5节；没有则 null */
    static int[] inCellPeriod(String s) {
        if (s == null) return null;
        String t = s.replaceAll("\\d{1,2}[:：]\\d{2}([-—–~～]\\d{1,2}[:：]\\d{2})?", " ");
        Matcher m = IN_CELL_PERIOD.matcher(t);
        while (m.find()) {
            int a = parseInt(m.group(1), 0), b = parseInt(m.group(2), 0);
            if (a >= 1 && b >= a && b <= 16) return new int[]{a, b};
        }
        Matcher m2 = IN_CELL_ONE.matcher(t);
        if (m2.find()) {
            int a = parseInt(m2.group(1), 0);
            if (a >= 1 && a <= 16) return new int[]{a, a};
        }
        return null;
    }

    /** 从一段文字里抽周次，如 1-16周 / 1-8,10-16周 / 2-12周(双) / 第13周 */
    static String findWeeks(String s) {
        if (s == null) return null;
        // “单双周”= 每周都上：先把这层意思摘掉，否则会被后面的单/双周判断误判成“单周”
        String norm = s.replace("单双周", "全周").replace("单双", "全")
                .replace('\u00a0', ' ').replace('（', '(').replace('）', ')');
        Matcher m = WEEKTOK.matcher(norm);
        String best = null;
        while (m.find()) {
            String w = m.group().trim();
            if (w.length() >= 2 && (best == null || w.length() > best.length())) best = w;
        }
        if (best == null) return null;
        return best.replace('(', '(').replace(')', ')');
    }

    static boolean isWeek(String s) {
        return s.contains("周") && s.matches(".*\\d.*");
    }

    static boolean isSeparator(String s) {
        return s.matches("^[-–—－_=*·\\.。~～﹘─━═※＊…\\s]{2,}$");
    }

    /** 名字是“第1-2节”“08:00”“1-16周”这种表头/备注式文字，不是课程 */
    static boolean looksLikeLabel(String s) {
        String t = s.replaceAll("\\s", "");
        if (t.matches("^第?\\d{1,2}([-—~]\\d{1,2})?[节小]?$")) return true;
        if (t.matches("^\\d{1,2}:\\d{2}([-—~]\\d{1,2}:\\d{2})?$")) return true;
        if (t.matches("^(上午|下午|晚上|中午|早晨)$")) return true;
        if (t.matches(".*\\d.*周.*")) return true;       // 纯周次串
        if (LEGEND.matcher(t).matches()) return true;
        return false;
    }

    static String cleanName(String s) {
        String r = s.trim();
        r = r.replaceAll("^(课程|课程名称|名称)[:：]", "");
        r = r.replaceAll("^\\d{1,2}[、.．)）]\\s*", "");
        r = r.replaceAll("[*＊]+$", "");
        return r.trim();
    }

    /* ---------------- 竖表：一行一门课 ---------------- */

    /**
     * 有的教务系统（强智的“课表列表”、部分学校的查询结果页）不是“星期×节次”的网格，
     * 而是一行一门课：课程名称 | 星期 | 节次 | 周次 | 教师 | 地点。
     * 这种表按列名对齐直接读，比套网格解析稳。
     */
    static ArrayList<Item> parseListTable(String html) {
        return parseListTable(html, null, null);
    }

    static ArrayList<Item> parseListTable(String html, String[] starts, String[] ends) {
        ArrayList<Item> out = new ArrayList<Item>();
        if (html == null) return out;
        ArrayList<String> tables = splitTables(html);
        for (String tb : tables) {
            ArrayList<Row> rows = new ArrayList<Row>();
            Matcher rm = ROW.matcher(tb);
            while (rm.find()) {
                Row row = new Row();
                Matcher cm = CELL.matcher(rm.group(1));
                while (cm.find()) {
                    Cell c = new Cell();
                    c.text = toText(cm.group(3));
                    row.cells.add(c);
                }
                if (!row.cells.isEmpty()) rows.add(row);
            }
            if (rows.size() < 2) continue;

            // 找列头行：同时出现“课程”和“节次”、并且还有星期/周次字样
            int hi = -1;
            int[] col = null;
            for (int i = 0; i < Math.min(rows.size(), 6); i++) {
                ArrayList<Cell> cs = rows.get(i).cells;
                int cName = -1, cDay = -1, cPer = -1, cWeek = -1, cTea = -1, cRoom = -1;
                for (int j = 0; j < cs.size(); j++) {
                    String t = cs.get(j).text.replaceAll("\\s", "");
                    if (t.length() > 8) continue;
                    if (cName < 0 && t.matches(".*(课程名称|课程名|课程|科目).*")) cName = j;
                    else if (cDay < 0 && t.matches(".*(星期|周几|上课日).*")) cDay = j;
                    else if (cPer < 0 && t.matches(".*(节次|节).*")) cPer = j;
                    else if (cWeek < 0 && t.matches(".*(周次|周数|上课周).*")) cWeek = j;
                    else if (cTea < 0 && t.matches(".*(教师|老师|任课).*")) cTea = j;
                    else if (cRoom < 0 && t.matches(".*(地点|教室|场地|上课地点).*")) cRoom = j;
                }
                if (cName >= 0 && (cDay >= 0 || cPer >= 0)) {
                    hi = i;
                    col = new int[]{cName, cDay, cPer, cWeek, cTea, cRoom};
                    break;
                }
            }
            if (hi < 0) continue;

            for (int r = hi + 1; r < rows.size(); r++) {
                ArrayList<Cell> cs = rows.get(r).cells;
                String name = at(cs, col[0]);
                if (name.length() == 0) continue;
                int day = col[1] >= 0 ? dayOf(at(cs, col[1])) : 0;
                if (day <= 0) day = numDay(at(cs, col[1]));
                int[] pr = col[2] >= 0 ? periodsOf(at(cs, col[2])) : null;
                if (pr == null && col[2] >= 0) pr = byTime(at(cs, col[2]), starts, ends);
                if (day < 1 || day > 7 || pr == null) continue;
                String nm = cleanName(name);
                if (nm.length() < 2 || nm.length() > 40) continue;
                if (LEGEND.matcher(nm).matches()) continue;
                Item it = new Item();
                it.name = nm;
                it.day = day;
                it.start = Math.max(1, Math.min(MAX_PERIOD, pr[0]));
                it.end = Math.min(MAX_PERIOD, Math.max(it.start, pr[1]));
                it.weekSpec = col[3] >= 0 ? weekSpec(at(cs, col[3])) : "1-30";
                it.teacher = col[4] >= 0 ? at(cs, col[4]) : "";
                it.room = col[5] >= 0 ? at(cs, col[5]) : "";
                out.add(it);
            }
        }
        return dedupe(out);
    }

    private static String at(ArrayList<Cell> cs, int i) {
        if (i < 0 || i >= cs.size()) return "";
        String s = cs.get(i).text;
        return s == null ? "" : s.trim();
    }

    /** 列里的“星期”值可能写成 3 / 周三 / 星期三 */
    private static int numDay(String s) {
        if (s == null) return 0;
        Matcher m = Pattern.compile("^\\s*([1-7])\\s*$").matcher(s);
        return m.find() ? parseInt(m.group(1), 0) : 0;
    }

    /** 列里的周次：“1-16周” / “1-16” / “1-8,10-16周(双)” */
    static String weekSpec(String s) {
        if (s == null) return "1-30";
        String t = s.replaceAll("\\s", "");
        Matcher m = WEEKTOK.matcher(t);
        if (m.find()) return m.group();
        boolean odd = t.contains("单"), even = t.contains("双");
        String n = t.replaceAll("[^\\d,\\-]", "");
        if (n.length() == 0) return "1-30";
        return n + (odd ? "(单)" : even ? "(双)" : "");
    }

    /* ---------------- 清洗 ---------------- */

    static String cleanDocument(String html) {
        String h = html;
        h = h.replaceAll("(?is)<script[^>]*>.*?</script>", " ");
        h = h.replaceAll("(?is)<style[^>]*>.*?</style>", " ");
        h = h.replaceAll("(?s)<!--.*?-->", " ");
        return h;
    }

    static String toText(String h) {
        String s = h;
        // 正方把一门课拆成两个 div：kbcontent1 放课程名，kbcontent 放周次/地点/教师。
        // 只有“课程名块”才是新课程的边界，正文块直接续行，否则教师会被当成课程名。
        s = s.replaceAll("(?is)<div[^>]*class\\s*=\\s*[\"'][^\"']*kbcontent1[^\"']*[\"'][^>]*>",
                "\n" + SEP + "\n");
        s = s.replaceAll("(?is)<div[^>]*class\\s*=\\s*[\"'][^\"']*kbcontent[^\"']*[\"'][^>]*>",
                "\n");
        s = s.replaceAll("(?i)<br\\s*/?>", "\n");
        s = s.replaceAll("(?i)</(p|div|li|h\\d|tr)>", "\n");
        s = s.replaceAll("(?i)<[^>]+>", " ");
        s = decode(s);
        s = s.replace('\u00a0', ' ').replace('\u3000', ' ');
        String[] lines = s.split("\n");
        StringBuilder sb = new StringBuilder();
        for (String ln : lines) {
            String x = ln.replaceAll("[ \\t\\x0B\\f\\r]+", " ").trim();
            if (x.isEmpty()) continue;
            if (sb.length() > 0) sb.append("\n");
            sb.append(x);
        }
        return sb.toString();
    }

    static String decode(String s) {
        String r = s;
        r = r.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
                .replace("&ldquo;", "“").replace("&rdquo;", "”").replace("&middot;", "·");
        r = r.replace("&amp;", "&");
        Matcher m = Pattern.compile("&#(x?)([0-9a-fA-F]+);").matcher(r);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            try {
                int code = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
                m.appendReplacement(sb, Matcher.quoteReplacement(String.valueOf((char) code)));
            } catch (Exception e) {
                m.appendReplacement(sb, "");
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static int parseInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception e) { return def; }
    }

    static ArrayList<Item> dedupe(ArrayList<Item> list) {
        ArrayList<Item> out = new ArrayList<Item>();
        for (Item a : list) {
            boolean dup = false;
            for (Item b : out) {
                if (b.day == a.day && b.start == a.start && b.end == a.end
                        && b.name.equals(a.name) && b.weekSpec.equals(a.weekSpec)) { dup = true; break; }
            }
            if (!dup) out.add(a);
        }
        return out;
    }
}
