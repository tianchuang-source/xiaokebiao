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
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

/** 桌面小组件的皮肤：白底 / 自定义图片 / 磨砂半透，供周视图和日视图共用 */
public class WidgetSkin {

    public static final int STYLE_WHITE = 0;
    public static final int STYLE_PHOTO = 1;
    public static final int STYLE_FROST = 2;

    public static String name(int s) {
        if (s == STYLE_PHOTO) return "自定义图片";
        if (s == STYLE_FROST) return "磨砂半透";
        return "白底";
    }

    /** 按当前设置铺小组件背景（坐标单位跟画布一致，都是像素） */
    public static void draw(Context ctx, Canvas c, int w, int h, Store st) {
        if (w <= 0 || h <= 0) return;
        int style = st == null ? STYLE_WHITE : st.wStyle;
        int dim = st == null ? 55 : Math.max(0, Math.min(90, st.wDim));
        if (style == STYLE_PHOTO && st != null && st.wBg != null && st.wBg.length() > 0) {
            Bitmap bg = null;
            try { bg = BitmapFactory.decodeFile(st.wBg); } catch (Throwable ignored) {}
            if (bg != null) {
                centerCrop(c, bg, w, h);
                Paint veil = new Paint();
                veil.setColor(0xFFFFFFFF);
                veil.setAlpha(dim * 255 / 100);
                c.drawRect(0, 0, w, h, veil);
                return;
            }
        }
        Paint p = new Paint();
        p.setColor(0xFFFFFFFF);
        if (style == STYLE_FROST) p.setAlpha(215);
        c.drawRect(0, 0, w, h, p);
    }

    /** 把图片按“铺满裁切”的方式画进 w×h，不拉伸变形 */
    private static void centerCrop(Canvas c, Bitmap bg, int w, int h) {
        int bw = bg.getWidth(), bh = bg.getHeight();
        if (bw <= 0 || bh <= 0) return;
        float sc = Math.max((float) w / bw, (float) h / bh);
        int cw = Math.min(bw, Math.round(w / sc));
        int ch = Math.min(bh, Math.round(h / sc));
        int sx = (bw - cw) / 2, sy = (bh - ch) / 2;
        Rect src = new Rect(sx, sy, sx + cw, sy + ch);
        Rect dst = new Rect(0, 0, w, h);
        c.drawBitmap(bg, src, dst, new Paint(Paint.FILTER_BITMAP_FLAG));
    }
}
