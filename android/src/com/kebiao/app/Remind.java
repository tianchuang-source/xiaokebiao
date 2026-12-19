/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/**
 * 上课提醒：按“下一节课的上课时间 - 提前分钟数”设一个精确闹钟，
 * 到点发系统通知（通知里写明课程、时间、楼号+教室），然后自动排下一节。
 * 不用常驻服务、不申请后台定位，耗电几乎为零。
 */
public class Remind {

    public static final String CH_ID = "kecheng_remind";

    public static final class Next {
        public Store.Course c;
        public Calendar start;
        public int week;
    }

    /** 找“从现在起最近的一节课” */
    public static Next next(Store st, long afterMs) {
        if (st == null) return null;
        Next best = null;
        Calendar now = Calendar.getInstance();
        long base = Math.max(now.getTimeInMillis(), afterMs);
        for (int off = 0; off <= 8; off++) {
            Calendar d = Store.dayStart(now);
            d.add(Calendar.DAY_OF_MONTH, off);
            int dow = (d.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1;   // 周一=1
            int wk = st.weekOf(d);
            if (wk < 1 || wk > st.totalWeeks) continue;
            for (int i = 0; i < st.courses.size(); i++) {
                Store.Course c = st.courses.get(i);
                if (c.day != dow) continue;
                if (!st.isActive(c, wk)) continue;
                Calendar s = (Calendar) d.clone();
                int[] hm = hhmm(st.timeStart[Math.min(15, Math.max(0, c.start - 1))]);
                if (hm == null) continue;
                s.set(Calendar.HOUR_OF_DAY, hm[0]);
                s.set(Calendar.MINUTE, hm[1]);
                s.set(Calendar.SECOND, 0);
                if (s.getTimeInMillis() <= base) continue;
                if (best == null || s.getTimeInMillis() < best.start.getTimeInMillis()) {
                    Next n = new Next();
                    n.c = c;
                    n.start = s;
                    n.week = wk;
                    best = n;
                }
            }
            if (best != null) return best;
        }
        return best;
    }

    static int[] hhmm(String s) {
        if (s == null) return null;
        String t = s.trim().replace('：', ':');
        int p = t.indexOf(':');
        if (p <= 0) return null;
        try {
            return new int[]{Integer.parseInt(t.substring(0, p).trim()),
                    Integer.parseInt(t.substring(p + 1).trim())};
        } catch (Exception e) {
            return null;
        }
    }

    /** 排下一次提醒（关了提醒就取消） */
    public static void schedule(Context ctx) {
        Store st = Store.get(ctx);
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pending(ctx, 0);
        am.cancel(pi);
        if (st == null || !st.remindOn || !st.bgSense) return;

        long now = System.currentTimeMillis();
        int lead = Math.max(1, st.remindLead);
        Next n = null;
        long base = now;
        // 逐节往后找：提醒时间已经过去的那几节跳过，避免刚提醒过又立刻重复提醒
        for (int i = 0; i < 30; i++) {
            Next t = next(st, base);
            if (t == null) break;
            if (t.start.getTimeInMillis() - lead * 60000L > now + 2000L) { n = t; break; }
            base = t.start.getTimeInMillis() + 1000L;
        }
        if (n == null) return;
        long at = n.start.getTimeInMillis() - lead * 60000L;
        if (at <= now) at = now + 1500;

        try {
            if (Build.VERSION.SDK_INT >= 23) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (Throwable e) {
            // 没有精确闹钟权限时退回普通闹钟（误差几分钟，但不至于不提醒）
            try { am.set(AlarmManager.RTC_WAKEUP, at, pi); } catch (Throwable ignored) {}
        }
    }

    private static PendingIntent pending(Context ctx, int code) {
        Intent i = new Intent(ctx, RemindReceiver.class);
        i.setAction("com.kebiao.app.REMIND");
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(ctx, code, i, flags);
    }

    /** 真正弹通知：课程名 + 时间 + 楼号教室 + 教师 */
    public static void fire(Context ctx) {
        Store st = Store.get(ctx);
        if (st == null || !st.remindOn || !st.bgSense) return;
        Next n = next(st, System.currentTimeMillis() - 20000L);
        if (n == null) return;
        push(ctx, n.c, n.start, st.remindLead);
    }

    public static void push(Context ctx, Store.Course c, Calendar start, int lead) {
        Store st = Store.get(ctx);
        boolean sound = st == null || st.remindSound;
        boolean vib = st == null || st.remindVibrate;
        boolean heads = st == null || st.remindHeadsUp;

        StringBuilder body = new StringBuilder();
        String t1 = start == null ? "" : String.format(java.util.Locale.US, "%02d:%02d",
                start.get(Calendar.HOUR_OF_DAY), start.get(Calendar.MINUTE));
        if (t1.length() > 0) body.append(t1).append(" 上课");
        if (c.room != null && c.room.length() > 0) body.append(" · ").append(c.room);
        if (c.start > 0) body.append(" · 第").append(c.start).append("-").append(c.end).append("节");
        if (c.teacher != null && c.teacher.length() > 0) body.append(" · ").append(c.teacher);

        String title = (lead > 0 ? lead + " 分钟后上：" : "马上上课：") + c.name;
        String tip = "\n\n提示：若经常收不到提醒，请在系统设置里允许本应用后台运行（自启动/省电白名单）。";

        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        // 渠道属性创建后不能改，所以按“响铃/震动/横幅”组合开不同渠道
        String chId = CH_ID + "_" + (sound ? "s1" : "s0") + (vib ? "v1" : "v0") + (heads ? "h1" : "h0");
        if (Build.VERSION.SDK_INT >= 26) {
            int imp = heads ? NotificationManager.IMPORTANCE_HIGH : NotificationManager.IMPORTANCE_DEFAULT;
            NotificationChannel ch = new NotificationChannel(chId, "上课提醒", imp);
            ch.setDescription("上课前提醒下一节课的课程、时间与教室");
            ch.enableVibration(vib);
            if (vib) ch.setVibrationPattern(new long[]{0, 220, 180, 220});
            ch.setSound(sound ? android.media.RingtoneManager.getDefaultUri(
                    android.media.RingtoneManager.TYPE_NOTIFICATION) : null, null);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(ctx, chId);
        else b = new Notification.Builder(ctx);

        // 纯提醒：点通知不进 App、不做任何跳转
        b.setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText(body.toString())
                .setStyle(new Notification.BigTextStyle().bigText(body.toString() + tip))
                .setAutoCancel(false)
                .setOngoing(false);

        if (Build.VERSION.SDK_INT >= 26) {
            // 渠道已决定声音/震动/横幅，这里不再叠加
        } else {
            int def = 0;
            if (sound) def |= Notification.DEFAULT_SOUND;
            if (vib) def |= Notification.DEFAULT_VIBRATE;
            b.setDefaults(def);
            if (!sound) b.setSound(null);
            b.setPriority(heads ? Notification.PRIORITY_HIGH : Notification.PRIORITY_DEFAULT);
        }
        try {
            nm.notify((int) (System.currentTimeMillis() % 100000), b.build());
        } catch (Throwable ignored) {}
    }

    /** 通知权限是否已给（API 33+ 需要用户同意） */
    public static boolean canNotify(Context ctx) {
        if (Build.VERSION.SDK_INT >= 33) {
            return ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
        }
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm == null || nm.areNotificationsEnabled();
    }
}
