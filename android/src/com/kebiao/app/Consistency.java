/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import java.util.ArrayList;

/**
 * 同一节课的“体检复核”。
 *
 * 用户定的规则：课名 + 星期 + 节次 + 周数 一致 → 就是同一节课。
 * 如果这时候出现两个不同的地点（或两个不同的老师），那一定是解析把字段串错了，
 * 不能当成两节课保留，而要“重新检查”：回到页面原文里核对，选能对上的那个。
 *
 * 判定顺序：
 *   1) 两个地点互相包含（国401 / 西校区 国401）→ 并成一个
 *   2) 只有一方能在页面原文里找到 → 用那一方
 *   3) 都找得到（或都找不到）→ 取更长、且带校区信息的那个
 */
public class Consistency {

    /** 本轮修正提示，交给预览页展示 */
    public static final ArrayList<String> pending = new ArrayList<String>();

    public static ArrayList<String> fix(ArrayList<HtmlImporter.Item> items, String rawText) {
        ArrayList<String> warns = new ArrayList<String>();
        if (items == null || items.size() < 2) return warns;
        String raw = rawText == null ? "" : rawText.replaceAll("[\\s\\u3000\\u00a0]+", "");

        for (int i = 0; i < items.size(); i++) {
            HtmlImporter.Item a = items.get(i);
            if (a == null) continue;
            for (int j = items.size() - 1; j > i; j--) {
                HtmlImporter.Item b = items.get(j);
                if (b == null) continue;
                if (a.day != b.day || a.start != b.start || a.end != b.end) continue;
                if (!CourseKey.name(a.name).equals(CourseKey.name(b.name))) continue;

                String ra = CourseKey.room(a.room), rb = CourseKey.room(b.room);
                String ta = CourseKey.teacher(a.teacher), tb = CourseKey.teacher(b.teacher);

                if (ra.equals(rb) && ta.equals(tb)) {   // 地点教师都一样：同一节，周次取并集
                    a.weekSpec = ImportQA.unionWeeks(a.weekSpec, b.weekSpec);
                    HtmlImporter.Item keep = fuller(a, b);
                    a.room = keep.room;
                    a.teacher = keep.teacher;
                    if (a.note == null || a.note.length() == 0) a.note = b.note;
                    items.remove(j);
                    continue;
                }
                if (!sameSlot(a, b)) continue;          // 周次有交集才算“同一时段冲突”
                if (!ra.equals(rb)) {
                    String pick = pickRoom(a.room, b.room, raw);
                    if (pick != null) {
                        String other = pick.equals(a.room) ? b.room : a.room;
                        if (other != null && other.length() > 0) {
                            warns.add("「" + CourseKey.cleanName(a.name) + "」同一时间读到两个地点（"
                                    + a.room + " / " + b.room + "），已按原文校正为 " + pick);
                        }
                        a.room = pick;
                    }
                }
                if (!ta.equals(tb)) {
                    String pickT = pickTeacher(a.teacher, b.teacher, raw);
                    if (pickT != null) a.teacher = pickT;
                }
                // 合并后删掉多余那条（同一节只留一条）
                a.weekSpec = ImportQA.unionWeeks(a.weekSpec, b.weekSpec);
                if (a.note == null || a.note.length() == 0) a.note = b.note;
                items.remove(j);
            }
        }
        // 先剔掉“不像课程名”的条目（页面标题、学号、图例这类），它们会抢走真正的课
        for (int i = items.size() - 1; i >= 0; i--) {
            HtmlImporter.Item it = items.get(i);
            if (it == null) { items.remove(i); continue; }
            String nm = ImportQA.stripTags(it.name == null ? "" : it.name).trim();
            nm = nm.replace("★", "").replace("☆", "").trim();
            it.name = nm;
            if (nm.length() == 0 || !Dict.nameOk(Dict.trimName(nm))) {
                items.remove(i);
            }
        }

        // 同名 + 同一天 + 同一节：一定是同一门课读了两遍，直接并成一门（周次取并集）
        for (int i = items.size() - 1; i >= 0; i--) {
            HtmlImporter.Item a = items.get(i);
            if (a == null) continue;
            for (int j = i - 1; j >= 0; j--) {
                HtmlImporter.Item b = items.get(j);
                if (b == null) continue;
                if (a.day != b.day || a.start != b.start || a.end != b.end) continue;
                if (!CourseKey.name(a.name).equals(CourseKey.name(b.name))) continue;
                b.weekSpec = ImportQA.unionWeeks(b.weekSpec, a.weekSpec);
                if (len(b.room) == 0) b.room = a.room;
                if (len(b.teacher) == 0) b.teacher = a.teacher;
                items.remove(i);
                break;
            }
        }

        // 课表绝不冲突：同一天同一节、周次有交集的，只留一条
        warns.addAll(resolveConflicts(items));

        // 一个格子里挤了太多“课”，多半是把说明文字也读成了课：只留名字最像课程的几条
        for (int d = 1; d <= 7; d++) {
            for (int st = 1; st <= 14; st++) {
                ArrayList<HtmlImporter.Item> slot = new ArrayList<HtmlImporter.Item>();
                for (int i = 0; i < items.size(); i++) {
                    HtmlImporter.Item x = items.get(i);
                    if (x.day == d && x.start == st) slot.add(x);
                }
                if (slot.size() <= 4) continue;
                // 按“名字长度 + 有教室/教师”排序，留前 4
                java.util.Collections.sort(slot, new java.util.Comparator<HtmlImporter.Item>() {
                    @Override public int compare(HtmlImporter.Item a, HtmlImporter.Item b) {
                        return score(b) - score(a);
                    }
                });
                for (int k = slot.size() - 1; k >= 4; k--) items.remove(slot.get(k));
                warns.add("周" + Store.WD[d - 1] + " 第" + st + "节 读到 " + slot.size()
                        + " 条，已保留最可能的 4 条（其余多为表头/说明文字）");
            }
        }
        if (!warns.isEmpty()) pending.addAll(warns);
        return warns;
    }

    /** 逐天复核：保证同一天没有任何两节课在“节次+周次”上重叠 */
    public static ArrayList<String> resolveConflicts(ArrayList<HtmlImporter.Item> items) {
        ArrayList<String> out = new ArrayList<String>();
        if (items == null) return out;
        for (int day = 1; day <= 7; day++) {
            ArrayList<HtmlImporter.Item> dayItems = new ArrayList<HtmlImporter.Item>();
            for (int i = 0; i < items.size(); i++) {
                HtmlImporter.Item it = items.get(i);
                if (it != null && it.day == day) dayItems.add(it);
            }
            for (int i = 0; i < dayItems.size(); i++) {
                HtmlImporter.Item a = dayItems.get(i);
                for (int j = dayItems.size() - 1; j > i; j--) {
                    HtmlImporter.Item b = dayItems.get(j);
                    boolean periodHit = !(b.end < a.start || b.start > a.end);
                    if (!periodHit) continue;
                    if (!GluedImporter.weeksCross(a.weekSpec, b.weekSpec)) continue;
                    if (CourseKey.name(a.name).equals(CourseKey.name(b.name))) {
                        a.weekSpec = ImportQA.unionWeeks(a.weekSpec, b.weekSpec);
                        if (len(a.room) == 0) a.room = b.room;
                        if (len(a.teacher) == 0) a.teacher = b.teacher;
                        dayItems.remove(j);
                        items.remove(b);
                        continue;
                    }
                    // 不同课撞在一起，一定是某格读错了：留信息更全的
                    int sa = score(a), sb = score(b);
                    HtmlImporter.Item drop = sb > sa ? a : b;
                    String kept = drop == a ? b.name : a.name;
                    items.remove(drop);
                    dayItems.remove(drop);
                    out.add("周" + Store.WD[day - 1] + " 第" + Math.min(a.start, b.start) + "-"
                            + Math.max(a.end, b.end) + " 节读出了两门课（" + a.name + " / " + b.name
                            + "），已保留「" + kept + "」");
                    if (drop == a) { i--; break; }
                }
            }
        }
        return out;
    }

    private static int score(HtmlImporter.Item it) {
        int s = it.name == null ? 0 : it.name.length();
        if (it.room != null && it.room.length() > 0) s += 6;
        if (it.teacher != null && it.teacher.length() > 0) s += 6;
        if (it.weekSpec != null && it.weekSpec.length() > 0) s += 2;
        return s;
    }

    /** 课名 + 星期 + 节次 + 周数 一致 */
    public static boolean sameSlot(HtmlImporter.Item a, HtmlImporter.Item b) {
        if (a.day != b.day || a.start != b.start || a.end != b.end) return false;
        if (!CourseKey.name(a.name).equals(CourseKey.name(b.name))) return false;
        String wa = CourseKey.weeks(a.weekSpec), wb = CourseKey.weeks(b.weekSpec);
        if (wa.length() == 0 || wb.length() == 0) return wa.equals(wb);
        // 周次有交集就算同一时段上的冲突（可能是单双周写错、范围写错）
        String[] sa = wa.split(","), sb = wb.split(",");
        for (int i = 0; i < sa.length; i++) {
            for (int k = 0; k < sb.length; k++) {
                if (sa[i].equals(sb[k])) return true;
            }
        }
        return false;
    }

    static HtmlImporter.Item fuller(HtmlImporter.Item a, HtmlImporter.Item b) {
        int sa = len(a.room) + len(a.teacher) + len(a.note);
        int sb = len(b.room) + len(b.teacher) + len(b.note);
        return sb > sa ? b : a;
    }

    /** 两个地点里挑一个：优先能在原文对上的，其次更完整的 */
    static String pickRoom(String r1, String r2, String raw) {
        String n1 = CourseKey.room(r1), n2 = CourseKey.room(r2);
        if (n1.length() == 0) return n2.length() == 0 ? null : r2;
        if (n2.length() == 0) return r1;
        if (n1.equals(n2)) return len(r1) >= len(r2) ? r1 : r2;
        if (n1.contains(n2)) return r1;
        if (n2.contains(n1)) return r2;
        boolean in1 = raw.length() > 0 && raw.contains(n1);
        boolean in2 = raw.length() > 0 && raw.contains(n2);
        if (in1 && !in2) return r1;
        if (in2 && !in1) return r2;
        return len(r1) >= len(r2) ? r1 : r2;
    }

    static String pickTeacher(String t1, String t2, String raw) {
        String n1 = CourseKey.teacher(t1), n2 = CourseKey.teacher(t2);
        if (n1.length() == 0) return n2.length() == 0 ? null : t2;
        if (n2.length() == 0) return t1;
        if (n1.equals(n2)) return t1;
        if (n1.contains(n2)) return t1;
        if (n2.contains(n1)) return t2;
        boolean in1 = raw.length() > 0 && raw.contains(n1);
        boolean in2 = raw.length() > 0 && raw.contains(n2);
        if (in1 && !in2) return t1;
        if (in2 && !in1) return t2;
        return t1;
    }

    private static int len(String s) {
        return s == null ? 0 : s.length();
    }
}
