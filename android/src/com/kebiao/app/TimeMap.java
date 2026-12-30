/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用.
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把“上课时间”换算成节次。
 *
 * 有些教务系统的课表不写“第1-2节”，只写时间（08:00-09:40）；还有些系统的行首是时间而不是节次。
 * 这里按用户设置的作息表（第 1 节从 08:00 开始、每节 45 分钟…）反推是哪几节，
 * 比“按行号顺序往后数”可靠得多——尤其是有大课间、午休、晚上加课的时候。
 *
 * 纯 Java，方便在电脑上回归测试。
 */
public class TimeMap {

    /** 起点允许的偏差：教务系统写的 08:00 有时对应作息表里的 07:55 */
    private static final int TOL_START = 25;
    /** 终点允许的偏差 */
    private static final int TOL_END = 30;

    private static final Pattern SPAN = Pattern.compile(
            "(\\d{1,2})[:：](\\d{2})\\s*[-–—－~～﹘至到]\\s*(\\d{1,2})[:：](\\d{2})");
    private static final Pattern ONE = Pattern.compile("(\\d{1,2})[:：](\\d{2})");

    /** 文本里有没有时间段 */
    public static boolean hasSpan(String s) {
        return s != null && SPAN.matcher(s).find();
    }

    /** 取第一个时间段：返回 {开始分钟, 结束分钟}；只有一个时刻则结束=开始+45 */
    public static int[] span(String s) {
        if (s == null) return null;
        Matcher m = SPAN.matcher(s);
        if (m.find()) {
            int a = hm(m.group(1), m.group(2)), b = hm(m.group(3), m.group(4));
            if (a >= 0 && b > a) return new int[]{a, b};
        }
        Matcher o = ONE.matcher(s);
        if (o.find()) {
            int a = hm(o.group(1), o.group(2));
            if (a >= 0) return new int[]{a, Math.min(24 * 60 - 1, a + Store.CLASS_MIN)};
        }
        return null;
    }

    private static int hm(String h, String mi) {
        try {
            int hh = Integer.parseInt(h), mm = Integer.parseInt(mi);
            if (hh < 0 || hh > 24 || mm < 0 || mm > 59) return -1;
            if (hh == 24) return mm == 0 ? 24 * 60 : -1;
            return hh * 60 + mm;
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * 时间段 → 节次区间。示例：作息 1 节 08:00-08:45、2 节 08:55-09:40，
     * 页面写 “08:00-09:40” → {1,2}；写 “10:00-11:40” → {3,4}。
     *
     * @param starts 每天各节的开始时间（HH:mm），长度 >= 1
     * @param ends   每天各节的结束时间（HH:mm）
     */
    public static int[] periods(String text, String[] starts, String[] ends, int maxPeriod) {
        int[] sp = span(text);
        if (sp == null) return null;
        return map(sp[0], sp[1], starts, ends, maxPeriod);
    }

    /** 直接用分钟数换算节次 */
    public static int[] map(int startMin, int endMin, String[] starts, String[] ends, int maxPeriod) {
        if (starts == null || ends == null || starts.length == 0) return null;
        if (startMin < 0) return null;
        int n = Math.min(Math.min(starts.length, ends.length), Math.max(1, maxPeriod));
        if (n <= 0) return null;

        int bestI = -1, bestDiff = Integer.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            int s = Store.hmToMin(starts[i]);
            if (s < 0) continue;
            int d = Math.abs(s - startMin);
            if (d < bestDiff) { bestDiff = d; bestI = i; }
        }
        if (bestI < 0 || bestDiff > TOL_START) return null;

        int last = bestI;
        if (endMin > 0) {
            for (int i = bestI; i < n; i++) {
                int e = Store.hmToMin(ends[i]);
                if (e < 0) continue;
                if (e <= endMin + TOL_END) last = i;
            }
        }
        int start = bestI + 1, end = Math.max(start, last + 1);
        if (start > maxPeriod) return null;
        return new int[]{start, Math.min(end, maxPeriod)};
    }
}
