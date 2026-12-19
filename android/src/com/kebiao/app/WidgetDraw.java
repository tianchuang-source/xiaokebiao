/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.Calendar;

/** 桌面小组件的绘制：圆角卡片 + 浅色课程块 + 左侧色条，周视图与日视图共用 */
public class WidgetDraw {

    private static final int CARD = 0xFFFFFFFF;
    private static final int INK = 0xFF1F2633;
    private static final int SUB = 0xFF8A94A6;
    private static final int LINE = 0x14000000;

    /* ---------------- 边框 ---------------- */
    public static final String[] BORDER_NAMES = new String[]{
            "无边框", "细线灰边", "深色描边", "主题蓝描边", "虚线描边", "双线描边"
    };

    public static String borderName(int i) {
        if (i < 0 || i >= BORDER_NAMES.length) return "无边框";
        return BORDER_NAMES[i];
    }

    /** 在圆角卡片外圈画边框，i 为样式索引 */
    private static void drawBorder(Canvas c, int w, int h, float radius, int style) {
        if (style <= 0) return;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        float sw = Math.max(1.6f, w * 0.006f);
        p.setStrokeWidth(sw);
        float inset = sw / 2f + 1f;
        RectF r = new RectF(inset, inset, w - inset, h - inset);
        if (style == 1) {
            p.setColor(0x33000000);
        } else if (style == 2) {
            p.setColor(0xFF2A3140);
        } else if (style == 3) {
            p.setColor(0xFF4C7DF0);
        } else if (style == 4) {
            p.setColor(0x55000000);
            p.setPathEffect(new android.graphics.DashPathEffect(
                    new float[]{w * 0.026f, w * 0.018f}, 0));
        } else if (style == 5) {
            p.setColor(0x33000000);
            p.setStrokeWidth(sw * 0.7f);
            c.drawRoundRect(new RectF(inset, inset, w - inset, h - inset), radius, radius, p);
            p.setColor(0xFF2A3140);
            p.setStrokeWidth(sw);
            float i2 = sw * 2.4f;
            c.drawRoundRect(new RectF(i2, i2, w - i2, h - i2), radius * 0.94f, radius * 0.94f, p);
            return;
        }
        c.drawRoundRect(r, radius, radius, p);
    }

    /* ---------------- 周视图 ---------------- */
    public static Bitmap week(Context ctx, Store st, int w, int h, int wk) {
        Bitmap bmp = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        if (st == null) return bmp;
        float pad = w * 0.030f;
        float radius = w * 0.045f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 外框：圆角、白底/图片/磨砂（图片与磨砂由调用方先铺，这里只画圆角白卡）
        c.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(new RectF(0, 0, w, h), radius, radius, android.graphics.Path.Direction.CW);
        c.clipPath(clip);
        if (st.wStyle == WidgetSkin.STYLE_PHOTO) {
            WidgetSkin.draw(ctx, c, w, h, st);
        } else {
            fill.setColor(st.wStyle == WidgetSkin.STYLE_FROST ? 0xEFFFFFFF : CARD);
            c.drawRect(0, 0, w, h, fill);
        }
        c.restore();

        int days = st.showWeekend ? 7 : 5;
        // 表头
        float headH = h * 0.115f;
        String head = "第 " + wk + " 周";
        p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        p.setColor(INK);
        p.setTextSize(Math.min(headH * 0.62f, w * 0.075f));
        c.drawText(head, pad, pad + headH * 0.72f, p);

        p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        p.setColor(SUB);
        p.setTextSize(Math.min(headH * 0.42f, w * 0.045f));
        String sub = st.parityCN(wk) + " · " + mondayText(st, wk);
        float tw = p.measureText(sub);
        c.drawText(sub, w - pad - tw, pad + headH * 0.70f, p);

        // 星期行
        float dayH = h * 0.085f;
        float gridTop = pad + headH + dayH;
        float leftW = 0;
        float colW = (w - 2 * pad - leftW) / days;
        Calendar[] mon = mondayCal(st, wk);
        p.setTextSize(Math.min(dayH * 0.38f, colW * 0.42f));
        p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        for (int i = 0; i < days; i++) {
            float cx = pad + leftW + colW * i + colW / 2f;
            p.setColor(INK);
            String d = "周" + Store.WD[i];
            c.drawText(d, cx - p.measureText(d) / 2f, pad + headH + dayH * 0.45f, p);
            if (mon != null) {
                p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                p.setColor(SUB);
                p.setTextSize(Math.min(dayH * 0.30f, colW * 0.34f));
                String dn = (mon[i].get(Calendar.MONTH) + 1) + "/" + mon[i].get(Calendar.DAY_OF_MONTH);
                c.drawText(dn, cx - p.measureText(dn) / 2f, pad + headH + dayH * 0.86f, p);
                p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
                p.setTextSize(Math.min(dayH * 0.38f, colW * 0.42f));
            }
        }

        // 网格
        Paint line = new Paint();
        line.setColor(LINE);
        line.setStrokeWidth(Math.max(1, w * 0.0016f));
        float gridBottom = h - pad;
        float rowH = (gridBottom - gridTop) / st.periodsPerDay;
        for (int i = 0; i <= days; i++) {
            float x = pad + leftW + colW * i;
            c.drawLine(x, gridTop, x, gridBottom, line);
        }
        for (int r = 0; r <= st.periodsPerDay; r++) {
            float y = gridTop + rowH * r;
            c.drawLine(pad, y, w - pad, y, line);
        }

        // 课程块
        for (int i = 0; i < st.courses.size(); i++) {
            Store.Course co = st.courses.get(i);
            if (co.day < 1 || co.day > days) continue;
            if (!st.isActive(co, wk)) continue;
            float x = pad + colW * (co.day - 1) + colW * 0.03f;
            float bw = colW * 0.94f;
            float y = gridTop + rowH * (co.start - 1) + rowH * 0.06f;
            float bh = rowH * Math.max(1, co.end - co.start + 1) - rowH * 0.12f;
            int col = Store.colorOf(co.color, 0xFF6E8EF8);
            fill.setColor(0xF2FFFFFF);
            c.drawRoundRect(new RectF(x, y, x + bw, y + bh), bw * 0.10f, bw * 0.10f, fill);
            fill.setColor(col);
            c.drawRoundRect(new RectF(x, y, x + bw * 0.075f, y + bh), bw * 0.04f, bw * 0.04f, fill);
            drawName(c, co, x + bw * 0.14f, y, bw * 0.83f, bh, col);
        }
        drawBorder(c, w, h, radius, st.wBorder);
        return bmp;
    }

    private static void drawName(Canvas c, Store.Course co, float x, float y, float w, float h, int col) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float size = Math.min(h * 0.34f, w * 0.30f);
        size = Math.max(size, 9f);
        p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        p.setTextSize(size);
        p.setColor(INK);
        ArrayList<String> lines = wrap(co.name == null ? "" : co.name, p, w);
        float ty = y + h * 0.12f + size * 0.95f;
        int maxLines = Math.max(1, (int) ((h * 0.62f) / (size * 1.12f)));
        for (int i = 0; i < lines.size() && i < maxLines; i++) {
            c.drawText(lines.get(i), x, ty, p);
            ty += size * 1.12f;
        }
        if (co.room != null && co.room.length() > 0 && h > size * 2.4f) {
            p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            p.setTextSize(size * 0.72f);
            p.setColor(SUB);
            c.drawText(ellipsize(co.room, p, w), x, y + h - h * 0.10f, p);
        }
    }

    private static ArrayList<String> wrap(String s, Paint p, float w) {
        ArrayList<String> out = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            cur.append(s.charAt(i));
            if (p.measureText(cur.toString()) > w) {
                cur.deleteCharAt(cur.length() - 1);
                if (cur.length() > 0) out.add(cur.toString());
                cur = new StringBuilder();
                cur.append(s.charAt(i));
            }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private static String ellipsize(String s, Paint p, float w) {
        if (p.measureText(s) <= w) return s;
        String t = s;
        while (t.length() > 1 && p.measureText(t + "…") > w) t = t.substring(0, t.length() - 1);
        return t + "…";
    }

    private static Calendar[] mondayCal(Store st, int wk) {
        try {
            Calendar mon = st.dateOf(wk, 1);
            Calendar[] out = new Calendar[7];
            for (int i = 0; i < 7; i++) {
                Calendar d = (Calendar) mon.clone();
                d.add(Calendar.DAY_OF_MONTH, i);
                out[i] = d;
            }
            return out;
        } catch (Throwable e) {
            return null;
        }
    }

    private static String mondayText(Store st, int wk) {
        try {
            Calendar a = st.dateOf(wk, 1);
            Calendar b = (Calendar) a.clone();
            b.add(Calendar.DAY_OF_MONTH, 6);
            return (a.get(Calendar.MONTH) + 1) + "/" + a.get(Calendar.DAY_OF_MONTH)
                    + "–" + (b.get(Calendar.MONTH) + 1) + "/" + b.get(Calendar.DAY_OF_MONTH);
        } catch (Throwable e) {
            return "";
        }
    }

    /* ---------------- 日视图 ---------------- */
    public static Bitmap day(Context ctx, Store st, int w, int h) {
        Bitmap bmp = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        if (st == null) return bmp;
        float pad = w * 0.032f;
        float radius = w * 0.05f;
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        c.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(new RectF(0, 0, w, h), radius, radius, android.graphics.Path.Direction.CW);
        c.clipPath(clip);
        if (st.wStyle == WidgetSkin.STYLE_PHOTO) WidgetSkin.draw(ctx, c, w, h, st);
        else {
            fill.setColor(st.wStyle == WidgetSkin.STYLE_FROST ? 0xEFFFFFFF : CARD);
            c.drawRect(0, 0, w, h, fill);
        }
        c.restore();

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int dow = (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1;
        int wk = st.currentWeek();
        Calendar[] mon = mondayCal(st, wk);
        String date = "";
        if (mon != null && dow >= 1 && dow <= 7) {
            Calendar d = mon[dow - 1];
            date = (d.get(Calendar.MONTH) + 1) + "月" + d.get(Calendar.DAY_OF_MONTH) + "日";
        }
        p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        p.setTextSize(h * 0.12f);
        p.setColor(INK);
        c.drawText("周" + Store.WD[dow - 1] + "  第 " + wk + " 周", pad, pad + p.getTextSize(), p);
        p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        p.setTextSize(h * 0.085f);
        p.setColor(SUB);
        float tw = p.measureText(date);
        c.drawText(date, w - pad - tw, pad + p.getTextSize() * 1.25f, p);

        ArrayList<Store.Course> list = st.activeOn(wk, dow);
        float y = pad + p.getTextSize() * 2.6f;
        float avail = h - y - pad;
        if (list.isEmpty()) {
            p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            p.setTextSize(h * 0.11f);
            p.setColor(SUB);
            c.drawText("今天没课，好好休息", pad, y + p.getTextSize(), p);
            drawBorder(c, w, h, radius, st.wBorder);
            return bmp;
        }
        int n = Math.min(list.size(), 4);
        float rowH = Math.min(avail / n, h * 0.26f);
        for (int i = 0; i < n; i++) {
            Store.Course co = list.get(i);
            float top = y + i * rowH;
            float bh = rowH * 0.86f;
            int col = Store.colorOf(co.color, 0xFF6E8EF8);
            fill.setColor(0xF2FFFFFF);
            c.drawRoundRect(new RectF(pad, top, w - pad, top + bh), bh * 0.16f, bh * 0.16f, fill);
            fill.setColor(col);
            c.drawRoundRect(new RectF(pad, top, pad + w * 0.018f, top + bh), w * 0.009f, w * 0.009f, fill);

            p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            p.setTextSize(Math.min(bh * 0.40f, w * 0.052f));
            p.setColor(INK);
            c.drawText(ellipsize(co.name, p, w - pad * 2 - w * 0.30f), pad + w * 0.035f, top + bh * 0.45f, p);

            p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            p.setTextSize(Math.min(bh * 0.30f, w * 0.040f));
            p.setColor(SUB);
            String t = st.timeStart[Math.min(15, Math.max(0, co.start - 1))];
            String tm = t == null || t.length() == 0 ? ("第" + co.start + "节") : t;
            StringBuilder sb = new StringBuilder(tm);
            if (co.room != null && co.room.length() > 0) sb.append("  ").append(co.room);
            c.drawText(ellipsize(sb.toString(), p, w - pad * 2 - w * 0.05f), pad + w * 0.035f, top + bh * 0.86f, p);
        }
        drawBorder(c, w, h, radius, st.wBorder);
        return bmp;
    }
}
