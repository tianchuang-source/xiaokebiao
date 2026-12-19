/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 教务课表 PDF 的表格解析（纯 Java，便于桌面回归）。
 *
 * 关键点：
 *  1. 用原始坐标 getX()/getY()，不要用 getXDirAdj()/getYDirAdj()——
 *     对 /Rotate 90 的横版页面，后者会把整页文字顺序打乱。
 *  2. 表头「星期一…星期日」居中，用相邻两个表头的横坐标中点作为列边界，
 *     就能把每个单元格的文字干净地切出来。
 *  3. 单元格里的课程是「课程名★ / (3-4节)1-16周/校区:…/场地:…/教师:…」这种内联格式，
 *     节次和周次直接从文字里取，因此不依赖行高、不依赖单元格合并。
 */
public class PdfLayout {

    public static class Ch {
        public String t;
        public float x, y, w, h;
        public int page;
    }

    public static class Item {
        public String name = "";
        public String teacher = "";
        public String room = "";
        public String weekSpec = "1-30";
        public String note = "";
        public int day = 1, start = 1, end = 1;
    }

    private static final String MARKS = "★☆◆■●◎";
    private static final Pattern PERIOD = Pattern.compile(
            "[（(]\\s*(\\d{1,2})\\s*(?:[-–—~至]\\s*(\\d{1,2}))?\\s*节\\s*[)）]");
    private static final Pattern ROOM = Pattern.compile("/场地[:：]([^/]+)");
    private static final Pattern TEACHER = Pattern.compile("/教师[:：]([^/]+)");
    private static final Pattern CAMPUS = Pattern.compile("/校区[:：]([^/]+)");

    private static class Line {
        float y;
        final ArrayList<Ch> chars = new ArrayList<Ch>();
    }

    private static class Entry {
        String name = "";
        final ArrayList<String> body = new ArrayList<String>();
        boolean nameClosed = false;
    }

    public static ArrayList<Item> parse(ArrayList<Ch> all) {
        ArrayList<Item> out = new ArrayList<Item>();
        if (all == null || all.isEmpty()) return out;

        TreeMap<Integer, ArrayList<Ch>> pages = new TreeMap<Integer, ArrayList<Ch>>();
        for (Ch c : all) {
            if (c.t == null || c.t.trim().isEmpty()) continue;
            ArrayList<Ch> l = pages.get(c.page);
            if (l == null) { l = new ArrayList<Ch>(); pages.put(c.page, l); }
            l.add(c);
        }
        if (pages.isEmpty()) return out;

        // 1) 找表头所在的页与各天的横坐标
        float[] dayX = null;
        int headerPage = -1;
        float headerY = 0;
        for (java.util.Map.Entry<Integer, ArrayList<Ch>> e : pages.entrySet()) {
            ArrayList<Line> lines = toLines(e.getValue());
            for (Line ln : lines) {
                float[] xs = headerXs(ln);
                if (xs != null) {
                    dayX = xs;
                    headerPage = e.getKey();
                    headerY = ln.y;
                    break;
                }
            }
            if (dayX != null) break;
        }
        if (dayX == null) return out;

        // 2) 列边界：表头在单元格内居中，用「表头中心 ± 半个列宽」还原真实分隔线
        float step = (dayX[7] - dayX[1]) / 6f;
        float[] bound = new float[8];   // 第 d 天单元格的左边界
        for (int d = 1; d <= 7; d++) bound[d - 1] = dayX[d] - step / 2f;
        float right = dayX[7] + step / 2f;

        // 3) 逐页按列取文字
        String[][] columns = new String[8][0];
        ArrayList<ArrayList<String>> colLines = new ArrayList<ArrayList<String>>();
        for (int d = 1; d <= 7; d++) colLines.add(new ArrayList<String>());

        for (java.util.Map.Entry<Integer, ArrayList<Ch>> e : pages.entrySet()) {
            ArrayList<Line> lines = toLines(e.getValue());
            for (Line ln : lines) {
                if (e.getKey() == headerPage && ln.y <= headerY + 3f) continue;   // 跳过标题与表头
                for (int d = 1; d <= 7; d++) {
                    StringBuilder sb = new StringBuilder();
                    ArrayList<Ch> cs = ln.chars;
                    Collections.sort(cs, new Comparator<Ch>() {
                        @Override public int compare(Ch a, Ch b) { return Float.compare(a.x, b.x); }
                    });
                    float lo = bound[d - 1];
                    float hi = (d < 7) ? bound[d] : right;
                    for (Ch c : cs) {
                        if (c.x >= lo - 1f && c.x < hi - 1f) sb.append(c.t);
                    }
                    String s = sb.toString().trim();
                    if (s.length() > 0) colLines.get(d - 1).add(s);
                }
            }
        }

        // 4) 每列解析成课程
        for (int d = 1; d <= 7; d++) {
            parseColumn(colLines.get(d - 1), d, out);
        }
        return dedupe(out);
    }

    /* ---------------- 行分组 ---------------- */

    private static ArrayList<Line> toLines(ArrayList<Ch> chars) {
        ArrayList<Ch> sorted = new ArrayList<Ch>(chars);
        Collections.sort(sorted, new Comparator<Ch>() {
            @Override public int compare(Ch a, Ch b) { return Float.compare(a.y, b.y); }
        });
        ArrayList<Line> lines = new ArrayList<Line>();
        Line cur = null;
        for (Ch c : sorted) {
            if (cur == null || Math.abs(c.y - cur.y) > 2.6f) {
                cur = new Line();
                cur.y = c.y;
                lines.add(cur);
            }
            cur.chars.add(c);
        }
        return lines;
    }

    /** 行内若有 >=5 个「星期X」，返回 7 个表头的**中心**横坐标（表头在单元格里居中） */
    private static float[] headerXs(Line ln) {
        ArrayList<Ch> cs = new ArrayList<Ch>(ln.chars);
        Collections.sort(cs, new Comparator<Ch>() {
            @Override public int compare(Ch a, Ch b) { return Float.compare(a.x, b.x); }
        });
        float[] xs = new float[8];
        int hit = 0;
        for (int i = 0; i + 2 < cs.size(); i++) {
            if (!"星".equals(cs.get(i).t) || !"期".equals(cs.get(i + 1).t)) continue;
            int day = "一二三四五六日".indexOf(cs.get(i + 2).t) + 1;
            if (day < 1 || day > 7 || xs[day] != 0) continue;
            Ch a = cs.get(i);
            Ch c = cs.get(i + 2);
            xs[day] = (a.x + c.x + Math.max(c.w, 4f)) / 2f;   // 三个字的中心
            hit++;
        }
        if (hit < 5) return null;
        // 缺的天用相邻步长补
        for (int d = 1; d <= 7; d++) {
            if (xs[d] == 0) {
                if (d > 1 && xs[d - 1] != 0) xs[d] = xs[d - 1] + (d > 2 && xs[d - 1] - xs[d - 2] > 0 ? xs[d - 1] - xs[d - 2] : 100);
                else if (d < 7 && xs[d + 1] != 0) xs[d] = xs[d + 1] - 100;
            }
        }
        if (xs[1] == 0 || xs[7] == 0) return null;
        for (int d = 2; d <= 7; d++) if (xs[d] <= xs[d - 1]) return null;
        return xs;
    }

    /* ---------------- 列 ---------------- */

    private static void parseColumn(ArrayList<String> lines, int day, ArrayList<Item> out) {
        Entry cur = null;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("实践课程") || line.startsWith("其他课程")
                    || line.contains("打印时间") || line.startsWith("★") || line.startsWith("☆")) continue;

            int mk = markerIndex(line);
            if (mk >= 0) {
                if (cur != null && cur.nameClosed) { flush(cur, day, out); cur = null; }
                if (cur == null) cur = new Entry();
                cur.name += line.substring(0, mk);
                cur.nameClosed = true;
                continue;
            }
            if (cur == null) {
                cur = new Entry();
                cur.name = line;
                cur.nameClosed = false;
                continue;
            }
            if (!cur.nameClosed) {
                if (line.startsWith("(") || line.startsWith("（")) {
                    cur.body.add(line);
                    cur.nameClosed = true;
                } else {
                    cur.name += line;
                }
                continue;
            }
            if (looksLikeName(line)) {
                flush(cur, day, out);
                cur = new Entry();
                cur.name = line;
                cur.nameClosed = false;
            } else {
                cur.body.add(line);
            }
        }
        if (cur != null) flush(cur, day, out);
    }

    private static int markerIndex(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (MARKS.indexOf(s.charAt(i)) >= 0) return i;
        }
        return -1;
    }

    /** 像课程名的行：短、没冒号斜杠数字 */
    private static boolean looksLikeName(String s) {
        if (s.length() < 2 || s.length() > 26) return false;
        if (s.indexOf('/') >= 0 || s.indexOf(':') >= 0 || s.indexOf('：') >= 0) return false;
        int cn = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') return false;
            if (c >= 'A' && c <= 'Z') return false;
            if (c >= 'a' && c <= 'z') return false;
            if (c >= 0x4e00 && c <= 0x9fff) cn++;
        }
        return cn >= 2;
    }

    private static void flush(Entry e, int day, ArrayList<Item> out) {
        String name = clean(e.name);
        if (name.length() < 2) return;
        StringBuilder body = new StringBuilder();
        for (String s : e.body) body.append(s);
        String rawBody = body.toString();
        String b = rawBody.replace('（', '(').replace('）', ')');

        Matcher pm = PERIOD.matcher(b);
        int sp = -1, ep = -1;
        int endIdx = -1;
        if (pm.find()) {
            sp = parseInt(pm.group(1), 0);
            ep = pm.group(2) == null ? sp : parseInt(pm.group(2), sp);
            endIdx = pm.end();
        }
        if (sp < 1) return;

        String weeks = "";
        if (endIdx > 0) {
            String rest = b.substring(endIdx);
            int cut = rest.indexOf('/');
            weeks = cut >= 0 ? rest.substring(0, cut) : rest;
        }
        if (!weeks.contains("周")) {
            Matcher wm = Pattern.compile("\\d[\\d,\\-–—~至]*周([(]\\s*[单双]\\s*[)])?").matcher(b);
            weeks = wm.find() ? wm.group() : "";
        }

        Item it = new Item();
        it.day = day;
        it.start = Math.max(1, sp);
        it.end = Math.max(it.start, ep);
        it.name = name;
        it.weekSpec = weeks.isEmpty() ? "1-30" : weeks;

        Matcher rm = ROOM.matcher(rawBody);
        if (rm.find()) it.room = rm.group(1).trim();
        Matcher tm = TEACHER.matcher(rawBody);
        if (tm.find()) it.teacher = tm.group(1).trim();
        Matcher cm = CAMPUS.matcher(rawBody);
        if (cm.find() && it.room.isEmpty()) it.room = cm.group(1).trim();

        out.add(it);
    }

    private static String clean(String s) {
        String r = s.replace('\u00a0', ' ').trim();
        r = r.replaceAll("^[\\s:：、,，.]+", "");
        r = r.replaceAll("\\s+", "");
        return r;
    }

    private static int parseInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception e) { return def; }
    }

    private static ArrayList<Item> dedupe(ArrayList<Item> list) {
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
