/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 */
package com.kebiao.app;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 解析器回归测试（在电脑上直接跑，不需要手机）。
 *
 * 覆盖：正方 / 强智 / 金智URP / 青果 / 汇文 / 列表视图 / JSON 课表，
 * 以及“选学校 + 猜入口”的逻辑。
 *
 * 注意：fixtures 是按各家教务页面结构写的合成样本，用来验证解析规则是否稳；
 * 真实学校的登录 + 抓取必须用本校账号，自动化测试替代不了。
 */
public class TestRunner {

    private static int pass = 0, fail = 0;
    private static final ArrayList<String> log = new ArrayList<String>();

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "fixtures";

        // ① 表格型：正方 / 强智 / URP / 青果 / 汇文
        checkGrid(dir, "fangzheng.html", new String[]{
                "高等数学A@1@1-2", "大学英语(二)@3@1-2", "物理化学@2@3-4",
                "线性代数@4@3-4", "材料科学基础@1@5-6", "体育(三)@4@5-6"});
        checkGrid(dir, "qiangzhi.html", new String[]{
                "无机化学@1@1-2", "工程制图@3@1-2", "大学物理@2@3-4", "思想道德与法治@4@3-4"});
        checkGrid(dir, "urp.html", new String[]{
                "数据结构@1@1-2", "概率论与数理统计@3@1-2", "大学化学实验@2@3-4",
                "体育(一)@4@3-4", "形势与政策@5@5-6"});
        checkGrid(dir, "qingguo.html", new String[]{
                "有机化学@1@1-2", "大学英语@4@1-2", "材料力学@2@3-4"});
        checkGrid(dir, "huiwen.html", new String[]{
                "马克思主义基本原理@1@1-2", "分析化学@4@1-2", "专业英语@2@3-4"});

        // ② 同一格里两门课（青果/汇文常见）
        checkGrid(dir, "dual_cell.html", new String[]{
                "文献检索与论文写作@1@1-2@赵倩@图书馆报告厅", "形势与政策@1@1-2@宋倩@文科楼305"});

        // ② 只剩纯文字（iframe / 复制粘贴）时的 tab 分列还原
        checkTextGrid(dir, "grid.txt", new String[]{
                "高等数学A@1@1-2@张建国@教三楼201", "大学英语(二)@3@1-2@李梅@文科楼B305",
                "物理化学@2@3-4@王海涛@化工楼C110", "线性代数@4@3-4@赵敏@教二楼105"});

        // ② 正方“列表”视图（ListImporter 专用路径）
        checkZfList(dir, "zhengfang_list.html", new String[]{
                "高等数学A@1@1-2@张建国@国101", "材料科学基础@1@3-4@陈立新@材料楼402",
                "大学英语(二)@3@5-6@李梅@文305"});

        // ② 竖表（一行一门课）
        checkList(dir, "list.html", new String[]{
                "高等数学A@1@1-2@张建国@教三楼201", "大学英语(二)@3@1-2@李梅@文科楼B305",
                "物理化学@2@3-4@王海涛@化工楼C110", "材料科学基础@4@5-6@陈立新@材料楼A402"});

        // ③ JSON 课表
        checkJson(dir, "json_fangzheng.json", new String[]{
                "高等数学A@1@1-2@张建国@教三楼201", "大学英语(二)@3@1-2@李梅@文科楼B305",
                "物理化学@2@3-4@王海涛@化工楼C110", "材料科学基础@4@5-6@陈立新@材料楼A402",
                "体育(三)@5@5-6@刘强@体育馆"});
        checkJson(dir, "json_qz.json", new String[]{
                "无机化学@1@1-2@孙丽@主楼A101", "大学物理@2@3-4@郑昊@理科楼B205",
                "工程制图@3@1-2@周文@工程楼302"});

        // ④ 选学校 / 入口猜测
        checkSchool();

        // ⑤ 全国院校名单数据完整性
        checkData();

        System.out.println();
        // ⑩ 版本号比较（自动检查更新的判断依据）
        checkVersion();

        // ⑪ 适配增强：时间推节次 / 字段别名 / 英文表头 / 单双周
        checkTimeRows(dir);
        checkListAlias(dir);
        checkEnglishHeader(dir);
        checkParity(dir);
        checkTimeMap();
        checkWeekSpan();
        checkTransposed(dir);

        // ⑨ 作息时间自动顺延（45 分钟一节课 + 10 分钟课间）
        checkCascade();

        System.out.println("== 结果：通过 " + pass + " 项，失败 " + fail + " 项");
        for (String s : log) System.out.println(s);
        if (fail > 0) System.exit(1);
    }

    /* ---------------- 单个用例 ---------------- */

    private static void checkGrid(String dir, String file, String[] expect) throws Exception {
        String html = read(new File(dir, file));
        String text = HtmlImporter.toText(html);
        ArrayList<HtmlImporter.Item> items = HtmlImporter.parseAll(html, text);
        verify(file, items, expect);
    }

    private static void checkList(String dir, String file, String[] expect) throws Exception {
        String html = read(new File(dir, file));
        String text = HtmlImporter.toText(html);
        ArrayList<HtmlImporter.Item> items = HtmlImporter.parseAll(html, text);
        verify(file, items, expect);
    }

    private static void checkTextGrid(String dir, String file, String[] expect) throws Exception {
        String txt = read(new File(dir, file));
        ArrayList<HtmlImporter.Item> items = HtmlImporter.parseGridText(txt);
        verify(file, items, expect);
    }

    private static void checkZfList(String dir, String file, String[] expect) throws Exception {
        String html = read(new File(dir, file));
        String text = HtmlImporter.toText(html);
        ArrayList<HtmlImporter.Item> items = ListImporter.parse(html, text, 12);
        verify(file, items, expect);
    }

    private static void checkJson(String dir, String file, String[] expect) throws Exception {
        String raw = read(new File(dir, file));
        ArrayList<HtmlImporter.Item> items = JsonImporter.parseAny(raw, 12);
        verify(file, items, expect);
    }

    /** expect 每项格式：课名@星期@起止节[-教师@教室] */
    private static void verify(String name, ArrayList<HtmlImporter.Item> items, String[] expect) {
        Map<String, HtmlImporter.Item> got = new LinkedHashMap<String, HtmlImporter.Item>();
        for (HtmlImporter.Item it : items) got.put(it.name, it);

        int ok = 0, bad = 0;
        StringBuilder detail = new StringBuilder();
        for (String e : expect) {
            String[] f = e.split("@");
            String nm = f[0];
            int day = Integer.parseInt(f[1]);
            String per = f[2];
            HtmlImporter.Item it = got.get(nm);
            if (it == null) {
                bad++;
                detail.append("缺「").append(nm).append("」; ");
                continue;
            }
            boolean dayOk = it.day == day;
            boolean perOk = (it.start + "-" + it.end).equals(per);
            boolean extraOk = true;
            if (f.length > 3 && f[3].length() > 0) extraOk &= f[3].equals(it.teacher);
            if (f.length > 4 && f[4].length() > 0) extraOk &= f[4].equals(it.room);
            if (dayOk && perOk && extraOk) ok++;
            else {
                bad++;
                detail.append("「").append(nm).append("」期望 周").append(day).append(" 第").append(per)
                        .append("节，实际 周").append(it.day).append(" 第").append(it.start)
                        .append("-").append(it.end).append("节 师=").append(it.teacher)
                        .append(" 地=").append(it.room).append("; ");
            }
        }
        // 多读出来的（把表头/时间当课程）也算问题
        int extra = 0;
        for (String k : got.keySet()) {
            boolean want = false;
            for (String e : expect) if (e.split("@")[0].equals(k)) want = true;
            if (!want) { extra++; detail.append("多读「").append(k).append("」; "); }
        }

        if (bad == 0 && extra == 0) {
            pass++;
            log.add("PASS  " + name + "：识别 " + ok + "/" + expect.length + " 门");
        } else {
            fail++;
            log.add("FAIL  " + name + "：对 " + ok + "，错/缺 " + bad + "，多读 " + extra + " —— " + detail);
        }
    }

    private static void checkData() {
        boolean ok = true;
        StringBuilder d = new StringBuilder();
        int n = SchoolData.count();
        int real = SchoolData.all().size();
        if (n < 2500 || n > 3000) { ok = false; d.append("院校总数异常(").append(n).append("); "); }
        if (real != n) { ok = false; d.append("去重后与计数不一致: ").append(real).append("); "); }
        java.util.HashSet<String> set = new java.util.HashSet<String>(SchoolData.all());
        if (set.size() != real) { ok = false; d.append("存在重名; "); }
        String[] must = {"河北北方学院", "河北工业大学", "清华大学", "拉萨师范高等专科学校"};
        for (String m : must) {
            if (!SchoolData.all().contains(m)) { ok = false; d.append("缺「").append(m).append("」; "); }
        }
        if (SchoolData.search("河北北方", 5).indexOf("河北北方学院") != 0) {
            ok = false; d.append("搜索「河北北方」没把本校排第一; ");
        }
        if (SchoolData.hebeiBenke().size() < 55) { ok = false; d.append("河北本科院校数量偏少; "); }
        // 已核实入口的 9 所必须在名单内，否则「直达」点不到
        for (SchoolPresets.S s2 : SchoolPresets.all()) {
            if (!SchoolData.all().contains(s2.name)) { ok = false; d.append("内置校名不在名单：").append(s2.name).append("; "); }
        }
        if (ok) { pass++; log.add("PASS  全国院校名单：" + n + " 所，搜索与河北分组正常"); }
        else { fail++; log.add("FAIL  全国院校名单：" + d); }
    }

    private static void checkSchool() {
        // 清单里的学校必须有名字和网址
        boolean ok = true;
        StringBuilder d = new StringBuilder();
        for (SchoolPresets.S s : SchoolPresets.all()) {
            if (s.name == null || s.name.length() == 0 || s.url == null || !s.url.startsWith("http")) {
                ok = false;
                d.append("异常条目：").append(s.name).append("; ");
            }
        }
        // 只给域名时，应该生成多个候选入口
        ArrayList<String> cs = SchoolPresets.entryCandidates("hebeinu.edu.cn");
        if (cs.size() < 2) { ok = false; d.append("候选入口太少; "); }
        if (!cs.get(0).equals("https://hebeinu.edu.cn")) { ok = false; d.append("首个候选不是原地址; "); }
        // 已经给了具体页面，就不该再乱猜
        ArrayList<String> cs2 = SchoolPresets.entryCandidates("https://jw.hebeinu.edu.cn/jwglxt/xskbcx/xskbcx_cxXsKb.html");
        if (cs2.size() != 1) { ok = false; d.append("给了具体页面还在猜; "); }
        // 厂商识别
        if (!SchoolPresets.guessVendor("https://x/jwglxt/x", "").contains("正方")) {
            ok = false; d.append("正方识别失败; ");
        }
        if (!SchoolPresets.guessVendor("https://x/qzdataservice/x", "").contains("强智")) {
            ok = false; d.append("强智识别失败; ");
        }
        if (ok) { pass++; log.add("PASS  选学校/入口猜测：清单 " + SchoolPresets.all().size() + " 所，候选入口 "
                + cs.size() + " 个"); }
        else { fail++; log.add("FAIL  选学校/入口猜测：" + d); }
    }


    /** 作息时间：改一节，后面各节按 45+10 顺延；午休这类大间隔保持原样 */
    private static void checkCascade() {
        String[] def = {"08:00", "08:55", "10:00", "10:55", "14:00", "14:55"};
        String[] defE = {"08:45", "09:40", "10:45", "11:40", "14:45", "15:40"};
        StringBuilder d = new StringBuilder();
        boolean ok = true;

        // 默认作息本身就该是 45 分钟一节
        for (int i = 0; i < def.length; i++) {
            if (Store.hmToMin(defE[i]) - Store.hmToMin(def[i]) != Store.CLASS_MIN) {
                ok = false; d.append("默认第 ").append(i + 1).append(" 节不是 45 分钟; ");
            }
        }
        // 时间解析容错
        if (Store.hmToMin("8:05") != 485 || Store.hmToMin("08：05") != 485
                || Store.hmToMin("08:05 ") != 485 || Store.hmToMin("abc") != -1
                || Store.hmToMin("") != -1 || Store.hmToMin(null) != -1) {
            ok = false; d.append("时间解析容错不对; ");
        }
        if (!"08:05".equals(Store.minToHm(485)) || !"00:00".equals(Store.minToHm(0))) {
            ok = false; d.append("时间格式化不对; ");
        }

        // 改第 1 节开始时间 → 后面全部顺延：08:10 / 08:55 之后 10 分钟开始，20 分钟大课间保留
        String[] cs = def.clone();
        String[] ce = defE.clone();
        cs[0] = "08:10";
        ce[0] = Store.minToHm(Store.hmToMin(cs[0]) + Store.CLASS_MIN);
        Store.cascadeAfter(cs, ce, cs.length, 0, def, defE);
        String[][] want = {{"08:10", "08:55"}, {"09:05", "09:50"}, {"10:10", "10:55"},
                {"11:05", "11:50"}, {"14:10", "14:55"}, {"15:05", "15:50"}};
        for (int i = 0; i < want.length; i++) {
            if (!want[i][0].equals(cs[i]) || !want[i][1].equals(ce[i])) {
                ok = false; d.append("顺延第 ").append(i + 1).append(" 节得到 ")
                        .append(cs[i]).append("-").append(ce[i])
                        .append("，应为 ").append(want[i][0]).append("-").append(want[i][1]).append("; ");
            }
        }
        for (int i = 1; i < cs.length; i++) {
            if (Store.hmToMin(ce[i]) - Store.hmToMin(cs[i]) != Store.CLASS_MIN) {
                ok = false; d.append("第 ").append(i + 1).append(" 节时长不是 45 分钟; ");
            }
            if (Store.hmToMin(cs[i]) < Store.hmToMin(ce[i - 1])) {
                ok = false; d.append("第 ").append(i + 1).append(" 节早于上一节下课; ");
            }
        }

        // 只改中间一节：前面的不动，后面的跟着走
        String[] cs2 = def.clone();
        String[] ce2 = defE.clone();
        cs2[2] = "10:20";
        ce2[2] = Store.minToHm(Store.hmToMin(cs2[2]) + Store.CLASS_MIN);
        Store.cascadeAfter(cs2, ce2, cs2.length, 2, def, defE);
        if (!"08:00".equals(cs2[0]) || !"08:45".equals(ce2[0]) || !"08:55".equals(cs2[1])) {
            ok = false; d.append("改中间一节时前面被误改; ");
        }
        if (!"11:15".equals(cs2[3]) || !"12:00".equals(ce2[3])) {
            ok = false; d.append("改中间一节后第 4 节没跟上：" + cs2[3] + "-" + ce2[3] + "; ");
        }

        // 输入没填完 / 乱填时不能崩，也不改后面的
        String[] cs3 = def.clone();
        String[] ce3 = defE.clone();
        Store.cascadeAfter(cs3, ce3, cs3.length, 0, def, defE);
        String[] cs4 = def.clone();
        String[] ce4 = defE.clone();
        ce4[1] = "乱写";
        Store.cascadeAfter(cs4, ce4, cs4.length, 1, def, defE);
        if (!cs4[2].equals(def[2])) { ok = false; d.append("脏数据时仍然动了后面的时间; "); }
        Store.cascadeAfter(null, null, 8, 0, null, null);
        Store.cascadeAfter(cs4, ce4, 200, 99, def, defE);

        if (ok) { pass++; log.add("PASS  作息时间顺延：45 分钟一节、课间 10 分钟、午休保留，脏输入不炸"); }
        else { fail++; log.add("FAIL  作息时间顺延：" + d); }
    }


    /** 版本号比较：只认数字，宁可少提示也不要误报 */
    private static void checkVersion() {
        StringBuilder d = new StringBuilder();
        boolean ok = true;
        Object[][] cases = {
                {"v1.1", "1.0", true}, {"v1.0", "1.0", false}, {"1.0", "v1.0", false},
                {"v1.0.1", "1.0", true}, {"v1.0", "1.0.1", false}, {"v2.0", "1.9.9", true},
                {"v1.10", "1.9", true}, {"v1.1.0", "1.1", false}, {"v0.9", "1.0", false},
                {"1.1", "1.1.0", false}, {"", "1.0", false}, {"中文", "1.0", false}};
        for (Object[] c : cases) {
            boolean got = Version.isNewer((String) c[0], (String) c[1]);
            if (got != ((Boolean) c[2]).booleanValue()) {
                ok = false;
                d.append(c[0]).append(" vs ").append(c[1]).append(" 判成了 ").append(got).append("; ");
            }
        }
        if (!"1.1".equals(Version.plain("v1.1")) || !"2".equals(Version.plain("release-2"))
                || !"".equals(Version.plain(null))) {
            ok = false; d.append("版本号去前缀不对; ");
        }
        if (Version.nums("1.2.3").length != 3 || Version.nums("abc").length != 0
                || Version.nums("999999999999999999999").length != 1) {
            ok = false; d.append("版本号拆数字异常; ");
        }
        if (ok) { pass++; log.add("PASS  版本号比较：12 组新旧判断 + 去前缀 + 异常输入"); }
        else { fail++; log.add("FAIL  版本号比较：" + d); }
    }


    /** 与 App 默认作息一致：12 节，上午 4 节、下午 4 节、晚上 4 节 */
    private static String[][] defTimes() {
        String[] st = {"08:00", "08:55", "10:00", "10:55", "14:00", "14:55",
                "16:00", "16:55", "19:00", "19:55", "20:50", "21:45"};
        String[] en = {"08:45", "09:40", "10:45", "11:40", "14:45", "15:40",
                "16:45", "17:40", "19:45", "20:40", "21:35", "22:30"};
        return new String[][]{st, en};
    }

    /** 行首只写时间（08:00-09:40）的课表：要按作息表换算成节次 */
    private static void checkTimeRows(String dir) throws Exception {
        String html = read(new File(dir, "time_rows.html"));
        String text = HtmlImporter.toText(html);
        String[][] t = defTimes();
        ArrayList<HtmlImporter.Item> items = HtmlImporter.parseAll(html, text, t[0], t[1]);
        verify("time_rows.html（时间行→节次）", items, new String[]{
                "高等数学A@1@1-2@张建国@教三楼201",
                "物理化学@2@3-4@王海涛@化工楼C110",
                "材料科学基础@3@5-6@陈立新@材料楼A402",
                "线性代数@5@9-10@赵敏@教二楼105"});
    }

    /** 列表视图用别名（周次/任课教师/教学地点）且只写上课时间 */
    private static void checkListAlias(String dir) throws Exception {
        String html = read(new File(dir, "list_alias.html"));
        String text = HtmlImporter.toText(html);
        String[][] t = defTimes();
        ArrayList<HtmlImporter.Item> items = ListImporter.parse(html, text, 12, t[0], t[1]);
        verify("list_alias.html（字段别名+时间）", items, new String[]{
                "高等数学A@1@1-2@张建国@教三楼201",
                "物理化学@2@3-4@王海涛@化工楼C110",
                "线性代数@5@9-10@赵敏@教二楼105"});
    }

    /** 表头是英文星期 */
    private static void checkEnglishHeader(String dir) throws Exception {
        String html = read(new File(dir, "en_header.html"));
        String text = HtmlImporter.toText(html);
        ArrayList<HtmlImporter.Item> items = HtmlImporter.parseAll(html, text);
        verify("en_header.html（英文表头）", items, new String[]{
                "大学物理@1@1-2@孙磊@理科楼301",
                "程序设计基础@2@3-4@周颖@信息楼B202"});
    }

    /** “1-16周 单双周”=每周都上，不能变成“双周” */
    private static void checkParity(String dir) throws Exception {
        String html = read(new File(dir, "parity.html"));
        StringBuilder d = new StringBuilder();
        boolean ok = true;
        String html2 = html;
        ArrayList<HtmlImporter.Item> items = HtmlImporter.parseAll(html2, HtmlImporter.toText(html2));
        String a = null, b = null;
        for (HtmlImporter.Item it : items) {
            if (it.name.equals("大学英语(二)")) a = it.weekSpec;
            if (it.name.equals("体育(三)")) b = it.weekSpec;
        }
        if (a == null || a.indexOf("单") >= 0 || a.indexOf("双") >= 0
                || !a.replace("周", "").equals("1-16")) {
            ok = false; d.append("单双周被判成 ").append(a).append("; ");
        }
        if (b == null || !b.endsWith("(单)")) { ok = false; d.append("单周被判成 ").append(b).append("; "); }
        if (ok) pass++;
        else fail++;
        log.add((ok ? "PASS" : "FAIL") + "  parity.html（单双周不误判）" + (ok ? "" : "：" + d));
    }

    /**
     * 转置表：星期在行首、节次在表头（URP 常见）
     */
    private static void checkTransposed(String dir) throws Exception {
        String html = read(new File(dir, "transposed.html"));
        ArrayList<HtmlImporter.Item> items = HtmlImporter.parseAll(html, HtmlImporter.toText(html));
        verify("transposed.html（转置表）", items, new String[]{
                "高等数学@1@1-2@李明@教三201",
                "大学英语@1@5-6@王芳@外语楼305",
                "大学物理@2@3-4@赵强@理科楼401",
                "体育@2@7-8@刘伟@田径场"});
    }

    /**
     * 开课区间：单周的课过了最后一周就不能再出现（第17周以后不许有这门课的任何信息）；
     * 周跨度只算真正要上的第一周到最后一节，不把偶数周算进去。
     */
    private static void checkWeekSpan() {
        boolean ok = true;
        StringBuilder d = new StringBuilder();

        // 单周 1-16：真正上 1,3,…,15，第16、17周都不上
        String odd = "1-16周(单)";
        int[] sp = Store.spanOf(odd, true);
        if (sp == null || sp[0] != 1 || sp[1] != 15) {
            ok = false; d.append("单周1-16 区间=").append(sp == null ? "null" : sp[0] + "-" + sp[1]).append("; ");
        }
        if (!Store.activeIn(odd, 15, true) || Store.activeIn(odd, 16, true)
                || Store.activeIn(odd, 17, true) || Store.activeIn(odd, 2, true)) {
            ok = false; d.append("单周1-16 周次判定错; ");
        }

        // 双周 1-16：真正上 2,4,…,16，第17周不上
        String ev = "1-16周(双)";
        sp = Store.spanOf(ev, true);
        if (sp == null || sp[0] != 2 || sp[1] != 16) { ok = false; d.append("双周区间错; "); }
        if (!Store.activeIn(ev, 16, true) || Store.activeIn(ev, 15, true) || Store.activeIn(ev, 18, true)) {
            ok = false; d.append("双周判定错; ");
        }

        // 全周 1-16：16 上，17 不上
        sp = Store.spanOf("1-16周", true);
        if (sp == null || sp[0] != 1 || sp[1] != 16) { ok = false; d.append("全周区间错; "); }
        if (!Store.activeIn("1-16周", 16, true) || Store.activeIn("1-16周", 17, true)) {
            ok = false; d.append("全周越界仍显示; ");
        }

        // 分段带单双：2-6(双) + 10-12 → 2,4,6,10,11,12
        String mix = "2-6周(双),10-12周";
        sp = Store.spanOf(mix, true);
        if (sp == null || sp[0] != 2 || sp[1] != 12) { ok = false; d.append("分段区间错; "); }
        if (!Store.activeIn(mix, 4, true) || Store.activeIn(mix, 5, true)
                || !Store.activeIn(mix, 11, true) || Store.activeIn(mix, 13, true)) {
            ok = false; d.append("分段判定错; ");
        }

        // 第一周是双周时，单双换算要跟着变
        if (!Store.activeIn("1-16周(单)", 2, false) || Store.activeIn("1-16周(单)", 1, false)) {
            ok = false; d.append("首周为双时单双算错; ");
        }

        // 认不出周次：不能当成“一直上”
        if (Store.spanOf("", true) != null || Store.spanOf(null, true) != null) {
            ok = false; d.append("空周次被当成有效区间; ");
        }

        if (ok) pass++; else fail++;
        log.add((ok ? "PASS" : "FAIL") + " 开课区间（单周过16周不再出现）" + (ok ? "" : "：" + d));
    }

    /** 时间→节次的换算本身：容差、单点时间、空作息、越界都不炸 */
    private static void checkTimeMap() {
        String[][] t = defTimes();
        StringBuilder d = new StringBuilder();
        boolean ok = true;
        int[][] cases = {{1, 2, 0}, {3, 4, 1}, {5, 6, 2}, {9, 10, 3}};
        String[] txt = {"08:00-09:40", "10:00-11:40", "14:00-15:40", "19:00-20:40"};
        for (int i = 0; i < txt.length; i++) {
            int[] r = TimeMap.periods(txt[i], t[0], t[1], 12);
            if (r == null || r[0] != cases[i][0] || r[1] != cases[i][1]) {
                ok = false;
                d.append(txt[i]).append(" 换成 ").append(r == null ? "null" : (r[0] + "-" + r[1]))
                        .append("，应为 ").append(cases[i][0]).append("-").append(cases[i][1]).append("; ");
            }
        }
        // 系统写 7:55 也应对上第 1 节
        int[] near = TimeMap.periods("07:55-08:40", t[0], t[1], 12);
        if (near == null || near[0] != 1) { ok = false; d.append("7:55 未对上第 1 节; "); }
        // 只有一个时刻：按 45 分钟一节算
        int[] one = TimeMap.periods("08:00", t[0], t[1], 12);
        if (one == null || one[0] != 1 || one[1] != 1) { ok = false; d.append("单点时间换错; "); }
        // 认不出的、空作息、越界时间都不许抛异常
        if (TimeMap.periods("很久以前", t[0], t[1], 12) != null) { ok = false; d.append("乱文字也换出了节次; "); }
        if (TimeMap.periods("08:00-09:40", null, null, 12) != null) { ok = false; d.append("空作息也换出了节次; "); }
        int[] late = TimeMap.periods("23:30-23:59", t[0], t[1], 12);
        if (late != null && late[0] > 12) { ok = false; d.append("越界时间超出 12 节; "); }
        if (ok) pass++;
        else fail++;
        log.add((ok ? "PASS" : "FAIL") + "  TimeMap（时间→节次）" + (ok ? "" : "：" + d));
    }

    private static String read(File f) throws Exception {
        byte[] b = Files.readAllBytes(f.toPath());
        String s = new String(b, Charset.forName("UTF-8"));
        return s.replace("\uFEFF", "");
    }
}
