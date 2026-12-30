/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TreeSet;
import java.util.UUID;

/** 数据模型 + 周次计算 + 本地存储 */
public class Store {

    public static final String[] WD = {"一", "二", "三", "四", "五", "六", "日"};
    public static final String[] PALETTE = {
            "#F1879C", "#7FA6F2", "#6FCFB6", "#89D48F", "#EFA85C",
            "#9E96EE", "#5FB6E0", "#D79BE0", "#E5A0B8", "#7EC8C4"};

    public static int colorOf(String hex, int def) {
        try { return android.graphics.Color.parseColor(hex); } catch (Exception e) { return def; }
    }

    /** 按课程名散列取色，同一门课颜色始终一致 */
    public static int colorFor(String name) {
        int h = name == null ? 0 : Math.abs(name.hashCode());
        return colorOf(PALETTE[h % PALETTE.length], 0xFF4C7DF0);
    }

    private static Store inst;

    public static synchronized Store get(Context c) {
        if (inst == null) {
            inst = new Store();
            inst.load(c);
        }
        return inst;
    }

    /* ---------------- 课程 ---------------- */
    public static class Course {
        public String id = "";
        public String name = "";
        public String teacher = "";
        public String room = "";
        public String weekSpec = "1-16";
        public String note = "";
        public String color = PALETTE[0];
        public int day = 1, start = 1, end = 1;

        public Course() {}

        public Course(String name, int day, int start, int end, String weekSpec) {
            this.id = UUID.randomUUID().toString().substring(0, 8);
            this.name = name;
            this.day = day;
            this.start = start;
            this.end = end;
            this.weekSpec = weekSpec;
        }

        public JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("name", name);
                o.put("teacher", teacher);
                o.put("room", room);
                o.put("weekSpec", weekSpec);
                o.put("note", note);
                o.put("color", color);
                o.put("day", day);
                o.put("start", start);
                o.put("end", end);
            } catch (Exception ignored) {}
            return o;
        }

        public static Course from(JSONObject o) {
            Course c = new Course();
            c.id = o.optString("id", UUID.randomUUID().toString().substring(0, 8));
            c.name = o.optString("name", "");
            c.teacher = o.optString("teacher", "");
            c.room = o.optString("room", "");
            c.weekSpec = o.optString("weekSpec", "1-16");
            c.note = o.optString("note", "");
            c.color = o.optString("color", PALETTE[0]);
            c.day = Math.max(1, Math.min(7, o.optInt("day", 1)));
            c.start = Math.max(1, o.optInt("start", 1));
            c.end = Math.max(c.start, o.optInt("end", c.start));
            return c;
        }

        public Course copy() {
            Course c = new Course();
            c.id = id; c.name = name; c.teacher = teacher; c.room = room;
            c.weekSpec = weekSpec; c.note = note; c.color = color;
            c.day = day; c.start = start; c.end = end;
            return c;
        }
    }

    /* ---------------- 设置 + 课程表 ---------------- */
    public String term = "";
    public String startDate = "";          // 第 1 周周一 yyyy-MM-dd
    public int totalWeeks = 20;
    public int periodsPerDay = 12;
    public boolean firstWeekOdd = true;
    public boolean showWeekend = true;
    /** 非本周课程是否显示（显示时半透明，透明度可调） */
    public boolean showOtherWeek = false;
    /** 非本周课程的不透明度，10~90 */
    public int otherWeekAlpha = 35;
    /** 自定义课表背景图（应用私有目录里的文件路径），空 = 纯白 */
    /** 上课提醒：开关与提前分钟数 */
    public boolean remindOn = true;
    public int remindLead = 10;
    /** 后台感知：App 不在前台时也盯着课表、到点提醒（关掉后只在打开 App 时提醒） */
    public boolean bgSense = true;
    /** 提醒的呈现方式：响铃 / 震动 / 亮屏弹横幅（横幅默认开，铃声震动默认关） */
    public boolean remindSound = false;
    public boolean remindVibrate = false;
    public boolean remindHeadsUp = true;
    /** 空视图图片：一周/一天没课时显示的图片 */
    public String emptyImg = "";
    public String bgPath = "";
    /** 桌面小组件皮肤：0 白底 / 1 自定义图片 / 2 磨砂半透 */
    public int wStyle = 0;
    public String wBg = "";
    public int wDim = 55;
    /** 组件内容 0=周视图 1=日视图；组件边框样式索引 */
    public int widgetMode = 0;
    public int wBorder = 1;
    /** 背景图的淡化程度 0~90：越大越淡，字越清楚 */
    public int bgDim = 60;

    /** 自动检查更新（启动时一天查一次）；lastUpdCheck 为上次检查时间；skipUpdVer 是点过「稍后」的版本 */
    public boolean autoUpdate = true;
    public long lastUpdCheck = 0;
    public String skipUpdVer = "";
    public String[] timeStart = new String[16];
    public String[] timeEnd = new String[16];

    public final ArrayList<Course> courses = new ArrayList<>();

    private SharedPreferences sp;

    private static final String[][] DEF_TIMES = {
            {"08:00", "08:45"}, {"08:55", "09:40"}, {"10:00", "10:45"}, {"10:55", "11:40"},
            {"14:00", "14:45"}, {"14:55", "15:40"}, {"16:00", "16:45"}, {"16:55", "17:40"},
            {"19:00", "19:45"}, {"19:55", "20:40"}, {"20:50", "21:35"}, {"21:45", "22:30"}};

    /* ---------------- 作息时间：45 分钟一节课 + 10 分钟课间 ---------------- */

    /** 一节课默认多少分钟 */
    public static final int CLASS_MIN = 45;
    /** 课间默认多少分钟 */
    public static final int BREAK_MIN = 10;
    /** 比这个大的间隔当成“午休/大课间”，自动顺延时原样保留 */
    public static final int BIG_GAP_MIN = 15;

    /** "08:00" -> 480；认不出返回 -1 */
    public static int hmToMin(String s) {
        if (s == null) return -1;
        String t = s.trim().replace('：', ':').replace('.', ':');
        int p = t.indexOf(':');
        if (p <= 0) return -1;
        try {
            int h = Integer.parseInt(t.substring(0, p).trim());
            int mi = Integer.parseInt(t.substring(p + 1).trim());
            if (h < 0 || h > 24 || mi < 0 || mi > 59) return -1;
            if (h == 24 && mi != 0) return -1;
            return h * 60 + mi;
        } catch (Exception e) {
            return -1;
        }
    }

    /** 480 -> "08:00" */
    public static String minToHm(int m) {
        if (m < 0) m = 0;
        m = m % (24 * 60);
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60);
    }

    /**
     * 把第 from 节（0 基）之后的时间按「上课 45 分钟 + 课间 10 分钟」顺延。
     * baseStart / baseEnd 是打开对话框时的原始作息，用来判断原本的间隔：
     * 间隔大于 {@link #BIG_GAP_MIN} 分钟（午休、晚饭、大课间）原样保留，其余一律按 10 分钟。
     * ends[from] 必须已经是合法时间，否则什么都不做。
     */
    public static void cascadeAfter(String[] starts, String[] ends, int n, int from,
                                    String[] baseStart, String[] baseEnd) {
        if (starts == null || ends == null) return;
        if (from < 0 || from >= n || from >= ends.length) return;
        int prevEnd = hmToMin(ends[from]);
        if (prevEnd < 0) return;
        for (int k = from + 1; k < n && k < starts.length && k < ends.length; k++) {
            int gap = BREAK_MIN;
            if (baseStart != null && baseEnd != null && k < baseStart.length && k - 1 < baseEnd.length) {
                int bs = hmToMin(baseStart[k]), be = hmToMin(baseEnd[k - 1]);
                if (bs >= 0 && be >= 0 && bs - be > BIG_GAP_MIN) gap = bs - be;
            }
            int s = (prevEnd + gap) % (24 * 60);
            int e = s + CLASS_MIN;
            if (e > 24 * 60 - 1) e = 24 * 60 - 1;
            starts[k] = minToHm(s);
            ends[k] = minToHm(e);
            prevEnd = e;
        }
    }

    private void defaults() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        Calendar monday = (Calendar) cal.clone();
        monday.add(Calendar.DAY_OF_MONTH, -((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7));
        monday.add(Calendar.DAY_OF_MONTH, -7 * 7);   // 默认本周为第 8 周
        term = cal.get(Calendar.YEAR) + " 学年第一学期";
        startDate = fmt(monday);
        for (int i = 0; i < 16; i++) {
            if (i < DEF_TIMES.length) {
                timeStart[i] = DEF_TIMES[i][0];
                timeEnd[i] = DEF_TIMES[i][1];
            } else {
                timeStart[i] = "";
                timeEnd[i] = "";
            }
        }
    }

    public void load(Context c) {
        sp = c.getSharedPreferences("kebiao", Context.MODE_PRIVATE);
        defaults();
        String raw = sp.getString("data", null);
        if (raw == null) {
            loadDemo();
            return;
        }
        try {
            JSONObject o = new JSONObject(raw);
            term = o.optString("term", term);
            startDate = o.optString("startDate", startDate);
            totalWeeks = Math.max(1, Math.min(30, o.optInt("totalWeeks", 20)));
            periodsPerDay = Math.max(4, Math.min(16, o.optInt("periodsPerDay", 12)));
            firstWeekOdd = o.optBoolean("firstWeekOdd", true);
            showWeekend = o.optBoolean("showWeekend", true);
            showOtherWeek = o.optBoolean("showOtherWeek", false);
            // 1.2：不少同学把“非本周半透明占位”当成真课（尤其单周课过了最后一周还在显示），
            // 升级时统一关一次；之后仍可在「显示与外观」里自己打开。
            if (!sp.getBoolean("ghostOff12", false)) {
                showOtherWeek = false;
                sp.edit().putBoolean("ghostOff12", true).apply();
            }
            otherWeekAlpha = Math.max(5, Math.min(95, o.optInt("otherWeekAlpha", 35)));
            remindOn = o.optBoolean("remindOn", true);
            remindLead = Math.max(1, Math.min(60, o.optInt("remindLead", 10)));
            bgSense = o.optBoolean("bgSense", true);
            remindSound = o.optBoolean("remindSound", false);
            remindVibrate = o.optBoolean("remindVibrate", false);
            remindHeadsUp = o.optBoolean("remindHeadsUp", true);
            emptyImg = o.optString("emptyImg", "");
            bgPath = o.optString("bgPath", "");
            wStyle = o.optInt("wStyle", 0);
            wBg = o.optString("wBg", "");
            wDim = o.optInt("wDim", 55);
            widgetMode = o.optInt("widgetMode", 0);
            wBorder = o.optInt("wBorder", 1);
            bgDim = Math.max(0, Math.min(90, o.optInt("bgDim", 60)));
            autoUpdate = o.optBoolean("autoUpdate", true);
            lastUpdCheck = o.optLong("lastUpdCheck", 0);
            skipUpdVer = o.optString("skipUpdVer", "");
            JSONArray ts = o.optJSONArray("timeStart");
            JSONArray te = o.optJSONArray("timeEnd");
            if (ts != null) for (int i = 0; i < 16 && i < ts.length(); i++) timeStart[i] = ts.optString(i, "");
            if (te != null) for (int i = 0; i < 16 && i < te.length(); i++) timeEnd[i] = te.optString(i, "");
            JSONArray cs = o.optJSONArray("courses");
            courses.clear();
            if (cs != null) for (int i = 0; i < cs.length(); i++) courses.add(Course.from(cs.getJSONObject(i)));
        } catch (Exception ignored) {}
    }

    public void save() {
        if (sp == null) return;
        try {
            JSONObject o = new JSONObject();
            o.put("term", term);
            o.put("startDate", startDate);
            o.put("totalWeeks", totalWeeks);
            o.put("periodsPerDay", periodsPerDay);
            o.put("firstWeekOdd", firstWeekOdd);
            o.put("showWeekend", showWeekend);
            o.put("showOtherWeek", showOtherWeek);
            o.put("otherWeekAlpha", otherWeekAlpha);
            o.put("remindOn", remindOn);
            o.put("remindLead", remindLead);
            o.put("bgSense", bgSense);
            o.put("remindSound", remindSound);
            o.put("remindVibrate", remindVibrate);
            o.put("remindHeadsUp", remindHeadsUp);
            o.put("emptyImg", emptyImg);
            o.put("bgPath", bgPath);
            o.put("wStyle", wStyle);
            o.put("wBg", wBg);
            o.put("wDim", wDim);
            o.put("widgetMode", widgetMode);
            o.put("wBorder", wBorder);
            o.put("bgDim", bgDim);
            o.put("autoUpdate", autoUpdate);
            o.put("lastUpdCheck", lastUpdCheck);
            o.put("skipUpdVer", skipUpdVer);
            o.put("timeStart", new JSONArray(java.util.Arrays.asList(timeStart)));
            o.put("timeEnd", new JSONArray(java.util.Arrays.asList(timeEnd)));
            JSONArray cs = new JSONArray();
            for (Course c : courses) cs.put(c.toJson());
            o.put("courses", cs);
            sp.edit().putString("data", o.toString()).apply();
        } catch (Exception ignored) {}
    }

    public String exportJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("term", term);
            o.put("startDate", startDate);
            o.put("totalWeeks", totalWeeks);
            o.put("periodsPerDay", periodsPerDay);
            o.put("firstWeekOdd", firstWeekOdd);
            o.put("showWeekend", showWeekend);
            o.put("showOtherWeek", showOtherWeek);
            o.put("otherWeekAlpha", otherWeekAlpha);
            o.put("remindOn", remindOn);
            o.put("remindLead", remindLead);
            o.put("bgSense", bgSense);
            o.put("remindSound", remindSound);
            o.put("remindVibrate", remindVibrate);
            o.put("remindHeadsUp", remindHeadsUp);
            o.put("emptyImg", emptyImg);
            o.put("bgPath", bgPath);
            o.put("wStyle", wStyle);
            o.put("wBg", wBg);
            o.put("wDim", wDim);
            o.put("widgetMode", widgetMode);
            o.put("wBorder", wBorder);
            o.put("bgDim", bgDim);
            JSONArray cs = new JSONArray();
            for (Course c : courses) cs.put(c.toJson());
            o.put("courses", cs);
            return o.toString(2);
        } catch (Exception e) {
            return "{}";
        }
    }

    public boolean importJson(String raw) {
        try {
            JSONObject o = new JSONObject(raw);
            if (o.has("term")) term = o.optString("term", term);
            if (o.has("startDate")) startDate = o.optString("startDate", startDate);
            totalWeeks = Math.max(1, Math.min(30, o.optInt("totalWeeks", totalWeeks)));
            periodsPerDay = Math.max(4, Math.min(16, o.optInt("periodsPerDay", periodsPerDay)));
            firstWeekOdd = o.optBoolean("firstWeekOdd", firstWeekOdd);
            showWeekend = o.optBoolean("showWeekend", showWeekend);
            if (o.has("showOtherWeek")) showOtherWeek = o.optBoolean("showOtherWeek", showOtherWeek);
            if (o.has("remindOn")) remindOn = o.optBoolean("remindOn", remindOn);
            if (o.has("remindLead")) remindLead = Math.max(1, Math.min(60, o.optInt("remindLead", remindLead)));
            if (o.has("bgSense")) bgSense = o.optBoolean("bgSense", bgSense);
            if (o.has("remindSound")) remindSound = o.optBoolean("remindSound", remindSound);
            if (o.has("remindVibrate")) remindVibrate = o.optBoolean("remindVibrate", remindVibrate);
            if (o.has("remindHeadsUp")) remindHeadsUp = o.optBoolean("remindHeadsUp", remindHeadsUp);
            if (o.has("emptyImg")) emptyImg = o.optString("emptyImg", emptyImg);
            if (o.has("bgPath")) bgPath = o.optString("bgPath", bgPath);
            if (o.has("wStyle")) wStyle = o.optInt("wStyle", wStyle);
            if (o.has("wBg")) wBg = o.optString("wBg", wBg);
            if (o.has("wDim")) wDim = o.optInt("wDim", wDim);
            if (o.has("widgetMode")) widgetMode = o.optInt("widgetMode", widgetMode);
            if (o.has("wBorder")) wBorder = o.optInt("wBorder", wBorder);
            if (o.has("bgDim")) bgDim = Math.max(0, Math.min(90, o.optInt("bgDim", bgDim)));
            if (o.has("otherWeekAlpha")) otherWeekAlpha = Math.max(5, Math.min(95, o.optInt("otherWeekAlpha", otherWeekAlpha)));
            JSONArray cs = o.optJSONArray("courses");
            if (cs != null) {
                courses.clear();
                for (int i = 0; i < cs.length(); i++) courses.add(Course.from(cs.getJSONObject(i)));
            }
            save();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public void loadDemo() {
        courses.clear();
        Object[][] d = {
                {"高等数学A", "张伟", "教三301", 1, 1, 2, "1-16", 0},
                {"大学英语", "李梅", "外语楼205", 2, 3, 4, "1-16双", 1},
                {"材料科学基础", "王磊", "材料楼102", 3, 5, 6, "1-12", 2},
                {"物理化学", "刘洋", "化学楼204", 4, 3, 4, "1-15单", 3},
                {"体育（羽毛球）", "陈刚", "体育馆", 2, 7, 8, "1-16", 4},
                {"锂硫电池专题", "赵老师", "新能源楼401", 5, 7, 8, "2-10", 5},
                {"电化学测量实验", "孙彦", "实验中心B204", 6, 1, 4, "3-9,11-15", 6}
        };
        for (Object[] r : d) {
            Course c = new Course((String) r[0], (Integer) r[3], (Integer) r[4], (Integer) r[5], (String) r[6]);
            c.teacher = (String) r[1];
            c.room = (String) r[2];
            c.color = PALETTE[(Integer) r[7] % PALETTE.length];
            courses.add(c);
        }
        save();
    }

    /* ---------------- 周次计算 ---------------- */
    public static String fmt(Calendar c) {
        return String.format(Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    public static Calendar parseDate(String s) {
        Calendar c = Calendar.getInstance();
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(s);
            c.setTime(d);
        } catch (Exception ignored) {}
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    /** 第 1 周周一 */
    public Calendar week1Monday() {
        Calendar c = parseDate(startDate);
        int shift = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;   // 周一 = 0
        c.add(Calendar.DAY_OF_MONTH, -shift);
        return c;
    }

    public int weekOf(Calendar d) {
        Calendar s = week1Monday();
        long days = Math.round((dayStart(d).getTimeInMillis() - s.getTimeInMillis()) / 86400000.0);
        return (int) Math.floor(days / 7.0) + 1;
    }

    public static Calendar dayStart(Calendar c) {
        Calendar x = (Calendar) c.clone();
        x.set(Calendar.HOUR_OF_DAY, 0);
        x.set(Calendar.MINUTE, 0);
        x.set(Calendar.SECOND, 0);
        x.set(Calendar.MILLISECOND, 0);
        return x;
    }

    /** 手动指定“当前是第几周”：反推第 1 周周一，使今天落在第 n 周 */
    public void setCurrentWeek(int n) {
        int w = Math.max(1, Math.min(totalWeeks, n));
        Calendar today = dayStart(Calendar.getInstance());
        int dow = (today.get(Calendar.DAY_OF_WEEK) + 5) % 7;      // 周一=0
        Calendar mon = (Calendar) today.clone();
        mon.add(Calendar.DAY_OF_MONTH, -dow);                     // 本周周一
        mon.add(Calendar.DAY_OF_MONTH, -(w - 1) * 7);             // 第 1 周周一
        startDate = fmt(mon);
        save();
    }

    public int currentWeek() {
        return clampWeek(weekOf(Calendar.getInstance()));
    }

    public int clampWeek(int w) {
        return Math.max(1, Math.min(totalWeeks, w));
    }

    public Calendar dateOf(int week, int day) {
        Calendar c = (Calendar) week1Monday().clone();
        c.add(Calendar.DAY_OF_MONTH, (week - 1) * 7 + (day - 1));
        return c;
    }

    /** 该“绝对周”单双：true=单周（受第 1 周设定影响） */
    /**
     * 单双周只按“第几周”的编号算：1、3、5… 是单周，2、4、6… 是双周。
     * 教务系统的 (单)/(双) 本身就是按周次编号写的，早先那套“第1周是单还是双”的偏移会把它整体错位，
     * 于是出现“第5周显示成双周、单周课被判成本周不上”的问题，这里改成纯按编号。
     */
    public boolean isOddWeek(int w) {
        return w % 2 == 1;
    }

    public String parityCN(int w) {
        return isOddWeek(w) ? "单周" : "双周";
    }

    /* ---------------- 周次字符串 ---------------- */
    public static class WSpec {
        public final TreeSet<Integer> weeks = new TreeSet<>();
        public int parity = 0;   // 0 全部, 1 单, 2 双
    }

    /** 周次解析结果的缓存：课表每次重绘会对每门课反复问“这周上不上”，不缓存会很卡 */
    private static final java.util.HashMap<String, WSpec> WEEK_CACHE =
            new java.util.LinkedHashMap<String, WSpec>(128, 0.75f, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, WSpec> e) {
                    return size() > 400;
                }
            };

    public static WSpec parseWeeks(String raw) {
        String key = raw == null ? "" : raw;
        synchronized (WEEK_CACHE) {
            WSpec hit = WEEK_CACHE.get(key);
            if (hit != null) return hit;
        }
        WSpec out = parseWeeks0(key);
        synchronized (WEEK_CACHE) { WEEK_CACHE.put(key, out); }
        return out;
    }

    private static WSpec parseWeeks0(String raw) {
        WSpec out = new WSpec();
        String s = raw == null ? "" : raw;
        s = s.replace("\u3000", " ").replace("\u00a0", " ");
        s = s.replaceAll("[（）()【】\\[\\]]", "");
        s = s.replace("第", "");
        s = s.replaceAll("周次|星期|周", " ");
        s = s.replaceAll("[—–－~～至到]", "-");
        s = s.replaceAll("[，、;]", ",");
        boolean[] global = new boolean[1];
        out.weeks.addAll(splitWeeks(s, global));
        if (global[0]) {
            if (s.contains("单")) out.parity = 1;
            else if (s.contains("双")) out.parity = 2;
        }
        return out;
    }

    /**
     * 分段解析周次，每段各自带「单/双」：
     * "2-6周(双),10-12周,14-16周(双)" → 2,4,6,10,11,12,14,16
     * 只有全部段都是同一个单双标记时，才把 parity 交给 WSpec 统一处理。
     */
    private static TreeSet<Integer> splitWeeks(String norm, boolean[] holder) {
        TreeSet<Integer> weeks = new TreeSet<>();
        String[] segs = norm.split("[,]+");
        boolean hasPar = false, hasPlain = false, allSame = true;
        int first = 0;
        for (String seg : segs) {
            if (seg.trim().isEmpty()) continue;
            boolean odd = seg.contains("单");
            boolean even = seg.contains("双");
            if (odd || even) {
                hasPar = true;
                int p = odd ? 1 : 2;
                if (first == 0) first = p;
                else if (first != p) allSame = false;
            } else {
                hasPlain = true;
            }
        }
        boolean global = hasPar && !hasPlain && allSame;
        if (holder != null) holder[0] = global;

        for (String seg : segs) {
            if (seg.trim().isEmpty()) continue;
            boolean odd = seg.contains("单");
            boolean even = seg.contains("双");
            String nums = seg.replaceAll("[单双]", " ");
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(\\d+)\\s*-\\s*(\\d+)|(\\d+)").matcher(nums);
            while (m.find()) {
                if (m.group(1) != null) {
                    int a = Integer.parseInt(m.group(1));
                    int b = Integer.parseInt(m.group(2));
                    if (a > b) { int t = a; a = b; b = t; }
                    for (int i = Math.max(1, a); i <= b && i <= 30; i++) {
                        if (!global) {
                            if (odd && i % 2 == 0) continue;
                            if (even && i % 2 != 0) continue;
                        }
                        weeks.add(i);
                    }
                } else {
                    int n = Integer.parseInt(m.group(3));
                    if (n >= 1 && n <= 30) {
                        if (!global) {
                            if (odd && n % 2 == 0) continue;
                            if (even && n % 2 != 0) continue;
                        }
                        weeks.add(n);
                    }
                }
            }
        }
        return weeks;
    }

    public static String weeksLabel(String spec) {
        WSpec p = parseWeeks(spec);
        if (p.weeks.isEmpty()) return "未设置周次";
        StringBuilder sb = new StringBuilder();
        ArrayList<Integer> arr = new ArrayList<>(p.weeks);
        int i = 0;
        while (i < arr.size()) {
            int j = i;
            while (j + 1 < arr.size() && arr.get(j + 1) == arr.get(j) + 1) j++;
            if (sb.length() > 0) sb.append(",");
            sb.append(i == j ? String.valueOf(arr.get(i)) : arr.get(i) + "-" + arr.get(j));
            i = j + 1;
        }
        sb.append(" 周");
        if (p.parity == 1) sb.append("（单）");
        if (p.parity == 2) sb.append("（双）");
        return sb.toString();
    }

    public boolean isActive(Course c, int week) {
        return activeIn(c.weekSpec, week, firstWeekOdd);
    }

    /** 这门课真正要上的第一周（含）；周次认不出返回 -1 */
    public int firstActiveWeek(Course c) {
        int[] sp = spanOf(c.weekSpec, firstWeekOdd);
        return sp == null ? -1 : sp[0];
    }

    /** 这门课真正要上的最后一周（含）；周次认不出返回 -1 */
    public int lastActiveWeek(Course c) {
        int[] sp = spanOf(c.weekSpec, firstWeekOdd);
        return sp == null ? -1 : sp[1];
    }

    /** 只看周次字符串：这一周是否上课（不需要 Context，便于测试） */
    public static boolean activeIn(String spec, int week, boolean firstOdd) {
        WSpec p = parseWeeks(spec);
        if (!p.weeks.contains(week)) return false;
        if (p.parity == 0) return true;
        boolean odd = firstOdd ? (week % 2 == 1) : (week % 2 == 0);
        return p.parity == 1 ? odd : !odd;
    }

    /** 只看周次字符串：这门课的第一周与最后一周，返回 {first,last}；认不出返回 null */
    public static int[] spanOf(String spec, boolean firstOdd) {
        int first = -1, last = -1;
        for (int w = 1; w <= 30; w++) {
            if (activeIn(spec, w, firstOdd)) { if (first < 0) first = w; last = w; }
        }
        return first > 0 ? new int[]{first, last} : null;
    }

    /** 某一周是否还该出现这门课（含“还没开始 / 已经上完”的排除） */
    public boolean spansWeek(Course c, int week) {
        int a = firstActiveWeek(c), b = lastActiveWeek(c);
        return a > 0 && week >= a && week <= b;
    }

    public ArrayList<Course> activeOn(int week, int day) {
        ArrayList<Course> out = new ArrayList<>();
        for (Course c : courses) if (c.day == day && isActive(c, week)) out.add(c);
        java.util.Collections.sort(out, new java.util.Comparator<Course>() {
            @Override public int compare(Course a, Course b) { return a.start - b.start; }
        });
        return out;
    }

    public ArrayList<Course> activeThisWeek(int week) {
        ArrayList<Course> out = new ArrayList<>();
        for (Course c : courses) if (isActive(c, week)) out.add(c);
        return out;
    }

    /** 某天的全部课程（含本周不上、用来淡显的） */
    public ArrayList<Course> allOn(int day) {
        ArrayList<Course> out = new ArrayList<>();
        for (Course c : courses) if (c.day == day) out.add(c);
        java.util.Collections.sort(out, new java.util.Comparator<Course>() {
            @Override public int compare(Course a, Course b) {
                if (a.start != b.start) return a.start - b.start;
                return (b.end - b.start) - (a.end - a.start);
            }
        });
        return out;
    }

    /** 是否只在单周或只在双周上 */
    public static int parityOf(String spec) {
        return parseWeeks(spec).parity;
    }
}
