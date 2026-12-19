/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

/**
 * 词表把关：哪些词是“页面上的标题/表头/说明文字”，不是课名、不是老师、不是教室。
 *
 * 典型事故：把课表页的标题「2026-2027学年第1学期××的课表 学号：…」当成课名，
 * 把表头「时间段」当成教师。这里统一挡住。
 */
public class Dict {

    /** 出现这些词的，一定不是课名 */
    private static final String[] BAD_NAME = {
            "课表", "学号", "学期", "学年", "时间段", "打印时间", "考核方式", "学时组成",
            "教学班", "备注", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六",
            "星期日", "周一", "周二", "周三", "周四", "周五", "周六", "周日",
            "上午", "下午", "晚上", "节次", "时间", "教师", "地点", "学分", "周学时",
            "本科", "专科", "年级", "班级", "姓名", "成绩", "合计", "总数", "序号",
            "课程性质", "课程类别", "开课", "学院", "教研室", "学生", "导师", "选课"
    };

    /** 这些词不是人名 */
    private static final String[] BAD_TEACHER = {
            "时间", "教师", "老师", "地点", "节次", "周次", "课程", "名称", "学号", "班级",
            "学分", "学时", "理论", "实践", "实验", "考试", "考核", "上午", "下午", "晚上",
            "校区", "教室", "备注", "安排", "方式", "内容", "阶段", "类型", "性质", "要求"
    };

    /** 课名是否合格 */
    public static boolean nameOk(String raw) {
        if (raw == null) return false;
        String n = raw.trim();
        if (n.length() < 2 || n.length() > 40) return false;
        if (!n.matches(".*[\\u4e00-\\u9fa5].*")) return false;      // 至少要有一个汉字
        for (int i = 0; i < BAD_NAME.length; i++) {
            if (n.indexOf(BAD_NAME[i]) >= 0) return false;
        }
        // 只剩标点/符号
        String only = n.replaceAll("[\\s\\u3000\\u00a0★☆◆■●◎▪▫*·•\\-—_,，。.、:：;；/\\\\|()（）\\[\\]【】]", "");
        if (only.length() == 0) return false;
        return true;
    }

    /** 教师名是否合格：2-4 个汉字，且不是表头/说明词 */
    public static boolean teacherOk(String raw) {
        if (raw == null) return false;
        String t = raw.replaceAll("[\\s\\u3000\\u00a0*＊]", "");
        if (!t.matches("[\\u4e00-\\u9fa5·]{2,4}")) return false;
        for (int i = 0; i < BAD_TEACHER.length; i++) {
            if (t.indexOf(BAD_TEACHER[i]) >= 0) return false;
        }
        if (t.indexOf("段") >= 0 || t.indexOf("间") >= 0) return false;
        return true;
    }

    /** 课名收尾清理：去掉“-理论-实践”“（理论）”这类后缀 */
    public static String trimName(String raw) {
        if (raw == null) return "";
        String n = raw.trim();
        n = n.replaceAll("[-—－_/\\\\|\\s]*(理论|实践|实验)(\\s*[-—－_/\\\\|]\\s*(理论|实践|实验))*\\s*$", "");
        n = n.replaceAll("[-—－_/\\\\|\\s]+$", "");
        n = n.replaceAll("^[-—－_/\\\\|\\s]+", "");
        return n.trim();
    }
}
