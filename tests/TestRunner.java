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

    private static String read(File f) throws Exception {
        byte[] b = Files.readAllBytes(f.toPath());
        String s = new String(b, Charset.forName("UTF-8"));
        return s.replace("\uFEFF", "");
    }
}
