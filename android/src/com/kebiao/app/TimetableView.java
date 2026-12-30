/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import android.animation.Animator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.Calendar;

/**
 * 周课表视图：左侧节次+时间，顶部星期+日期，课程块显示 课程名/@地点/教师/单双周角标。
 * 只画本周要上的课；左右滑动切换周（带动画）。
 */
public class TimetableView extends View {

    public interface OnWeekSwitch {
        /** 视图已经翻到 newWeek，外部只需同步标题 */
        void onWeekSwitch(int newWeek);
    }

    public interface OnCourseTap {
        void onTap(Store.Course c, boolean active);
    }

    private static final int C_LINE = 0xFFEEF1F6;
    private static final int C_TEXT = 0xFF1B2230;
    private static final int C_SUB = 0xFF98A1B0;
    private static final int C_TODAY = 0xFF3B6CF6;

    private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pPill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pTint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private Store st;
    private int week = 1;
    private OnCourseTap cb;
    private OnWeekSwitch wcb;

    private float gutter, headerH, colW, rowH;
    private float[] rowTop = new float[20];
    private int days = 7;
    private int todayDay = 0;
    private final ArrayList<Block> blocks = new ArrayList<Block>();
    private float downX, downY;
    private long downTime;

    /* 左右滑动切周 */
    private ArrayList<Block> sideBlocks;
    private int sideWeek;
    private float dragX;
    private boolean dragging;
    private ValueAnimator anim;

    /** 复用画布上的临时矩形，避免每帧 new RectF（滑动时每秒 60 次） */
    private final RectF tmpRect = new RectF();
    private final RectF tmpRect2 = new RectF();

    private static String bgCachePath = null;
    private static Bitmap bgCacheBmp = null;

    private static class Block {
        Store.Course c;
        boolean active;
        float l, t, r, b;

        /* 下面这些是“画一次就够”的缓存：每帧重建 StaticLayout / 重新省略号截断会直接掉帧 */
        String nameKey;          // 名字 + 可用宽度，变了才重建
        StaticLayout nameLayout;
        String roomKey;
        CharSequence roomText;
        String teacherKey;
        CharSequence teacherText;
        String badge;
    }

    public TimetableView(Context c) {
        super(c);
        setBackgroundColor(0xFFFFFFFF);
        pLine.setColor(C_LINE);
        pLine.setStrokeWidth(dp(0.7f));
        pTint.setColor(0xFFF4F8FF);
    }

    public void bind(Store st, int week, OnCourseTap cb) {
        this.st = st;
        this.week = week;
        this.cb = cb;
        requestLayout();
        invalidate();
    }

    public void setOnWeekSwitch(OnWeekSwitch l) {
        this.wcb = l;
    }

    /** 离屏渲染成图片（给桌面小组件用） */
    public Bitmap renderBitmap(int w, int h, int wk) {
        return renderBitmap(w, h, wk, false);
    }

    /** skin=true 时按桌面小组件的皮肤铺底（白底 / 自定义图片 / 磨砂） */
    public Bitmap renderBitmap(int w, int h, int wk, boolean skin) {
        this.skinMode = skin;
        this.week = wk;
        int ws = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY);
        int hs = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY);
        measure(ws, hs);
        layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        if (skin) WidgetSkin.draw(getContext(), c, w, h, st);
        else c.drawColor(0xFFFFFFFF);
        drawScene(c, wk, blocks, st == null ? wk : st.currentWeek());
        return bmp;
    }

    public void setWeek(int w) {
        cancelAnim();
        this.week = w;
        this.dragX = 0;
        this.sideBlocks = null;
        requestLayout();
        invalidate();
    }

    private float dp(float v) {
        return Ui.dp(getContext(), v);
    }

    /* ---------------- 测量与排版 ---------------- */

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (w <= 0) w = getResources().getDisplayMetrics().widthPixels;
        if (st == null) {
            setMeasuredDimension(w, (int) dp(400));
            return;
        }
        layout(w);
        setMeasuredDimension(w, (int) (rowTop[st.periodsPerDay + 1] + dp(6)));
    }

    private void layout(int w) {
        gutter = dp(31);
        headerH = dp(46);
        rowH = dp(56);
        days = st.showWeekend ? 7 : 5;
        colW = (w - gutter) / days;

        rowTop = new float[st.periodsPerDay + 2];
        float y = headerH;
        for (int i = 1; i <= st.periodsPerDay; i++) {
            rowTop[i] = y;
            y += rowH + gapAfter(i);
        }
        rowTop[st.periodsPerDay + 1] = y;

        buildBlocksFor(week, blocks);
    }

    /** 中午/傍晚的大间隔多留一点空 */
    private float gapAfter(int period) {
        if (period >= st.periodsPerDay) return 0;
        int a = minutes(st.timeEnd[period - 1]);
        int b = minutes(st.timeStart[period]);
        if (a > 0 && b > 0 && b - a >= 55) return dp(13);
        return dp(3);
    }

    private static int minutes(String hm) {
        if (hm == null) return 0;
        String s = hm.trim().replace('：', ':');
        int p = s.indexOf(':');
        if (p <= 0) return 0;
        try {
            return Integer.parseInt(s.substring(0, p).trim()) * 60
                    + Integer.parseInt(s.substring(p + 1).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private int clampPeriod(int p) {
        if (p < 1) return 1;
        if (p > st.periodsPerDay) return st.periodsPerDay;
        return p;
    }

    /** 收“这一周真正要上”的课；非本周的按设置决定画不画，画就半透明 */
    private void buildBlocksFor(int wk, ArrayList<Block> out) {
        out.clear();
        boolean showOther = st.showOtherWeek;
        for (int d = 1; d <= days; d++) {
            ArrayList<Store.Course> all = mergeSame(showOther ? st.allOn(d) : st.activeOn(wk, d));
            if (all.isEmpty()) continue;
            // 本周的课在前（先占车道），非本周的排后面，避免盖住真课
            ArrayList<Store.Course> list = new ArrayList<Store.Course>();
            ArrayList<Store.Course> other = new ArrayList<Store.Course>();
            for (int i = 0; i < all.size(); i++) {
                Store.Course c = all.get(i);
                if (st.isActive(c, wk)) {
                    list.add(c);
                } else if (weekCount(c) >= 2 && st.spansWeek(c, wk)) {
                    // 只上一两周的临时课（比如“第16周”那次），不在非本周里占位；
                    // 而且只在它自己的开课区间内占位——单周1-16周的课，第16周之后就别再出现了。
                    // 另外：用户要求非本周课程不显示，showOtherWeek 默认关，打开才走这里。
                    other.add(c);
                }
            }
            list.addAll(other);
            ArrayList<Store.Course> cluster = new ArrayList<Store.Course>();
            int clusterEnd = 0;
            for (int i = 0; i < list.size(); i++) {
                Store.Course c = list.get(i);
                int cs = clampPeriod(c.start), ce = clampPeriod(c.end);
                if (cluster.isEmpty() || cs <= clusterEnd) {
                    cluster.add(c);
                    clusterEnd = Math.max(clusterEnd, ce);
                } else {
                    emit(d, cluster, wk, out);
                    cluster.clear();
                    clusterEnd = ce;
                    cluster.add(c);
                }
            }
            emit(d, cluster, wk, out);
        }
    }

    /** 这门课一共占几周 */
    private int weekCount(Store.Course c) {
        try {
            return Store.parseWeeks(c.weekSpec).weeks.size();
        } catch (Throwable e) {
            return 1;
        }
    }

    /** 同一节次上的同名课合成一条（周次取并集、教室教师取更全的），避免同一门课被画成几条半宽 */
    private ArrayList<Store.Course> mergeSame(ArrayList<Store.Course> src) {
        ArrayList<Store.Course> out = new ArrayList<Store.Course>();
        for (int i = 0; i < src.size(); i++) {
            Store.Course c = src.get(i);
            Store.Course hit = null;
            for (int j = 0; j < out.size(); j++) {
                Store.Course o = out.get(j);
                if (o.start == c.start && o.end == c.end
                        && CourseKey.name(o.name).equals(CourseKey.name(c.name))) { hit = o; break; }
            }
            if (hit == null) {
                out.add(copyOf(c));
            } else {
                hit.weekSpec = ImportQA.unionWeeks(hit.weekSpec, c.weekSpec);
                if (hit.room == null || hit.room.length() == 0) hit.room = c.room;
                if (hit.teacher == null || hit.teacher.length() == 0) hit.teacher = c.teacher;
            }
        }
        return out;
    }

    private Store.Course copyOf(Store.Course c) {
        Store.Course n = new Store.Course();
        n.id = c.id; n.name = c.name; n.teacher = c.teacher; n.room = c.room;
        n.weekSpec = c.weekSpec; n.note = c.note; n.color = c.color;
        n.day = c.day; n.start = c.start; n.end = c.end;
        return n;
    }

    private void emit(int day, ArrayList<Store.Course> cluster, int wk, ArrayList<Block> out) {
        if (cluster.isEmpty()) return;

        // ① 只有本周真正要上的课参与“并排分栏”，非本周的半透明课不占栏位
        ArrayList<Store.Course> act = new ArrayList<Store.Course>();
        ArrayList<Store.Course> other = new ArrayList<Store.Course>();
        for (int i = 0; i < cluster.size(); i++) {
            Store.Course c = cluster.get(i);
            if (st.isActive(c, wk)) act.add(c); else other.add(c);
        }

        int n = act.size();
        int[] lane = new int[n];
        int lanes = n == 0 ? 1 : 1;
        for (int i = 0; i < n; i++) {
            int l = 0;
            while (true) {
                boolean free = true;
                for (int j = 0; j < i; j++) {
                    if (lane[j] == l && overlap(act.get(j), act.get(i))) { free = false; break; }
                }
                if (free) { lane[i] = l; break; }
                l++;
            }
            lanes = Math.max(lanes, lane[i] + 1);
        }

        float x0 = gutter + (day - 1) * colW;
        float cw = colW / lanes;

        // ② 非本周的课：整列铺满、垫在最底下，不挤占本周的课
        for (int i = 0; i < other.size(); i++) {
            Store.Course c = other.get(i);
            Block b = new Block();
            b.c = c;
            b.active = false;
            b.l = x0 + dp(1.2f);
            b.r = x0 + colW - dp(1.2f);
            b.t = rowTop[clampPeriod(c.start)] + dp(1.5f);
            b.b = rowTop[clampPeriod(c.end) + 1] - dp(1.5f);
            out.add(b);
        }

        // ③ 本周的课：按并排栏位正常铺（该多宽就多宽）
        for (int i = 0; i < n; i++) {
            Store.Course c = act.get(i);
            Block b = new Block();
            b.c = c;
            b.active = true;
            b.l = x0 + lane[i] * cw + dp(1.2f);
            b.r = x0 + (lane[i] + 1) * cw - dp(1.2f);
            b.t = rowTop[clampPeriod(c.start)] + dp(1.5f);
            b.b = rowTop[clampPeriod(c.end) + 1] - dp(1.5f);
            out.add(b);
        }
    }

    private static boolean overlap(Store.Course a, Store.Course b) {
        return a.start <= b.end && b.start <= a.end;
    }

    /* ---------------- 绘制 ---------------- */

    /** 上一帧的实际绘制耗时（毫秒），60 帧的预算是 16.6ms */
    private long lastDrawMs = 0;

    public long lastDrawMs() { return lastDrawMs; }

    @Override
    protected void onDraw(Canvas c) {
        if (st == null) return;
        long t0 = System.nanoTime();
        drawFrame(c);
        long ms = (System.nanoTime() - t0) / 1000000L;
        // 取一点滑动平均，避免偶发抖动看不出趋势
        lastDrawMs = lastDrawMs == 0 ? ms : (lastDrawMs * 7 + ms) / 8;
    }

    private void drawFrame(Canvas c) {
        int w = getWidth();
        int cur = st.currentWeek();

        if (Math.abs(dragX) < 0.5f) {
            drawScene(c, week, blocks, cur);
            return;
        }
        // 拖动中：当前周 + 旁边那一周 一起画，松手后动画过渡
        c.save();
        c.translate(dragX, 0);
        drawScene(c, week, blocks, cur);
        c.restore();
        if (sideBlocks != null) {
            float d2 = dragX > 0 ? dragX - w : dragX + w;
            c.save();
            c.translate(d2, 0);
            drawScene(c, sideWeek, sideBlocks, cur);
            c.restore();
        }
    }

    /** 供导出图片：只画当前周，不画拖动层 */
    public void drawShare(Canvas c) {
        if (st == null) return;
        drawScene(c, week, blocks, st.currentWeek());
    }

    private void drawScene(Canvas c, int wk, ArrayList<Block> list, int cur) {
        int w = getWidth();
        todayDay = (wk == cur) ? (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1 : 0;
        if (todayDay > days) todayDay = 0;

        // 自定义背景图：铺满整个课表，再盖一层白纱把字衬出来
        drawBackground(c, w);

        // 今日列底色
        if (todayDay > 0) {
            float x = gutter + (todayDay - 1) * colW;
            c.drawRect(x, 0, x + colW, rowTop[st.periodsPerDay + 1], pTint);
        }

        drawHeader(c, w, wk);
        drawGrid(c, w);
        drawEmptyIfNeeded(c, w, wk);
        // 先画非本周（垫底），再画本周的，保证本周的课永远在最上层
        for (int i = 0; i < list.size(); i++) if (!list.get(i).active) drawBlock(c, list.get(i));
        for (int i = 0; i < list.size(); i++) if (list.get(i).active) drawBlock(c, list.get(i));
    }

    /** 这一周一门课都没有时，显示用户自定义的空视图图片 */
    private void drawEmptyIfNeeded(Canvas c, int w, int wk) {
        if (st == null || st.emptyImg == null || st.emptyImg.length() == 0) return;
        if (!st.activeThisWeek(wk).isEmpty()) return;
        Bitmap bmp = loadBg(st.emptyImg);
        if (bmp == null) return;
        float top = rowTop[1], bottom = rowTop[st.periodsPerDay + 1];
        float maxW = w * 0.62f, maxH = (bottom - top) * 0.5f;
        float sc = Math.min(maxW / bmp.getWidth(), maxH / bmp.getHeight());
        float dw = bmp.getWidth() * sc, dh = bmp.getHeight() * sc;
        float dx = (w - dw) / 2f, dy = top + (bottom - top - dh) / 2f;
        pFill.setAlpha(230);
        c.drawBitmap(bmp, null, new RectF(dx, dy, dx + dw, dy + dh), pFill);
        pFill.setAlpha(255);
        tp.setTypeface(Typeface.DEFAULT);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTextSize(dp(12));
        tp.setColor(0xFF9AA4B2);
        tp.setAlpha(255);
        c.drawText("本周没课", w / 2f, dy + dh + dp(18), tp);
        tp.setTextAlign(Paint.Align.LEFT);
    }

    /** 小组件模式下背景由 WidgetSkin 负责，不再叠主界面的背景照片 */
    private boolean skinMode = false;

    private void drawBackground(Canvas c, int w) {
        if (skinMode) return;
        if (st == null || st.bgPath == null || st.bgPath.length() == 0) return;
        Bitmap bmp = loadBg(st.bgPath);
        if (bmp == null) return;
        float vw = w, vh = Math.max(1, rowTop[st.periodsPerDay + 1]);
        float sc = Math.max(vw / bmp.getWidth(), vh / bmp.getHeight());
        float dw = bmp.getWidth() * sc, dh = bmp.getHeight() * sc;
        float dx = (vw - dw) / 2f, dy = (vh - dh) / 2f;
        c.drawBitmap(bmp, null, new RectF(dx, dy, dx + dw, dy + dh), pFill);
        int veil = Math.max(0, Math.min(90, st.bgDim)) * 255 / 100;
        if (veil > 0) {
            pFill.setColor(0xFFFFFFFF);
            pFill.setAlpha(veil);
            c.drawRect(0, 0, vw, vh, pFill);
            pFill.setAlpha(255);
        }
    }

    private static Bitmap loadBg(String path) {
        if (path.equals(bgCachePath) && bgCacheBmp != null && !bgCacheBmp.isRecycled()) return bgCacheBmp;
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = 2;
            Bitmap b = android.graphics.BitmapFactory.decodeFile(path, o);
            if (b != null) { bgCachePath = path; bgCacheBmp = b; }
            return b;
        } catch (Throwable e) {
            return null;
        }
    }

    /** 换了背景图后清缓存 */
    public static void clearBgCache() {
        bgCachePath = null;
        bgCacheBmp = null;
    }

    /* 表头日期缓存：日期同一周不会变，没必要每帧重建 7 个 Calendar */
    private int hdrWeek = -1;
    private int hdrDays = -1;
    private String hdrMonth = "";
    private String[] hdrNums = new String[7];

    private void drawHeader(Canvas c, int w, int wk) {
        if (hdrWeek != wk || hdrDays != days || hdrNums[0] == null) {
            hdrWeek = wk;
            hdrDays = days;
            Calendar monday = st.dateOf(wk, 1);
            hdrMonth = (monday.get(Calendar.MONTH) + 1) + "月";
            for (int d = 1; d <= days; d++) {
                Calendar day = st.dateOf(wk, d);
                hdrNums[d - 1] = String.valueOf(day.get(Calendar.DAY_OF_MONTH));
            }
        }
        tp.setTypeface(Typeface.DEFAULT);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setColor(C_SUB);
        tp.setTextSize(dp(10));
        c.drawText(hdrMonth, gutter / 2f, headerH * 0.62f, tp);

        for (int d = 1; d <= days; d++) {
            float cx = gutter + (d - 0.5f) * colW;
            boolean today = (d == todayDay);
            tp.setTextSize(dp(10.5f));
            tp.setColor(today ? C_TODAY : C_SUB);
            c.drawText(Store.WD[d - 1], cx, dp(15), tp);

            tp.setTextSize(dp(14));
            tp.setTypeface(today ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tp.setColor(today ? C_TODAY : C_TEXT);
            c.drawText(hdrNums[d - 1], cx, dp(33), tp);
            if (today) {
                pFill.setColor(C_TODAY);
                c.drawCircle(cx, dp(38.5f), dp(1.6f), pFill);
            }
        }
        c.drawLine(0, headerH, w, headerH, pLine);
    }

    private void drawGrid(Canvas c, int w) {
        // 节次列
        tp.setTextAlign(Paint.Align.CENTER);
        for (int i = 1; i <= st.periodsPerDay; i++) {
            float top = rowTop[i];
            tp.setTypeface(Typeface.DEFAULT_BOLD);
            tp.setTextSize(dp(11.5f));
            tp.setColor(0xFF5B6676);
            c.drawText(String.valueOf(i), gutter / 2f, top + dp(15), tp);

            tp.setTypeface(Typeface.DEFAULT);
            tp.setTextSize(dp(8));
            tp.setColor(C_SUB);
            String s1 = st.timeStart[i - 1], s2 = st.timeEnd[i - 1];
            if (s1 != null && s1.length() > 0) c.drawText(s1, gutter / 2f, top + dp(27), tp);
            if (s2 != null && s2.length() > 0) c.drawText(s2, gutter / 2f, top + dp(38), tp);
        }
        // 分隔线
        for (int d = 0; d <= days; d++) {
            float x = gutter + d * colW;
            c.drawLine(x, headerH, x, rowTop[st.periodsPerDay + 1], pLine);
        }
        for (int i = 1; i <= st.periodsPerDay; i++) {
            if (i > 1) c.drawLine(gutter, rowTop[i], w, rowTop[i], pLine);
        }
    }

    private void drawBlock(Canvas c, Block b) {
        RectF r = tmpRect;
        r.set(b.l, b.t, b.r, b.b);
        if (r.height() < dp(8) || r.width() < dp(8)) return;
        int base = Store.colorOf(b.c.color, 0xFF4C7DF0);
        int parity = Store.parityOf(b.c.weekSpec);

        int oa = Math.max(5, Math.min(95, st.otherWeekAlpha)) * 255 / 100;
        pFill.setColor(base);
        pFill.setAlpha(b.active ? 255 : oa);
        c.drawRoundRect(r, dp(8), dp(8), pFill);

        float pad = dp(4);
        float innerW = r.width() - pad * 2;
        if (innerW < dp(6)) return;

        if (b.badge == null) {
            if (!b.active) b.badge = "非本周";
            else if (parity == 1) b.badge = "单周";
            else if (parity == 2) b.badge = "双周";
        }
        String badge = b.badge;
        float badgeH = badge != null ? dp(12) : 0;

        int textAlpha = b.active ? 255 : Math.max(70, oa);
        float top = r.top + dp(4);

        // 课名排版：宽度/文字没变就沿用上次的 StaticLayout（这是最贵的一步）
        String nk = ((int) innerW) + "|" + b.c.name;
        if (!nk.equals(b.nameKey) || b.nameLayout == null) {
            b.nameKey = nk;
            tp.setTextSize(dp(11.5f));
            tp.setTypeface(Typeface.DEFAULT_BOLD);
            b.nameLayout = wrap(b.c.name, (int) innerW);
        }
        StaticLayout sl = b.nameLayout;
        float maxH = Math.max(dp(12), r.height() - dp(8) - badgeH - dp(1));
        float nameH = Math.min(sl.getHeight(), maxH);
        if (nameH <= 0) return;

        tp.setTypeface(Typeface.DEFAULT_BOLD);
        tp.setTextSize(dp(11.5f));
        tp.setTextAlign(Paint.Align.LEFT);
        tp.setColor(0xFFFFFFFF);
        tp.setAlpha(textAlpha);
        c.save();
        c.clipRect(r.left + pad, top, r.left + pad + innerW, top + nameH);
        c.translate(r.left + pad, top);
        sl.draw(c);
        c.restore();

        float y = top + nameH + dp(1);
        float lineH = dp(11.5f);
        float iw = (int) innerW;

        if (b.c.room != null && b.c.room.length() > 0 && y + lineH <= r.bottom - badgeH - dp(2)) {
            String rk = ((int) iw) + "|" + b.c.room;
            if (!rk.equals(b.roomKey) || b.roomText == null) {
                b.roomKey = rk;
                tp.setTypeface(Typeface.DEFAULT);
                tp.setTextSize(dp(8.8f));
                b.roomText = TextUtils.ellipsize("@" + b.c.room, tp, iw, TextUtils.TruncateAt.END);
            }
            tp.setTypeface(Typeface.DEFAULT);
            tp.setTextSize(dp(8.8f));
            tp.setAlpha(Math.min(255, textAlpha));
            CharSequence s = b.roomText;
            c.drawText(s, 0, s.length(), r.left + pad, y + tp.getTextSize() * 0.92f, tp);
            y += lineH;
        }
        if (b.c.teacher != null && b.c.teacher.length() > 0 && y + lineH <= r.bottom - badgeH - dp(2)) {
            String tk = ((int) iw) + "|" + b.c.teacher;
            if (!tk.equals(b.teacherKey) || b.teacherText == null) {
                b.teacherKey = tk;
                tp.setTypeface(Typeface.DEFAULT);
                tp.setTextSize(dp(8.8f));
                b.teacherText = TextUtils.ellipsize(b.c.teacher, tp, iw, TextUtils.TruncateAt.END);
            }
            tp.setTypeface(Typeface.DEFAULT);
            tp.setTextSize(dp(8.8f));
            tp.setAlpha((int) (textAlpha * 0.85f));
            CharSequence s = b.teacherText;
            c.drawText(s, 0, s.length(), r.left + pad, y + tp.getTextSize() * 0.92f, tp);
        }

        if (badge != null) {
            tp.setTypeface(Typeface.DEFAULT);
            tp.setTextSize(dp(8));
            tp.setAlpha(255);
            float tw = tp.measureText(badge);
            float bw = Math.min(tw + dp(7), innerW);
            RectF pr = tmpRect2;
            pr.set(r.left + pad, r.bottom - dp(13), r.left + pad + bw, r.bottom - dp(3));
            pPill.setColor(b.active ? 0x40FFFFFF : 0x33FFFFFF);
            c.drawRoundRect(pr, dp(3), dp(3), pPill);
            tp.setColor(0xFFFFFFFF);
            tp.setTextAlign(Paint.Align.CENTER);
            c.drawText(badge, pr.centerX(), pr.centerY() + tp.getTextSize() * 0.36f, tp);
            tp.setTextAlign(Paint.Align.LEFT);
        }
    }

    private StaticLayout wrap(String text, int width) {
        String s = text == null ? "" : text;
        if (width < 1) width = 1;
        if (Build.VERSION.SDK_INT >= 23) {
            return StaticLayout.Builder.obtain(s, 0, s.length(), tp, width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0, 1f)
                    .setIncludePad(false)
                    .build();
        }
        return new StaticLayout(s, tp, width, Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
    }

    /* ---------------- 触摸：点击 / 左右滑动切周 ---------------- */

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                downX = e.getX();
                downY = e.getY();
                downTime = System.currentTimeMillis();
                dragging = false;
                dragX = 0;
                sideBlocks = null;
                cancelAnim();
                return true;

            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (!dragging) {
                    if (Math.abs(dx) > dp(9) && Math.abs(dx) > Math.abs(dy) * 1.3f) {
                        dragging = true;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        prepareSide(dx < 0 ? 1 : -1);
                    } else if (Math.abs(dy) > dp(10)) {
                        return false; // 竖向手势交给外层滚动
                    }
                }
                if (dragging) {
                    float nx = dx * 0.55f;               // 跟手带阻尼
                    float lim = getWidth() * 0.72f;
                    if (nx > lim) nx = lim;
                    if (nx < -lim) nx = -lim;
                    if (sideBlocks == null) nx *= 0.28f; // 到第一周/最后一周，更粘
                    dragX = nx;
                    if (Build.VERSION.SDK_INT >= 16) postInvalidateOnAnimation();
                    else invalidate();
                    return true;
                }
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (dragging) {
                    boolean flip = sideBlocks != null && Math.abs(dragX) > getWidth() * 0.20f;
                    settle(flip);
                    return true;
                }
                boolean steady = Math.abs(e.getX() - downX) < dp(8) && Math.abs(e.getY() - downY) < dp(8);
                // 长按空白处：报一下最近一帧的绘制耗时，方便确认是不是够 60 帧（16.6ms）
                if (e.getActionMasked() == MotionEvent.ACTION_UP && steady
                        && System.currentTimeMillis() - downTime > 550) {
                    boolean onBlock = false;
                    for (int i = 0; i < blocks.size(); i++) {
                        Block b = blocks.get(i);
                        if (e.getX() >= b.l && e.getX() <= b.r && e.getY() >= b.t && e.getY() <= b.b) {
                            onBlock = true;
                            break;
                        }
                    }
                    if (!onBlock) {
                        android.widget.Toast.makeText(getContext(),
                                "最近一帧绘制 " + lastDrawMs + " 毫秒（≤16 毫秒即 60 帧）",
                                android.widget.Toast.LENGTH_SHORT).show();
                        return true;
                    }
                }
                if (e.getActionMasked() == MotionEvent.ACTION_UP
                        && Math.abs(e.getX() - downX) < dp(8) && Math.abs(e.getY() - downY) < dp(8)) {
                    for (int i = blocks.size() - 1; i >= 0; i--) {
                        Block b = blocks.get(i);
                        if (e.getX() >= b.l && e.getX() <= b.r && e.getY() >= b.t && e.getY() <= b.b) {
                            if (cb != null) cb.onTap(b.c, b.active);
                            return true;
                        }
                    }
                }
                return true;
            }
        }
        return true;
    }

    /** 准备旁边那一周的课程块（越界则没有，滑动会变成粘手回弹） */
    private void prepareSide(int dir) {
        int t = week + dir;
        if (st == null || t < 1 || t > st.totalWeeks) {
            sideBlocks = null;
            sideWeek = 0;
            return;
        }
        sideWeek = t;
        ArrayList<Block> sb = new ArrayList<Block>();
        buildBlocksFor(t, sb);
        sideBlocks = sb;
    }

    private void settle(final boolean flip) {
        cancelAnim();
        final float w = getWidth();
        float to = flip ? (dragX > 0 ? w : -w) : 0f;
        ValueAnimator va = ValueAnimator.ofFloat(dragX, to);
        va.setDuration(flip ? 200 : 170);
        va.setInterpolator(new DecelerateInterpolator(1.6f));
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                dragX = ((Float) a.getAnimatedValue()).floatValue();
                postInvalidateOnAnimation();
            }
        });
        va.addListener(new Animator.AnimatorListener() {
            @Override public void onAnimationEnd(Animator a) {
                if (flip && sideBlocks != null) {
                    week = sideWeek;
                    blocks.clear();
                    blocks.addAll(sideBlocks);
                    todayDay = 0;
                }
                sideBlocks = null;
                dragX = 0;
                dragging = false;
                anim = null;
                invalidate();
                if (flip && wcb != null) wcb.onWeekSwitch(week);
            }
            @Override public void onAnimationStart(Animator a) {}
            @Override public void onAnimationCancel(Animator a) {}
            @Override public void onAnimationRepeat(Animator a) {}
        });
        anim = va;
        va.start();
    }

    private void cancelAnim() {
        if (anim != null) {
            ValueAnimator a = anim;
            anim = null;
            a.cancel();
        }
    }

    /** 供外部做命中测试（暂未使用） */
    public Rect blockRectOf(Store.Course c) {
        for (Block b : blocks) {
            if (b.c == c) return new Rect((int) b.l, (int) b.t, (int) b.r, (int) b.b);
        }
        return null;
    }
}
