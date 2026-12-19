/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.widget.RemoteViews;

/** 桌面小组件（唯一入口）：按设置显示周视图或日视图 */
public class WidgetProvider extends AppWidgetProvider {

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int i = 0; i < ids.length; i++) {
            try { mgr.updateAppWidget(ids[i], build(ctx, mgr, ids[i])); } catch (Throwable ignored) {}
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager mgr, int id, android.os.Bundle o) {
        try { mgr.updateAppWidget(id, build(ctx, mgr, id)); } catch (Throwable ignored) {}
    }

    @Override
    public void onEnabled(Context ctx) { refresh(ctx); }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (intent != null && "com.kebiao.app.WIDGET_TOGGLE".equals(intent.getAction())) {
            Store st = Store.get(ctx);
            if (st != null) {
                st.widgetMode = st.widgetMode == 0 ? 1 : 0;
                st.save();
            }
            refresh(ctx);
        }
    }

    public static RemoteViews build(Context ctx, AppWidgetManager mgr, int id) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_view);
        try {
            int w = Math.max(320, mgr.getAppWidgetOptions(id).getInt("appWidgetMinWidth", 250) * 2);
            int h = Math.max(180, mgr.getAppWidgetOptions(id).getInt("appWidgetMinHeight", 200) * 2);
            Store st = Store.get(ctx);
            Bitmap bmp = st.widgetMode == 1
                    ? WidgetDraw.day(ctx, st, w, h)
                    : WidgetDraw.week(ctx, st, w, h, st.currentWeek());
            rv.setImageViewBitmap(R.id.widget_img, bmp);
            rv.setTextViewText(R.id.widget_switch, st.widgetMode == 1 ? "周" : "日");
        } catch (Throwable e) {
            try {
                Bitmap b = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888);
                android.graphics.Canvas c = new android.graphics.Canvas(b);
                c.drawColor(0xFFFFFFFF);
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                p.setColor(0xFF9AA4B2);
                p.setTextSize(36);
                c.drawText("小课表 · 点开应用刷新", 30, 200, p);
                rv.setImageViewBitmap(R.id.widget_img, b);
            } catch (Throwable ignored) {}
        }
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int pf = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) pf |= PendingIntent.FLAG_IMMUTABLE;
        rv.setOnClickPendingIntent(R.id.widget_img, PendingIntent.getActivity(ctx, 11, open, pf));

        Intent t = new Intent(ctx, WidgetProvider.class);
        t.setAction("com.kebiao.app.WIDGET_TOGGLE");
        rv.setOnClickPendingIntent(R.id.widget_switch, PendingIntent.getBroadcast(ctx, 12, t, pf));
        return rv;
    }

    public static void refresh(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new android.content.ComponentName(ctx, WidgetProvider.class));
            for (int i = 0; i < ids.length; i++) mgr.updateAppWidget(ids[i], build(ctx, mgr, ids[i]));
        } catch (Throwable ignored) {}
    }
}
