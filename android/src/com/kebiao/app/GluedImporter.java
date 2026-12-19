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
 * 专治"教务系统表格被 CSS 挤成一坨"的识别器。
 *
 * 真实场景：正方课表每格里的字段（课名/节次/周次/校区/场地/教师/教学班）是被 CSS 宽度挤成
 * 一列一列的，取 textContent 后会连成一行，中间没有任何分隔符：
 *   "习近平新时代中国特色社会主义概论 ★ (3-4节)1-14周 西校区 科技楼302 王跃洲 (2026-2027-1)-041 …"
 * 而且窄列会把名字和数字切断："习近平 新时代 中国特 色社会…"、"物理机房聚1 15"、"1 0-12周"。
 *
 * 这个类先把这类"粘连文本"按固定顺序拆回字段，再还原成课程。
 */
public class GluedImporter {

    /** 本次识别过程中的提示（冲突取舍等），导入后展示给用户 */
    public static final ArrayList<String> warnings = new ArrayList<String>();

    private static final Pattern P_ANCHOR =
            Pattern.compile("[（(]?\\s*第?\\s*(\\d{1,2})\\s*[-~,，、]\\s*(\\d{1,2})\\s*节\\s*[)）]?");
    private static final Pattern P_ONE =
            Pattern.compile("\\(?\\s*(\\d{1,2})\\s*节\\s*\\)?");
    private static final Pattern P_WEEK_SEG =
            Pattern.compile("(\\d{1,2})\\s*(?:-\\s*(\\d{1,2}))?\\s*周\\s*\\(?\\s*([单双])?\\s*\\)?");
    private static final String[] PLACE_WORDS = {"楼", "室", "馆", "场", "房", "中心", "基地", "校区", "教室", "机房", "操场", "实验室"};

    /** 从"干净表格"HTML（每格一行文字，保留 colspan/rowspan）里还原课程 */
    public static ArrayList<HtmlImporter.Item> parse(String html, int maxPeriod) {
        ArrayList<HtmlImporter.Item> out = new ArrayList<HtmlImporter.Item>();
        warnings.clear();
        if (html == null || html.length() == 0) return out;
        if (maxPeriod < 4) maxPeriod = 12;

        ArrayList<String> tables = splitTables(html);
        int before = out.size();
        for (int t = 0; t < tables.size(); t++) {
            parseTable(tables.get(t), maxPeriod, out);
        }
        // 兜底过滤：图例/学分/学时说明不是课
        for (int i = out.size() - 1; i >= before; i--) {
            String n = out.get(i).name;
            if (n.length() < 2 || n.contains("学分") || n.contains("学时") || n.contains("考核")
                    || n.contains("打印时间") || n.contains("实践课程") || n.contains("其他课程")
                    || n.contains("节次") || n.equals("上午") || n.equals("下午") || n.equals("晚上")) {
                out.remove(i);
            }
        }
        return out;
    }

    private static ArrayList<String> splitTables(String html) {
        ArrayList<String> out = new ArrayList<String>();
        String low = html.toLowerCase();
        int i = 0;
        while (true) {
            int a = low.indexOf("<table", i);
            if (a < 0) break;
            int b = low.indexOf("</table>", a);
            if (b < 0) break;
            out.add(html.substring(a, b + 8));
            i = b + 8;
        }
        return out;
    }

    private static void parseTable(String tbl, int maxPeriod, ArrayList<HtmlImporter.Item> out) {
        ArrayList<String[]> rows = splitRows(tbl);
        if (rows.size() < 2) return;

        // 网格展开（colspan / rowspan），每个格子记 [row, col] -> 文字
        int maxCol = 0;
        ArrayList<ArrayList<Integer>> csSpan = new ArrayList<ArrayList<Integer>>();
        for (int r = 0; r < rows.size(); r++) {
            String[] row = rows.get(r);
            ArrayList<Integer> spans = new ArrayList<Integer>();
            int cols = 0;
            for (int c = 0; c < row.length; c++) {
                int span = attrInt(row[c], "colspan", 1);
                spans.add(span);
                cols += span;
            }
            csSpan.add(spans);
            maxCol = Math.max(maxCol, cols);
        }

        int headerRow = -1;
        int[] dayOfCol = new int[maxCol + 8];
        for (int r = 0; r < rows.size() && headerRow < 0; r++) {
            String[] row = rows.get(r);
            int col = 0;
            int hits = 0;
            int[] tmp = new int[maxCol + 8];
            for (int c = 0; c < row.length; c++) {
                String txt = cellText(row[c]);
                int day = dayOf(txt);
                int span = csSpan.get(r).get(c);
                if (day > 0) {
                    for (int k = 0; k < span; k++) tmp[col + k] = day;
                    hits++;
                }
                col += span;
            }
            if (hits >= 3) {
                headerRow = r;
                dayOfCol = tmp;
            }
        }
        if (headerRow < 0) return;

        int firstDayCol = -1;
        for (int c = 0; c <= maxCol && firstDayCol < 0; c++) {
            if (dayOfCol[c] > 0) firstDayCol = c;
        }
        if (firstDayCol < 0) return;

        // ① 先把每个非空格子收齐：记下 星期、行号、该行对应的节次
        ArrayList<int[]> metas = new ArrayList<int[]>();
        ArrayList<String> texts = new ArrayList<String>();
        int rowPeriod = 0;
        for (int r = headerRow + 1; r < rows.size(); r++) {
            String[] row = rows.get(r);
            int col = 0;
            int firstDayColOfRow = -1, firstDayColSpan = 1;
            for (int c = 0; c < row.length; c++) {
                String txt = cellText(row[c]);
                int span = csSpan.get(r).get(c);
                int day = dayOfCol[col];
                if (day > 0 && firstDayColOfRow < 0) { firstDayColOfRow = col; firstDayColSpan = span; }
                if (col + span <= firstDayCol) {
                    String num = txt.replaceAll("[^0-9]", "");
                    if (num.length() > 0 && num.length() <= 2) {
                        int v = Integer.parseInt(num);
                        if (v >= 1 && v <= maxPeriod) rowPeriod = v;
                    }
                }
                if (day > 0 && txt.length() > 0 && dayOf(txt) == 0) {
                    metas.add(new int[]{day, r, rowPeriod});
                    texts.add(txt);
                }
                col += span;
            }
            if (firstDayColOfRow >= 0 && firstDayColSpan >= maxCol - firstDayCol - 1) {
                // 整行合并成一格（图例/备注），不是课
            }
        }

        // ② 按“星期一 → 星期日”的顺序逐个分析，每天内部从上到下
        for (int day = 1; day <= 7; day++) {
            ArrayList<HtmlImporter.Item> dayItems = new ArrayList<HtmlImporter.Item>();
            for (int i = 0; i < metas.size(); i++) {
                if (metas.get(i)[0] != day) continue;
                ArrayList<HtmlImporter.Item> one = new ArrayList<HtmlImporter.Item>();
                parseCell(texts.get(i), day, metas.get(i)[2], maxPeriod, one);
                for (int k = 0; k < one.size(); k++) accept(dayItems, one.get(k));
            }
            out.addAll(dayItems);
        }
    }

    /** 课程绝不冲突：同一天同一节、周次还有交集的两条，一定留一条 */
    static void accept(ArrayList<HtmlImporter.Item> dayItems, HtmlImporter.Item it) {
        if (it == null) return;
        String nm = ImportQA.stripTags(it.name == null ? "" : it.name).replace("★", "").replace("☆", "").trim();
        if (nm.length() == 0 || !Dict.nameOk(Dict.trimName(nm))) return;
        it.name = nm;
        for (int i = 0; i < dayItems.size(); i++) {
            HtmlImporter.Item a = dayItems.get(i);
            boolean periodHit = !(it.end < a.start || it.start > a.end);
            if (!periodHit) continue;
            if (!weeksCross(a.weekSpec, it.weekSpec)) continue;
            if (CourseKey.name(a.name).equals(CourseKey.name(it.name))) {
                a.weekSpec = ImportQA.unionWeeks(a.weekSpec, it.weekSpec);
                if (a.room == null || a.room.length() == 0) a.room = it.room;
                if (a.teacher == null || a.teacher.length() == 0) a.teacher = it.teacher;
                return;
            }
            // 不同课冲突：说明有一格读错了，留信息更全的那条
            int sa = weight(a), sb = weight(it);
            String dropped = sb > sa ? a.name : it.name;
            if (sb > sa) dayItems.set(i, it);
            warnings.add("周" + Store.WD[it.day - 1] + " 第" + it.start + "-" + it.end
                    + " 节出现冲突（" + a.name + " / " + it.name + "），按信息更全的一条保留，丢弃「"
                    + dropped + "」");
            return;
        }
        dayItems.add(it);
    }

    static int weight(HtmlImporter.Item it) {
        int s = it.name == null ? 0 : it.name.length();
        if (it.room != null && it.room.length() > 0) s += 6;
        if (it.teacher != null && it.teacher.length() > 0) s += 6;
        return s;
    }

    public static boolean weeksCross(String a, String b) {
        String wa = CourseKey.weeks(a), wb = CourseKey.weeks(b);
        if (wa.length() == 0 || wb.length() == 0) return true;
        String[] x = wa.split(","), y = wb.split(",");
        for (int i = 0; i < x.length; i++) {
            for (int k = 0; k < y.length; k++) {
                if (x[i].equals(y[k])) return true;
            }
        }
        return false;
    }

    /** 解析一格里的全部课程（一格可能两门） */
    private static void parseCell(String raw, int day, int fallbackPeriod, int maxPeriod,
                                  ArrayList<HtmlImporter.Item> out) {
        String s = norm(raw);
        if (s.length() == 0) return;
        if (dayOf(s) > 0 && P_ANCHOR.matcher(s).find() == false) return;

        int cur = 0;
        boolean any = false;
        while (true) {
            Matcher m = P_ANCHOR.matcher(s);
            if (!m.find(cur)) break;
            int start = Integer.parseInt(m.group(1));
            int end = Integer.parseInt(m.group(2));
            if (start < 1 || end < start) { cur = m.end(); continue; }

            String rawName = s.substring(cur, m.start());
            String name = cleanName(rawName);
            if (name.length() == 0) { cur = m.end(); continue; }

            int p = m.end();
            String[] wk = readWeeksAll(s, p);
            String spec = wk == null ? "1-16" : wk[1];
            p = wk == null ? p : Integer.parseInt(wk[0]);

            String[] roomTeacher = readRoomTeacher(s, p);
            String room = roomTeacher[0], teacher = roomTeacher[1];

            HtmlImporter.Item it = new HtmlImporter.Item();
            it.name = name;
            if (ImportQA.tagContains(rawName, "停")) it.note = "停";
            else if (ImportQA.tagContains(rawName, "调")) it.note = "调";
            else if (ImportQA.tagContains(rawName, "补")) it.note = "补";
            it.day = day;
            it.start = start;
            it.end = Math.min(maxPeriod, Math.max(start, end));
            it.weekSpec = spec;
            it.room = room;
            it.teacher = teacher;
            out.add(it);
            any = true;

            // 下一门课的起点：跳过已经吃掉的场地/教师
            cur = p;
            String tail = s.substring(p);
            int skip = skipConsumed(tail);
            cur = p + skip;
        }

        if (!any && fallbackPeriod > 0) {
            // 没有 "(a-b节)" 的格子：要像课表内容才收（图例、备注、学分说明一律不要）
            if (s.indexOf(':') >= 0 || s.indexOf('：') >= 0) return;
            if (s.indexOf('周') < 0) return;
            if (s.indexOf("理论") >= 0 && s.indexOf("实验") >= 0) return;
            // 没有 "(a-b节)"，退回行号
            int st = fallbackPeriod;
            int en = Math.min(maxPeriod, st + 1);
            Matcher om = P_ONE.matcher(s);
            if (om.find()) {
                try {
                    int v = Integer.parseInt(om.group(1));
                    if (v >= 1 && v <= maxPeriod) { st = v; en = v; }
                } catch (Exception ignored) {}
            }
            String name = cleanName(s);
            if (name.length() < 4) return;
            HtmlImporter.Item it = new HtmlImporter.Item();
            it.name = name;
            it.day = day;
            it.start = st;
            it.end = en;
            String[] wk = readWeeksAll(s, 0);
            it.weekSpec = wk == null ? "1-16" : wk[1];
            String[] rt = readRoomTeacher(s, 0);
            it.room = rt[0];
            it.teacher = rt[1];
            out.add(it);
        }
    }

    /* ---------------- 文本规范化 ---------------- */

    /** 去图标、全角转半角、数字间的断行合并、空白压缩 */
    public static String norm(String raw) {
        if (raw == null) return "";
        String s = raw;
        s = s.replaceAll("(?i)<br\\s*/?>", " ");
        s = s.replaceAll("<[^>]+>", " ");
        s = unescape(s);
        // 图标字形（私用区、常见符号）
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= 0xE000 && ch <= 0xF8FF) continue;     // 私用区图标
            if (ch >= 0xD800 && ch <= 0xDFFF) continue;     // 代理对（emoji）
            sb.append(ch);
        }
        s = sb.toString();
        s = s.replace('\u00a0', ' ').replace('\u3000', ' ');
        // 全角数字/符号
        StringBuilder f = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '０' && ch <= '９') ch = (char) ('0' + (ch - '０'));
            else if (ch == '（') ch = '(';
            else if (ch == '）') ch = ')';
            else if (ch == '－' || ch == '—' || ch == '–' || ch == '~' || ch == '～') ch = '-';
            else if (ch == '，' || ch == '、') ch = ',';
            f.append(ch);
        }
        s = f.toString();
        s = s.replaceAll("[\\s]+", " ").trim();
        // 窄列把数字切开："聚1 15" -> "聚115"，"1 0-12周" -> "10-12周"
        for (int k = 0; k < 4; k++) {
            String t = s.replaceAll("(\\d) (\\d)", "$1$2");
            if (t.equals(s)) break;
            s = t;
        }
        return s.trim();
    }

    static String unescape(String s) {
        return s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&quot;", "\"");
    }

    /** 课名：去掉 ★☆、【调】、尾部符号，并把被挤断的中文接起来 */
    static String cleanName(String raw) {
        String n = raw == null ? "" : raw.trim();
        n = n.replaceAll("^[\\s,;:·\\-]+", "");
        n = ImportQA.stripTags(n).trim();
        n = n.replaceAll("[★☆◆■●◎▪▫*]+", " ");
        n = n.replaceAll("([\\u4e00-\\u9fa5])\\s+([\\u2160-\\u217Fa-zA-Z])(?![a-zA-Z])", "$1$2");
        // 中文之间的断行空格接回去（习近平 新时代 中国特 色社会 -> 习近平新时代中国特色社会）
        n = n.replaceAll("([\\u4e00-\\u9fa5]) ([\\u4e00-\\u9fa5])", "$1$2");
        n = n.replaceAll("([\\u4e00-\\u9fa5]) ([\\u4e00-\\u9fa5])", "$1$2");
        n = n.replaceAll("\\s*[\\(（]\\s*\\d{1,2}\\s*[-~]\\s*\\d{1,2}\\s*节\\s*[\\)）].*$", "");
        n = n.replaceAll("\\s+", " ").trim();
        n = Dict.trimName(n);
        if (n.length() > 40) n = n.substring(0, 40);
        return n;
    }

    static int dayOf(String txt) {
        if (txt == null) return 0;
        String t = txt.replaceAll("[\\s]", "");
        Matcher m = Pattern.compile("(?:星期|周)([一二三四五六日天])").matcher(t);
        if (m.find()) return "一二三四五六日".indexOf(m.group(1)) + 1;
        m = Pattern.compile("(?:星期|周)([1-7])").matcher(t);
        if (m.find()) return Integer.parseInt(m.group(1));
        if (t.contains("周日") || t.contains("周天")) return 7;
        return 0;
    }

    /* ---------------- 周次 ---------------- */

    /** 读一整段周次表达式：{结束下标, 展开后的周次串}；读不到返回 null */
    static String[] readWeeksAll(String s, int from) {
        if (s == null) return null;
        int start = Math.min(from, s.length());
        String rest = s.substring(start);
        Matcher m = P_WEEK_SEG.matcher(rest);
        if (!m.find()) return null;
        if (m.start() > 4) return null;                     // 隔太远就不算这格的了
        TreeSet<Integer> set = new TreeSet<Integer>();
        int end = 0;
        Matcher all = P_WEEK_SEG.matcher(rest);
        int pos = 0;
        while (all.find()) {
            if (all.start() > pos + 4) break;               // 中间夹了别的东西，停下
            int a, b;
            try {
                a = Integer.parseInt(all.group(1));
                b = all.group(2) == null ? a : Integer.parseInt(all.group(2));
            } catch (Exception e) { break; }
            if (a < 1 || b < a || b > 40) break;
            String p = all.group(3);
            for (int w = a; w <= b; w++) {
                if ("单".equals(p) && w % 2 == 0) continue;
                if ("双".equals(p) && w % 2 == 1) continue;
                set.add(w);
            }
            end = all.end();
            pos = all.end();
        }
        if (set.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (Integer w : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(w);
        }
        return new String[]{String.valueOf(start + end), sb.toString()};
    }

    static String weeksSpec(int a, int b, int par) {
        TreeSet<Integer> set = new TreeSet<Integer>();
        for (int w = a; w <= b; w++) {
            if (par == 1 && w % 2 == 0) continue;
            if (par == 2 && w % 2 == 1) continue;
            set.add(w);
        }
        StringBuilder sb = new StringBuilder();
        for (Integer w : set) {
            if (sb.length() > 0) sb.append(',');
            sb.append(w);
        }
        return sb.length() == 0 ? "1-16" : sb.toString();
    }

    /* ---------------- 校区 / 场地 / 教师 ---------------- */

    static String[] readRoomTeacher(String s, int from) {
        String rest = s.substring(Math.min(from, s.length())).trim();
        if (rest.length() == 0) return new String[]{"", ""};
        String[] toks = rest.split(" ");
        int idx = -1;
        for (int k = 0; k < Math.min(6, toks.length); k++) {
            if (isCampus(toks[k])) { idx = k; break; }
        }
        if (idx < 0) {
            for (int k = 0; k < Math.min(6, toks.length); k++) {
                if (looksLikeRoom(toks[k])) { idx = k; break; }
            }
        }
        if (idx < 0) return new String[]{"", ""};
        String room = toks[idx];
        int i = idx + 1;
        // “科技楼 302”“西校区 国301”这种被空格切开的，接回去
        if (i < toks.length && (toks[i].matches("\\d{1,4}") || looksLikeRoom(toks[i]))) {
            room += " " + toks[i];
            i++;
        }
        String fixed = RoomRule.fix(room);
        if (fixed.length() == 0 && isCampus(toks[idx])) {
            // 只有“西校区”不是教室，看看后面那截
            String only = "";
            if (idx + 1 < toks.length) only = toks[idx + 1];
            fixed = RoomRule.fix(only);
        }
        room = fixed;
        String teacher = "";
        for (int k = i; k < Math.min(i + 2, toks.length); k++) {
            if (isPerson(toks[k])) { teacher = toks[k].replace("*", ""); break; }
        }
        return new String[]{room.trim(), teacher};
    }

    static boolean isCampus(String t) {
        return t != null && t.contains("校区");
    }

    /** 像场地：含楼/室/馆…，或者带房间号数字，且不像人名 */
    static boolean looksLikeRoom(String t) {
        if (t == null || t.length() == 0) return false;
        if (t.matches("^[\\(（].*")) return false;
        if (t.indexOf('周') >= 0 || t.indexOf('节') >= 0) return false;
        if (isPerson(t)) return false;
        if (t.length() > 24) return false;
        if (isCampus(t)) return true;
        if (isPlace(t)) return true;
        if (t.matches("\\d{1,5}")) return true;                                  // 405 / 101
        // “国101”“聚115”这种楼名缩写 + 房间号
        return t.matches(".*[\\u4e00-\\u9fa5].*") && t.matches(".*\\d.*") && t.length() <= 10;
    }

    static boolean isPlace(String t) {
        if (t == null || t.length() == 0) return false;
        if (t.matches("^\\d.*")) return false;
        for (int i = 0; i < PLACE_WORDS.length; i++) {
            if (t.indexOf(PLACE_WORDS[i]) >= 0) return true;
        }
        return false;
    }

    static boolean isPerson(String t) {
        if (t == null) return false;
        String x = t.replaceAll("[\\s*]", "");
        if (!Dict.teacherOk(x)) return false;
        for (int i = 0; i < PLACE_WORDS.length; i++) {
            if (x.indexOf(PLACE_WORDS[i]) >= 0) return false;
        }
        String[] bad = {"必修", "选修", "教学"};
        for (int i = 0; i < bad.length; i++) if (x.contains(bad[i])) return false;
        return true;
    }

    /** 已经吃掉的场地/教师占了多少字符（从 from 开始数 token） */
    static int skipConsumed(String tail) {
        String t = tail;
        if (t.length() == 0) return 0;
        int i = 0;
        while (i < t.length() && t.charAt(i) == ' ') i++;
        int start = i;
        String rest = t.substring(i);
        String[] toks = rest.split(" ");
        int used = 0, n = 0;
        for (int k = 0; k < Math.min(3, toks.length); k++) {
            String tk = toks[k];
            if (tk.length() == 0) continue;
            if (tk.contains("校区") || isPlace(tk) || isPerson(tk)) {
                used += tk.length();
                n++;
                if (k + 1 < toks.length) used += 1;
            } else break;
        }
        if (n == 0) return start;
        return Math.min(tail.length(), start + used);
    }

    /* ---------------- 表格切分 ---------------- */

    private static ArrayList<String[]> splitRows(String tbl) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        String low = tbl.toLowerCase();
        int i = 0;
        while (true) {
            int a = low.indexOf("<tr", i);
            if (a < 0) break;
            int gt = low.indexOf(">", a);
            if (gt < 0) break;
            int b = low.indexOf("</tr>", gt);
            if (b < 0) break;
            out.add(splitCells(tbl.substring(gt + 1, b)));
            i = b + 5;
        }
        return out;
    }

    private static String[] splitCells(String rowHtml) {
        ArrayList<String> out = new ArrayList<String>();
        String low = rowHtml.toLowerCase();
        int i = 0;
        while (true) {
            int a = low.indexOf("<td", i);
            int a2 = low.indexOf("<th", i);
            if (a < 0 && a2 < 0) break;
            boolean th = a2 >= 0 && (a < 0 || a2 < a);
            int s = th ? a2 : a;
            int gt = low.indexOf(">", s);
            if (gt < 0) break;
            String close = th ? "</th>" : "</td>";
            int b = low.indexOf(close, gt);
            if (b < 0) break;
            String attrs = rowHtml.substring(s, gt);
            if (attrs.endsWith("/")) attrs = attrs.substring(0, attrs.length() - 1);
            String cell = "<td" + attrs + ">" + rowHtml.substring(gt + 1, b) + "</td>";
            out.add(cell);
            i = b + close.length();
        }
        return out.toArray(new String[0]);
    }

    private static String cellText(String cell) {
        String inner = cell;
        int gt = inner.indexOf('>');
        if (gt >= 0) inner = inner.substring(gt + 1);
        if (inner.endsWith("</td>")) inner = inner.substring(0, inner.length() - 5);
        return norm(inner);
    }

    private static int attrInt(String cell, String name, int def) {
        Matcher m = Pattern.compile(name + "\\s*=\\s*\"?\\s*(\\d+)", Pattern.CASE_INSENSITIVE)
                .matcher(cell);
        if (m.find()) {
            try { return Math.max(1, Integer.parseInt(m.group(1))); } catch (Exception ignored) {}
        }
        return def;
    }
}
