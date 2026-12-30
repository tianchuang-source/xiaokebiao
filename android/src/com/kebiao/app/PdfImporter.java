/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import android.content.Context;
import android.net.Uri;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import com.tom_roush.pdfbox.text.TextPosition;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PDF 课表识别。
 * 流程：字符块 → 按坐标拼成"词" → 找「星期X」表头划定列 → 按列聚合行块 → 解析课程。
 * 识别不到表格结构时，退化为逐行文本匹配。
 */
public class PdfImporter {

    public static class Result {
        public final ArrayList<Store.Course> courses = new ArrayList<>();
        public String raw = "";
        public String error = null;
    }

    /* ---------------- 基础结构 ---------------- */
    static class TP {
        String t;
        float x, y, w, h;
        int page;
    }

    static class Tok {
        String t;
        float x0, x1, y, h;

        Tok(String t, float x0, float x1, float y, float h) {
            this.t = t;
            this.x0 = x0;
            this.x1 = x1;
            this.y = y;
            this.h = h;
        }
    }

    static class Line {
        float y, x0, x1, h;
        String text = "";
    }

    static class Collector extends PDFTextStripper {
        final ArrayList<TP> all = new ArrayList<>();

        Collector() throws java.io.IOException {
            super();
            setSortByPosition(true);
        }

        @Override
        protected void processTextPosition(TextPosition tp) {
            String u = tp.getUnicode();
            if (u == null || u.trim().isEmpty()) return;
            TP p = new TP();
            p.t = u;
            // 注意：这里必须用原始坐标。对 /Rotate 90 的横版课表，
            // getXDirAdj()/getYDirAdj() 的坐标系与页面旋转叠加，会把整页文字顺序打乱。
            p.x = tp.getX();
            p.y = tp.getY();
            p.w = tp.getWidthDirAdj();
            p.h = tp.getHeightDir();
            try { p.page = getCurrentPageNo(); } catch (Exception e) { p.page = 1; }
            all.add(p);
        }

        @Override
        protected void writeString(String text, List<TextPosition> positions) {
        }
    }

    /* ---------------- 入口 ---------------- */
    public static Result parse(Context ctx, Uri uri) {
        Result res = new Result();
        try {
            PDFBoxResourceLoader.init(ctx.getApplicationContext());
            InputStream is = ctx.getContentResolver().openInputStream(uri);
            PDDocument doc = PDDocument.load(is);
            Collector col = new Collector();
            col.setSortByPosition(true);
            col.getText(doc);
            String plainText = "";
            try {
                PDFTextStripper plain = new PDFTextStripper();
                plain.setSortByPosition(true);
                plainText = plain.getText(doc);
            } catch (Throwable ignored) { }
            doc.close();
            if (is != null) is.close();

            // ① 首选：按表格单元格解析（表头居中定位列 + 单元格内「课程名★ / (3-4节)周次/场地/教师」）
            ArrayList<Store.Course> all = new ArrayList<>();
            ArrayList<PdfLayout.Ch> chs = new ArrayList<>();
            for (TP p : col.all) {
                PdfLayout.Ch c = new PdfLayout.Ch();
                c.t = p.t; c.x = p.x; c.y = p.y; c.w = p.w; c.h = p.h; c.page = p.page;
                chs.add(c);
            }
            for (PdfLayout.Item it : PdfLayout.parse(chs)) {
                Store.Course c = new Store.Course(it.name, it.day, it.start, it.end, it.weekSpec);
                c.teacher = it.teacher;
                c.room = it.room;
                all.add(c);
            }
            res.raw = plainText;

            // ② 退路：老的按行启发式，只在单元格解析失败时用
            if (all.isEmpty()) {
                TreeMap<Integer, ArrayList<TP>> pages = new TreeMap<>();
                for (TP p : col.all) {
                    ArrayList<TP> list = pages.get(p.page);
                    if (list == null) { list = new ArrayList<>(); pages.put(p.page, list); }
                    list.add(p);
                }
                int periods = 12;
                StringBuilder raw = new StringBuilder();
                for (Map.Entry<Integer, ArrayList<TP>> en : pages.entrySet()) {
                    ArrayList<TP> items = en.getValue();
                    ArrayList<Line> lines = toLines(items);
                    ArrayList<Store.Course> parsed = parseGrid(items, periods);
                    if (parsed.isEmpty()) parsed = parseTextLines(lines, periods);
                    all.addAll(parsed);
                    raw.append("—— 第 ").append(en.getKey()).append(" 页 ——\n");
                    for (Line l : lines) raw.append(l.text).append('\n');
                }
                if (raw.length() > 0) res.raw = raw.toString();
            }
            // ③ 再退一步：整页当纯文本，走和“网页/粘贴文本”同一套识别（带作息表，能按时间推节次）
            if (all.isEmpty() && plainText != null && plainText.trim().length() > 0) {
                Store st = Store.get(ctx);
                ArrayList<HtmlImporter.Item> its =
                        HtmlImporter.parseAll("", plainText, st.timeStart, st.timeEnd);
                for (HtmlImporter.Item it : its) {
                    Store.Course c = new Store.Course(it.name, it.day,
                            Math.max(1, it.start), Math.max(it.start, it.end), it.weekSpec);
                    c.teacher = it.teacher == null ? "" : it.teacher;
                    c.room = it.room == null ? "" : it.room;
                    all.add(c);
                }
                if (!all.isEmpty() && (res.raw == null || res.raw.length() == 0)) res.raw = plainText;
            }
            res.courses.addAll(dedupe(all));
            if (res.courses.isEmpty()) res.error = "未识别到课程";
        } catch (Throwable t) {
            res.error = String.valueOf(t.getMessage());
        }
        return res;
    }

    /* ---------------- 字符块 → 行 / 词 ---------------- */
    static void sortByPos(ArrayList<TP> items) {
        Collections.sort(items, new Comparator<TP>() {
            @Override public int compare(TP a, TP b) {
                int c = Float.compare(a.y, b.y);
                return c != 0 ? c : Float.compare(a.x, b.x);
            }
        });
    }

    /** 拼成「词」：同一行内相邻字符合并，"星期一" 才不会被拆成三个字 */
    static ArrayList<Tok> toTokens(ArrayList<TP> items) {
        ArrayList<TP> sorted = new ArrayList<>(items);
        sortByPos(sorted);
        ArrayList<Tok> out = new ArrayList<>();
        int i = 0;
        while (i < sorted.size()) {
            float y0 = sorted.get(i).y;
            float tol = Math.max(3f, sorted.get(i).h * 0.5f);
            int j = i;
            Tok cur = null;
            while (j < sorted.size() && Math.abs(sorted.get(j).y - y0) <= tol) {
                TP it = sorted.get(j);
                if (cur != null && it.x - cur.x1 <= 2.5f) {
                    cur.t = cur.t + it.t;
                    cur.x1 = Math.max(cur.x1, it.x + it.w);
                    cur.h = Math.max(cur.h, it.h);
                } else {
                    cur = new Tok(it.t, it.x, it.x + it.w, it.y, it.h);
                    out.add(cur);
                }
                j++;
            }
            i = j;
        }
        return out;
    }

    /** 词 → 行 */
    static ArrayList<Line> groupLines(ArrayList<Tok> toks) {
        ArrayList<Tok> list = new ArrayList<>(toks);
        Collections.sort(list, new Comparator<Tok>() {
            @Override public int compare(Tok a, Tok b) {
                int c = Float.compare(a.y, b.y);
                return c != 0 ? c : Float.compare(a.x0, b.x0);
            }
        });
        ArrayList<Line> out = new ArrayList<>();
        ArrayList<Tok> cur = new ArrayList<>();
        for (Tok t : list) {
            if (cur.isEmpty() || Math.abs(t.y - cur.get(0).y) <= Math.max(3f, t.h * 0.55f)) {
                cur.add(t);
            } else {
                out.add(makeLine(cur));
                cur = new ArrayList<>();
                cur.add(t);
            }
        }
        if (!cur.isEmpty()) out.add(makeLine(cur));
        return out;
    }

    static Line makeLine(ArrayList<Tok> toks) {
        Line l = new Line();
        l.y = toks.get(0).y;
        l.x0 = Float.MAX_VALUE;
        l.x1 = -Float.MAX_VALUE;
        l.h = 10;
        StringBuilder sb = new StringBuilder();
        Tok prev = null;
        for (Tok t : toks) {
            if (prev != null && t.x0 - prev.x1 > 3.2f) sb.append(' ');
            sb.append(t.t);
            prev = t;
            l.x0 = Math.min(l.x0, t.x0);
            l.x1 = Math.max(l.x1, t.x1);
            l.h = Math.max(l.h, t.h);
        }
        l.text = sb.toString().replaceAll("\\s+", " ").trim();
        return l;
    }

    /** 字符块 → 行（显示原始文本 / 逐行兜底解析用） */
    static ArrayList<Line> toLines(ArrayList<TP> items) {
        return groupLines(toTokens(items));
    }

    /* ---------------- 表格识别 ---------------- */
    static final Pattern DAY_HEAD = Pattern.compile("^(星期|周)[一二三四五六日天]$");
    static final Pattern NUM_ONLY = Pattern.compile("^\\d{1,2}$");
    static final Pattern SEC_HEAD = Pattern.compile("^第?\\d{1,2}节?$");

    static ArrayList<Store.Course> parseGrid(ArrayList<TP> pageItems, int periods) {
        ArrayList<Store.Course> out = new ArrayList<>();
        ArrayList<Tok> toks = toTokens(pageItems);

        ArrayList<Tok> heads = new ArrayList<>();
        for (Tok t : toks) {
            if (DAY_HEAD.matcher(t.t.replace(" ", "")).matches()) heads.add(t);
        }
        if (heads.size() < 3) return out;
        Collections.sort(heads, new Comparator<Tok>() {
            @Override public int compare(Tok a, Tok b) { return Float.compare(a.x0, b.x0); }
        });

        ArrayList<Integer> colDays = new ArrayList<>();
        ArrayList<Float> cx = new ArrayList<>();
        TreeSet<Integer> seen = new TreeSet<>();
        float headY = 0;
        for (Tok h : heads) {
            String s = h.t.replace(" ", "");
            int day = dayNum(s.substring(s.length() - 1));
            if (day == 0 || seen.contains(day)) continue;
            seen.add(day);
            colDays.add(day);
            cx.add((h.x0 + h.x1) / 2f);
            headY = Math.max(headY, h.y);
        }
        if (colDays.size() < 3) return out;

        int n = cx.size();
        float[] left = new float[n], right = new float[n];
        for (int i = 0; i < n; i++) {
            float halfL = i == 0 ? (n > 1 ? (cx.get(1) - cx.get(0)) / 2f : 40f) : (cx.get(i) - cx.get(i - 1)) / 2f;
            float halfR = i == n - 1 ? (n > 1 ? (cx.get(n - 1) - cx.get(n - 2)) / 2f : 40f) : (cx.get(i + 1) - cx.get(i)) / 2f;
            left[i] = cx.get(i) - halfL;
            right[i] = cx.get(i) + halfR;
        }

        // 左侧节次标签（可能是 1 / 1-2 / 第1节 等）
        ArrayList<int[]> marks = new ArrayList<>();   // {startP, endP, y}
        for (Tok t : toks) {
            if (t.x1 > left[0] + 6) continue;
            if (t.y <= headY) continue;
            int[] pr = parsePeriodLabel(t.t);
            if (pr == null) continue;
            marks.add(new int[]{pr[0], pr[1], (int) (t.y + t.h / 2f)});
        }
        ArrayList<int[]> uniq = new ArrayList<>();
        for (int[] m : marks) {
            boolean dup = false;
            for (int[] u : uniq) if (u[0] == m[0]) { dup = true; break; }
            if (!dup) uniq.add(m);
        }
        Collections.sort(uniq, new Comparator<int[]>() {
            @Override public int compare(int[] a, int[] b) { return a[2] - b[2]; }
        });

        for (int ci = 0; ci < n; ci++) {
            ArrayList<Tok> colToks = new ArrayList<>();
            for (Tok t : toks) {
                if (t.y <= headY + 3) continue;
                float c = (t.x0 + t.x1) / 2f;
                if (c > left[ci] + 2 && c < right[ci] - 2) colToks.add(t);
            }
            if (colToks.isEmpty()) continue;
            ArrayList<Line> inCol = groupLines(colToks);
            if (inCol.isEmpty()) continue;

            ArrayList<Float> gaps = new ArrayList<>();
            for (int i = 1; i < inCol.size(); i++) gaps.add(inCol.get(i).y - inCol.get(i - 1).y);
            Collections.sort(gaps);
            float med = gaps.isEmpty() ? 14f : gaps.get(gaps.size() / 2);
            float th = Math.max(med * 1.5f, 9f);

            ArrayList<ArrayList<Line>> blocks = new ArrayList<>();
            ArrayList<Line> cur = new ArrayList<>();
            cur.add(inCol.get(0));
            for (int i = 1; i < inCol.size(); i++) {
                if (inCol.get(i).y - inCol.get(i - 1).y > th) {
                    blocks.add(cur);
                    cur = new ArrayList<>();
                }
                cur.add(inCol.get(i));
            }
            blocks.add(cur);

            for (ArrayList<Line> bl : blocks) {
                Line last = bl.get(bl.size() - 1);
                float topY = bl.get(0).y;
                float botY = last.y + last.h;
                int[] mk = markAt(uniq, (topY + botY) / 2f);
                int sp = mk == null ? 0 : mk[0];
                int ep = mk == null ? sp : mk[1];
                // 文本块很高（占满多个节次）时向下延伸
                float rowH = medianGap(uniq);
                if (mk != null && rowH > 0 && (botY - topY) > rowH * 1.8f) {
                    int[] mk2 = markAt(uniq, botY - 3);
                    if (mk2 != null && mk2[1] > ep) ep = mk2[1];
                }
                if (ep < sp) ep = sp;
                ArrayList<String> texts = new ArrayList<>();
                for (Line l : bl) texts.add(l.text);
                Store.Course c = parseBlock(texts, colDays.get(ci), sp, ep, periods);
                if (c != null) out.add(c);
            }
        }
        return out;
    }

    static int[] markAt(ArrayList<int[]> marks, float y) {
        if (marks.isEmpty()) return null;
        int[] best = marks.get(0);
        float bd = Float.MAX_VALUE;
        for (int[] m : marks) {
            float d = Math.abs(m[2] - y);
            if (d < bd) { bd = d; best = m; }
        }
        return best;
    }

    static float medianGap(ArrayList<int[]> marks) {
        if (marks.size() < 2) return 0;
        ArrayList<Float> g = new ArrayList<>();
        for (int i = 1; i < marks.size(); i++) g.add((float) (marks.get(i)[2] - marks.get(i - 1)[2]));
        Collections.sort(g);
        return g.get(g.size() / 2);
    }

    /** '1' / '1-2' / '第1节' / '1,2' → {start, end} */
    static int[] parsePeriodLabel(String raw) {
        String s = raw.replace("第", "").replace("节", "").replace(" ", "").replace("　", "");
        Matcher m = Pattern.compile("^(\\d{1,2})(?:[-–—~至,，](\\d{1,2}))?$").matcher(s);
        if (!m.matches()) return null;
        int a = parseInt(m.group(1));
        int b = m.group(2) == null ? a : parseInt(m.group(2));
        if (a < 1 || a > 16) return null;
        if (b < a) { int t = a; a = b; b = t; }
        if (b > 16) b = 16;
        return new int[]{a, b};
    }

    /* ---------------- 单元格文本 → 课程 ---------------- */
    static final String WEEK_RE_S =
            "(\\d{1,2}(?:\\s*[-–—~至]\\s*\\d{1,2})?(?:\\s*[,，、]\\s*\\d{1,2}(?:\\s*[-–—~至]\\s*\\d{1,2})?)*)\\s*周\\s*[（(]?\\s*(单|双)?\\s*[）)]?";
    static final Pattern WEEK_RE = Pattern.compile(WEEK_RE_S);
    static final Pattern SEC_RE = Pattern.compile("(\\d{1,2})\\s*[-–—~至,，]\\s*(\\d{1,2})\\s*节|第?\\s*(\\d{1,2})\\s*节");
    static final Pattern SEC_INLINE = Pattern.compile("第?\\s*\\d{1,2}\\s*[-–—~至,，]?\\s*\\d{0,2}\\s*节");
    static final Pattern ROOM_RE = Pattern.compile("(教|楼|室|馆|场|中心|校区|实验室|基地|礼堂|机房)");
    static final Pattern SKIP_RE = Pattern.compile("^(午休|休息|课间|上午|下午|中午|晚上|早自习|晚自习|节次|时间|星期|周次|备注|课程表|课表)$");
    static final Pattern CN_ONLY = Pattern.compile("^[\\u4e00-\\u9fa5·]{2,6}$");
    static final Pattern CN_SHORT = Pattern.compile("^[\\u4e00-\\u9fa5·]{2,3}$");

    static Store.Course parseBlock(ArrayList<String> rawTexts, int day, int startP, int endP, int periods) {
        ArrayList<String> texts = new ArrayList<>();
        for (String t : rawTexts) {
            String s = t.replaceAll("\\s+", " ").trim();
            if (s.length() > 0 && !SKIP_RE.matcher(s).matches()) texts.add(s);
        }
        if (texts.isEmpty()) return null;
        StringBuilder jb = new StringBuilder();
        for (String t : texts) jb.append(t).append(' ');
        String joined = jb.toString();

        String weekSpec = null;
        Matcher wm = WEEK_RE.matcher(joined);
        if (wm.find()) {
            weekSpec = wm.group(1) + (wm.group(2) == null ? "" : wm.group(2));
        } else if (joined.contains("单周") || joined.contains("双周")) {
            weekSpec = joined.contains("单周") ? "1-30单" : "1-30双";
        }
        if (weekSpec == null) return null;

        int sp = startP, ep = endP;
        Matcher sm = SEC_RE.matcher(joined);
        if (sm.find()) {
            if (sm.group(1) != null) {
                sp = parseInt(sm.group(1));
                ep = sm.group(2) == null ? sp : parseInt(sm.group(2));
            } else {
                sp = parseInt(sm.group(3));
                ep = sp;
            }
        }
        if (sp <= 0) return null;
        int P = periods > 0 ? periods : 12;
        sp = Math.max(1, Math.min(P, sp));
        ep = Math.max(sp, Math.min(P, ep <= 0 ? sp : ep));

        String name = "", room = "", teacher = "";
        for (String t : texts) {
            int cut = firstMarker(t);
            String head = cut < 0 ? t : (cut == 0 ? "" : t.substring(0, cut));
            String tail = cut < 0 ? "" : t.substring(cut);

            head = stripJunk(head);
            if (head.length() > 0) {
                if (name.length() == 0) name = head;
                else if (room.length() == 0 && looksLikeRoom(head)) room = head;
                else if (teacher.length() == 0 && CN_ONLY.matcher(head).matches()) teacher = head;
            }
            String tailClean = stripJunk(tail);
            if (tailClean.length() > 0) {
                for (String tok : tailClean.split("\\s+")) {
                    if (tok.length() == 0) continue;
                    if (room.length() == 0 && looksLikeRoom(tok)) { room = tok; continue; }
                    if (teacher.length() == 0 && CN_ONLY.matcher(tok).matches()) { teacher = tok; }
                }
            }
        }
        if (name.length() == 0) name = stripJunk(texts.get(0));
        if (name.length() == 0) return null;

        Store.Course c = new Store.Course(name, day, sp, ep, weekSpec);
        c.room = room;
        c.teacher = teacher;
        return c;
    }

    /** 第一个"信息标记"（星期X / 节次 / 周次 / 单双周）出现的位置，-1 表示没有 */
    static int firstMarker(String t) {
        int cut = -1;
        Matcher dm = DAY_RE.matcher(t);
        if (dm.find()) cut = minIdx(cut, dm.start());
        Matcher sm = SEC_INLINE.matcher(t);
        if (sm.find()) cut = minIdx(cut, sm.start());
        Matcher wm = WEEK_RE.matcher(t);
        if (wm.find()) cut = minIdx(cut, wm.start());
        int a = t.indexOf("单周");
        if (a >= 0) cut = minIdx(cut, a);
        int b = t.indexOf("双周");
        if (b >= 0) cut = minIdx(cut, b);
        return cut;
    }

    static int minIdx(int a, int b) {
        if (a < 0) return b;
        if (b < 0) return a;
        return Math.min(a, b);
    }

    static String stripJunk(String s) {
        if (s == null) return "";
        String r = WEEK_RE.matcher(s).replaceAll(" ")
                .replaceAll(SEC_INLINE.pattern(), " ")
                .replaceAll("(?:星期|周)[一二三四五六日天]", " ")
                .replaceAll("[（(]\\s*[单双]\\s*[）)]", " ")
                .replaceAll("单周|双周|节次", " ")
                .replaceAll("^[\\s,，、:：|/\\-]+|[\\s,，、:：|/\\-]+$", "")
                .replaceAll("\\s+", " ")
                .trim();
        return r;
    }

    static boolean looksLikeRoom(String t) {
        return t.length() <= 14 && (ROOM_RE.matcher(t).find() || t.matches(".*[A-Za-z]?\\d{3,4}.*"));
    }

    /* ---------------- 逐行文本识别 ---------------- */
    static final Pattern DAY_RE = Pattern.compile("(?:星期|周)([一二三四五六日天])");

    static ArrayList<Store.Course> parseTextLines(ArrayList<Line> lines, int periods) {
        ArrayList<Store.Course> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            for (int k = 0; k < 4 && i + k < lines.size(); k++) {
                StringBuilder sb = new StringBuilder();
                for (int x = i; x <= i + k; x++) sb.append(lines.get(x).text).append(' ');
                String joined = sb.toString();
                Matcher dm = DAY_RE.matcher(joined);
                boolean hasWeek = WEEK_RE.matcher(joined).find()
                        || joined.contains("单周") || joined.contains("双周");
                if (dm.find() && hasWeek) {
                    int day = dayNum(dm.group(1));
                    ArrayList<String> chunk = new ArrayList<>();
                    for (int x = i; x <= i + k; x++) chunk.add(lines.get(x).text);
                    int endIdx = i + k;
                    int extra = 0;
                    while (endIdx + 1 < lines.size() && extra < 2) {
                        String nx = lines.get(endIdx + 1).text.trim();
                        if (nx.length() == 0) break;
                        if (DAY_RE.matcher(nx).find() || WEEK_RE.matcher(nx).find()
                                || nx.contains("单周") || nx.contains("双周")) break;
                        if (CN_SHORT.matcher(nx).matches() || looksLikeRoom(nx)) {
                            chunk.add(nx);
                            endIdx++;
                            extra++;
                        } else break;
                    }
                    Store.Course c = parseBlock(chunk, day, 0, 0, periods);
                    if (c != null) {
                        out.add(c);
                        i = endIdx;
                    }
                    break;
                }
            }
        }
        return out;
    }

    /** 粘贴的纯文本 → 课程 */
    public static ArrayList<Store.Course> parsePlainText(String text, int periods) {
        ArrayList<Line> lines = new ArrayList<>();
        String[] arr = text.split("\\r?\\n");
        int i = 0;
        for (String s : arr) {
            if (s.trim().length() == 0) continue;
            Line l = new Line();
            l.y = i++ * 20;
            l.x0 = 0;
            l.x1 = 0;
            l.h = 10;
            l.text = s.trim();
            lines.add(l);
        }
        return dedupe(parseTextLines(lines, periods));
    }

    /* ---------------- 工具 ---------------- */
    static int dayNum(String ch) {
        switch (ch) {
            case "一": return 1;
            case "二": return 2;
            case "三": return 3;
            case "四": return 4;
            case "五": return 5;
            case "六": return 6;
            case "日": case "天": return 7;
            default: return 0;
        }
    }

    static int parseInt(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; }
    }

    static ArrayList<Store.Course> dedupe(ArrayList<Store.Course> list) {
        ArrayList<Store.Course> out = new ArrayList<>();
        TreeSet<String> seen = new TreeSet<>();
        for (Store.Course c : list) {
            String key = c.name + "|" + c.day + "|" + c.start + "|" + c.end + "|" + c.weekSpec;
            if (seen.contains(key)) continue;
            seen.add(key);
            out.add(c);
        }
        return out;
    }
}
