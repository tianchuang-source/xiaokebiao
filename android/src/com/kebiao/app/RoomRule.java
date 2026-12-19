/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

/**
 * 教室号的判定规则（按用户要求）：
 *   必须是「楼名 + 房间号」或「实验室/机房名 + 房间号」，楼名可以用简称（国101 = 国交101）；
 *   不符合这条的一律视为“没有教室”，不往课表里写。
 *
 * 另外保留两类不含房间号也成立的地点：操场/运动场这类露天场地，和“XX实验室/机房/教室”这种本身即教室的名字。
 */
public class RoomRule {

    /** 楼/馆类建筑名 */
    private static final String[] BUILDING = {
            "楼", "馆", "厦", "中心", "实验室", "机房", "教室", "实训室", "基地", "厅", "礼堂"
    };

    /** 露天场地：不需要房间号 */
    private static final String[] OPEN_AREA = {
            "操场", "运动场", "球场", "体育馆", "体育场", "广场", "田径场", "篮球场"
    };

    /** 本身就是一个教室的名字 */
    private static final String[] SELF_ROOM = {
            "实验室", "机房", "实训室", "基地", "教室", "报告厅", "语音室", "画室"
    };

    /** 清洗并校验：合格就返回规范写法，不合格返回空串（=没有教室） */
    public static String fix(String raw) {
        if (raw == null) return "";
        String s = raw.replace("@", " ").replaceAll("[\\s\\u3000\\u00a0]+", " ").trim();
        s = s.replaceAll("^[,，、;；:：\\-]+", "").replaceAll("[,，、;；:：\\-]+$", "");
        if (s.length() == 0) return "";
        if (s.length() > 30) return "";
        String all = s.replace(" ", "");

        // 去掉开头的校区说法，单留“西校区”不算教室
        String core = all.replace("西校区", "").replace("东校区", "").replace("南校区", "")
                .replace("北校区", "").replace("新校区", "").replace("校本部", "");
        if (core.length() == 0) return "";

        boolean digit = core.matches(".*\\d.*");
        if (containsAny(core, OPEN_AREA)) return s;                    // 西区操场
        if (containsAny(core, SELF_ROOM)) return s;                     // 储能实验室 / 物理机房
        if (containsAny(core, BUILDING) && digit) return s;             // 科技楼302 / 科技楼 405

        // 简称 + 房间号：国101 / 聚115 / 国交101（只有汉字简称，避免把课程代码当教室）
        if (core.matches("[\\u4e00-\\u9fa5]{1,3}\\d{1,4}")) return s;
        if (core.matches("[\\u4e00-\\u9fa5]{1,3}[A-Za-z]?\\d{1,4}")) return s;

        return "";
    }

    public static boolean valid(String raw) {
        return fix(raw).length() > 0;
    }

    private static boolean containsAny(String s, String[] words) {
        for (int i = 0; i < words.length; i++) {
            if (s.indexOf(words[i]) >= 0) return true;
        }
        return false;
    }
}
