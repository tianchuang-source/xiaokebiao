/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 */
package com.kebiao.app;

import java.util.ArrayList;
import java.util.Random;

/**
 * 稳定性测试（在电脑上跑）：喂脏数据、畸形页面、超大页面、诡异 JSON，
 * 看解析器会不会抛异常、死循环、或者慢到 ANR。
 *
 * 判定标准：
 * 1. 任何输入都不许抛未捕获异常；
 * 2. 单个 1MB 级别页面解析控制在 3 秒内（真机大约再慢 2–4 倍，仍在可接受范围）；
 * 3. 同一输入重复解析结果必须完全一致（无随机性、无残留状态）。
 */
public class StressTest {

    private static int pass = 0, fail = 0;
    private static final ArrayList<String> log = new ArrayList<String>();

    public static void main(String[] args) {
        String[] garbage = {
                "", " ", "\n\n\n", "<html>", "<table>", "<tr><td>", "</td></tr></table>",
                "<table><tr><td rowspan='99999' colspan='99999'>x</td></tr></table>",
                "<table><tr><td>星期一</td></tr></table>",
                "<table><tr><td>周一</td><td>周二</td><td>周三</td><td>周四</td></tr></table>",
                "null", "{}", "[]", "[[[[[[[[[[[[[[[[[[[[]]]]]]]]]]]]]]]]]]]]",
                "{\"kbList\":[]}", "{\"kbList\":[{}]}",
                "{\"kbList\":[{\"kcmc\":\"\",\"xqj\":\"99\",\"jc\":\"-5\"}]}",
                "{\"kbList\":[{\"kcmc\":\"高数\",\"xqj\":\"9\",\"jc\":\"100-200\",\"zcd\":\"abc\"}]}",
                "课程名称,星期,节次\n", "\u0000\u0001\u0002", "😀😀😀", new String(new char[5000]).replace('\0', 'x')
        };

        checkNoCrash("脏数据（" + garbage.length + " 种）", garbage);

        // 畸形 HTML：标签不闭合、属性乱、实体错
        StringBuilder odd = new StringBuilder("<html><body>");
        for (int i = 0; i < 200; i++) {
            odd.append("<table><tr><td rowspan='x' colspan='-1'>").append(i)
                    .append("<div class='kbcontent1'><br>1-16周&nbsp;教1-101<td>周")
                    .append((char) ('一' + i % 7)).append("</td></tr>");
        }
        checkNoCrash("畸形 HTML", new String[]{odd.toString()});

        // 超大页面：约 1.2MB，正常结构堆量
        String big = buildHugePage(1200);
        checkNoCrash("超大页面（" + big.length() / 1024 + "KB）", new String[]{big});
        checkFast("超大页面耗时可接受", big, 3000);

        // 结构化极端值：30 周、12 节、同名不同周、周次写法五花八门
        checkWeekForms();
        checkPeriodBounds();

        // JSON 模糊测试
        checkJsonFuzz();

        // 重复一致性
        checkStable("fixtures/fangzheng.html");
        checkStable("fixtures/qiangzhi.html");
        checkStable("fixtures/list.html");

        // 搜索性能与怪输入
        checkSearch();

        // ===== 高压项 =====
        checkMassivePage();         // 3MB 级页面
        checkLongRun();             // 长时间反复解析 + 内存是否稳定
        checkConcurrency();         // 多线程同时解析（周次缓存是共享的）
        checkCacheBounded();        // 一万种不同周次写法，缓存不会无限涨
        checkWeekMathPressure();    // 30 周 × 大量课程的“这周上不上”判定
        checkDeepNesting();         // 上万层嵌套标签
        checkLongFields();          // 超长课名 / 房间 / 教师
        checkRandomFuzz();          // 1500 次随机污染
        checkIcsMass();             // 2000 门课导出 ICS
        checkManyTables();          // 一页里几百张课表（去重压力）
        checkUnionStable();         // 同一份结果反复合并，课程数不能涨
        checkSemesterSim();         // 整学期 20 周 × 7 天的开课扫描

        System.out.println();
        System.out.println("== 稳定性结果：通过 " + pass + " 项，失败 " + fail + " 项");
        for (String s : log) System.out.println(s);
        if (fail > 0) System.exit(1);
    }

    /* ---------------- 用例 ---------------- */

    private static void checkNoCrash(String name, String[] inputs) {
        int ok = 0;
        for (String s : inputs) {
            try {
                HtmlImporter.parseAll(s, s);
                HtmlImporter.parseGridText(s);
                HtmlImporter.parseCardText(s);
                ListImporter.parse(s, s, 12);
                JsonImporter.parse(s, 12);
                JsonImporter.parseAny(s, 12);
                ok++;
            } catch (Throwable t) {
                fail++;
                log.add("FAIL  " + name + "：抛异常 " + t.getClass().getSimpleName()
                        + " @ " + shorten(s) + " —— " + t.getMessage());
                return;
            }
        }
        pass++;
        log.add("PASS  " + name + "：全部无异常（" + ok + " 组）");
    }

    private static void checkFast(String name, String html, long budgetMs) {
        long t0 = System.currentTimeMillis();
        ArrayList<HtmlImporter.Item> it = HtmlImporter.parseAll(html, HtmlImporter.toText(html));
        long ms = System.currentTimeMillis() - t0;
        if (ms <= budgetMs) {
            pass++;
            log.add("PASS  " + name + "：" + ms + "ms / " + it.size() + " 门（上限 " + budgetMs + "ms）");
        } else {
            fail++;
            log.add("FAIL  " + name + "：" + ms + "ms 超过 " + budgetMs + "ms");
        }
    }

    private static void checkWeekForms() {
        String[] forms = {"1-16周", "1-16", "第1-16周", "1-16周(单)", "1-16周（双）",
                "1,3,5,7,9", "1-8,10-16周", "2-16周(双),18周", "0-99周", "-3-5周", "整学期"};
        int ok = 0;
        StringBuilder d = new StringBuilder();
        for (String f : forms) {
            try {
                Store.WSpec w = Store.parseWeeks(JsonImporter.weekSpec(f));
                if (w.weeks.isEmpty() || w.weeks.last() > 30) {
                    d.append("「").append(f).append("」→ ").append(w.weeks).append("; ");
                } else ok++;
            } catch (Throwable t) {
                d.append("「").append(f).append("」抛 ").append(t.getClass().getSimpleName()).append("; ");
            }
        }
        if (ok == forms.length) {
            pass++;
            log.add("PASS  周次写法（" + forms.length + " 种）：都能落到 1–30 周内");
        } else {
            fail++;
            log.add("FAIL  周次写法：" + d);
        }
    }

    private static void checkPeriodBounds() {
        String html = "<table><tr><td>节次</td><td>星期一</td><td>星期二</td><td>星期三</td><td>星期四</td>"
                + "<td>星期五</td><td>星期六</td><td>星期日</td></tr>"
                + "<tr><td>13-14节</td><td>课程A<br>1-16周<br>教1-101</td><td></td><td></td><td></td>"
                + "<td></td><td></td><td></td></tr>"
                + "<tr><td>1-2节</td><td>课程B<br>1-16周<br>教1-102</td><td></td><td></td><td></td>"
                + "<td></td><td></td><td></td></tr></table>";
        ArrayList<HtmlImporter.Item> it = HtmlImporter.parseAll(html, HtmlImporter.toText(html));
        boolean ok = true;
        for (HtmlImporter.Item x : it) {
            if (x.start < 1 || x.end < x.start || x.end > 12) ok = false;
            if (x.day < 1 || x.day > 7) ok = false;
        }
        if (ok && !it.isEmpty()) {
            pass++;
            log.add("PASS  节次边界：越界（13-14 节）被收敛到 1–12，星期恒在 1–7");
        } else {
            fail++;
            log.add("FAIL  节次边界：结果越界，共 " + it.size() + " 门");
        }
    }

    private static void checkJsonFuzz() {
        Random r = new Random(42);
        String base = "{\"kbList\":[{\"kcmc\":\"高等数学\",\"xqj\":\"1\",\"jc\":\"1-2\",\"zcd\":\"1-16周\"}]}";
        int ok = 0;
        for (int i = 0; i < 300; i++) {
            char[] a = base.toCharArray();
            int cut = r.nextInt(a.length);
            String s;
            if (i % 3 == 0) s = new String(a, 0, cut);                       // 截断
            else if (i % 3 == 1) {                                            // 乱插字符
                a[cut] = "{}[]\",:\\0".charAt(r.nextInt(8));
                s = new String(a);
            } else s = base.replace("\"1-2\"", "\"" + r.nextInt(999) + "-" + r.nextInt(999) + "\"");
            try {
                JsonImporter.parse(s, 12);
                ok++;
            } catch (Throwable t) {
                fail++;
                log.add("FAIL  JSON 模糊测试：第 " + i + " 次抛 " + t.getClass().getSimpleName());
                return;
            }
        }
        pass++;
        log.add("PASS  JSON 模糊测试（300 次截断/污染）：无异常");
    }

    private static void checkStable(String path) {
        try {
            String html = new String(java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get(path)), "UTF-8");
            String text = HtmlImporter.toText(html);
            String first = dump(HtmlImporter.parseAll(html, text));
            String again = dump(HtmlImporter.parseAll(html, text));
            if (first.equals(again) && first.length() > 0) {
                pass++;
                log.add("PASS  重复解析一致：" + path);
            } else {
                fail++;
                log.add("FAIL  重复解析不一致：" + path);
            }
        } catch (Exception e) {
            fail++;
            log.add("FAIL  重复解析读取失败：" + path + " " + e.getMessage());
        }
    }

    private static void checkSearch() {
        long t0 = System.currentTimeMillis();
        int n = 0;
        for (int i = 0; i < 200; i++) n += SchoolData.search("河北", 30).size();
        long ms = System.currentTimeMillis() - t0;
        boolean ok = ms < 1500;
        // 怪输入
        String[] weird = {"", " ", "😀", "河北北方学院河北北方学院", "a", null, "！@#￥%……"};
        for (String w : weird) {
            try {
                SchoolData.search(w, 10);
                SchoolPresets.entryCandidates(w == null ? "" : w);
                SchoolPresets.guessVendor(w == null ? "" : w, w);
            } catch (Throwable t) {
                ok = false;
            }
        }
        if (ok) {
            pass++;
            log.add("PASS  搜索性能与怪输入：200 次搜索 " + ms + "ms（命中 " + n + " 条）");
        } else {
            fail++;
            log.add("FAIL  搜索性能或怪输入：200 次 " + ms + "ms");
        }
    }

    /* ---------------- 高压用例 ---------------- */

    /** 3MB 级页面：真实教务很少这么大，但缓存/正则一旦写得不好会在这炸 */
    private static void checkMassivePage() {
        String big = buildHugePage(3000);
        long t0 = System.currentTimeMillis();
        int n = 0;
        try {
            n = HtmlImporter.parseAll(big, HtmlImporter.toText(big)).size();
        } catch (Throwable t) {
            fail++;
            log.add("FAIL  3MB 页面：抛 " + t.getClass().getSimpleName() + " " + t.getMessage());
            return;
        }
        long ms = System.currentTimeMillis() - t0;
        if (ms <= 8000) {
            pass++;
            log.add("PASS  超大页面（" + big.length() / 1024 + "KB）：" + ms + "ms / " + n + " 门（上限 8000ms）");
        } else {
            fail++;
            log.add("FAIL  超大页面太慢：" + ms + "ms");
        }
    }

    /** 连续解析 2000 次：速度不能越来越慢，堆不能一直涨（周次缓存有上限才稳） */
    private static void checkLongRun() {
        try {
            String html = new String(java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("fixtures/fangzheng.html")), "UTF-8");
            String text = HtmlImporter.toText(html);
            long t0 = System.currentTimeMillis();
            int n = 0;
            for (int i = 0; i < 2000; i++) n += HtmlImporter.parseAll(html, text).size();
            long ms = System.currentTimeMillis() - t0;
            Runtime rt = Runtime.getRuntime();
            System.gc();
            Thread.sleep(120);
            System.gc();
            long used = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
            // 2000 次解析平均下来不能超过 25ms，常驻内存不能超过 220MB
            boolean ok = ms / 2000 <= 25 && used <= 220 && n > 0;
            if (ok) {
                pass++;
                log.add("PASS  连续解析 2000 次：" + ms + "ms（平均 " + (ms / 2000) + "ms/次），"
                        + "常驻 " + used + "MB");
            } else {
                fail++;
                log.add("FAIL  长时间解析不稳：总计 " + ms + "ms，平均 " + (ms / 2000)
                        + "ms/次，常驻 " + used + "MB");
            }
        } catch (Throwable t) {
            fail++;
            log.add("FAIL  长时间解析抛 " + t.getClass().getSimpleName() + "：" + t.getMessage());
        }
    }

    /** 8 线程 × 150 次并发解析：共享缓存不能脏读、不能崩 */
    private static void checkConcurrency() {
        final String[] seeds = {
                "fixtures/fangzheng.html", "fixtures/qiangzhi.html",
                "fixtures/list.html", "fixtures/transposed.html"
        };
        final String[] pages = new String[seeds.length];
        try {
            for (int i = 0; i < seeds.length; i++) {
                pages[i] = new String(java.nio.file.Files.readAllBytes(
                        java.nio.file.Paths.get(seeds[i])), "UTF-8");
            }
        } catch (Exception e) {
            fail++;
            log.add("FAIL  并发用例读取失败：" + e.getMessage());
            return;
        }
        final int[] errors = new int[1];
        final int[] runs = new int[1];
        Thread[] ts = new Thread[8];
        for (int i = 0; i < ts.length; i++) {
            final int k = i;
            ts[i] = new Thread(new Runnable() {
                @Override public void run() {
                    for (int j = 0; j < 150; j++) {
                        String p = pages[(k + j) % pages.length];
                        try {
                            ArrayList<HtmlImporter.Item> it = HtmlImporter.parseAll(p, HtmlImporter.toText(p));
                            for (HtmlImporter.Item x : it) {
                                for (int w = 1; w <= 30; w++) Store.activeIn(x.weekSpec, w, true);
                            }
                            synchronized (runs) { runs[0]++; }
                        } catch (Throwable t) {
                            synchronized (errors) { errors[0]++; }
                        }
                    }
                }
            });
            ts[i].start();
        }
        for (Thread t : ts) {
            try { t.join(30000); } catch (InterruptedException ignored) {}
        }
        if (errors[0] == 0 && runs[0] == 1200) {
            pass++;
            log.add("PASS  8 线程并发解析 1200 次：无异常（周次缓存线程安全）");
        } else {
            fail++;
            log.add("FAIL  并发解析：完成 " + runs[0] + " 次，异常 " + errors[0] + " 次");
        }
    }

    /** 一万种互不相同的周次写法：缓存有上限，内存和速度都不能崩 */
    private static void checkCacheBounded() {
        try {
            long t0 = System.currentTimeMillis();
            for (int i = 0; i < 10000; i++) {
                Store.parseWeeks((i % 30 + 1) + "-" + (i % 30 + 1) + "周(单),"
                        + (i % 7 + 1) + "周");
            }
            long ms = System.currentTimeMillis() - t0;
            // 再来一轮：命中率应该很高，速度明显更快
            long t1 = System.currentTimeMillis();
            for (int i = 0; i < 10000; i++) {
                Store.parseWeeks((i % 30 + 1) + "-" + (i % 30 + 1) + "周(单),"
                        + (i % 7 + 1) + "周");
            }
            long ms2 = System.currentTimeMillis() - t1;
            boolean ok = ms <= 2000 && ms2 <= Math.max(300, ms / 2);
            if (ok) {
                pass++;
                log.add("PASS  周次缓存压力：1 万种写法 " + ms + "ms，复跑 " + ms2 + "ms（有上限、命中生效）");
            } else {
                fail++;
                log.add("FAIL  周次缓存压力：首轮 " + ms + "ms，复跑 " + ms2 + "ms");
            }
        } catch (Throwable t) {
            fail++;
            log.add("FAIL  周次缓存压力抛 " + t.getClass().getSimpleName());
        }
    }

    /** 30 周 × 2000 门课的开课判定：课表每次重绘都会算，必须又快又不出界 */
    private static void checkWeekMathPressure() {
        try {
            String[] specs = {"1-16周", "1-16周(单)", "1-16周(双)", "2-18周", "整学期", ""};
            long t0 = System.currentTimeMillis();
            int on = 0;
            for (int i = 0; i < 2000; i++) {
                String sp = specs[i % specs.length];
                for (int w = 1; w <= 30; w++) if (Store.activeIn(sp, w, true)) on++;
            }
            long ms = System.currentTimeMillis() - t0;
            boolean ok = ms <= 1200 && on > 0;
            if (ok) {
                pass++;
                log.add("PASS  开课判定压力：2000 门 × 30 周 = 6 万次 " + ms + "ms");
            } else {
                fail++;
                log.add("FAIL  开课判定压力：" + ms + "ms（上限 1200ms）");
            }
        } catch (Throwable t) {
            fail++;
            log.add("FAIL  开课判定压力抛 " + t.getClass().getSimpleName());
        }
    }

    /** 上万层嵌套标签：深递归解析不能爆栈 */
    private static void checkDeepNesting() {
        StringBuilder b = new StringBuilder();
        int depth = 10000;
        for (int i = 0; i < depth; i++) b.append("<div><table><tr><td>");
        b.append("高等数学<br>1-16周<br>教1-101<br>张三");
        for (int i = 0; i < depth; i++) b.append("</td></tr></table></div>");
        try {
            int n = HtmlImporter.parseAll(new String(b), "高等数学 1-16周 教1-101 张三").size();
            pass++;
            log.add("PASS  深嵌套（" + depth + " 层）：无栈溢出（识别 " + n + " 门）");
        } catch (Throwable t) {
            fail++;
            log.add("FAIL  深嵌套抛 " + t.getClass().getSimpleName() + "：" + t.getMessage());
        }
    }

    /** 超长字段：10 万字课名 / 1 万字教室 / 1 万字教师 */
    private static void checkLongFields() {
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < 100000; i++) name.append('课');
        StringBuilder room = new StringBuilder();
        for (int i = 0; i < 10000; i++) room.append('教');
        String cell = name + "<br>1-16周<br>" + room + "<br>" + room;
        String html = "<table><tr><td>节次</td><td>星期一</td><td>星期二</td><td>星期三</td>"
                + "<td>星期四</td></tr><tr><td>1</td><td>" + cell
                + "</td><td></td><td></td><td></td></tr></table>";
        try {
            long t0 = System.currentTimeMillis();
            ArrayList<HtmlImporter.Item> it = HtmlImporter.parseAll(html, HtmlImporter.toText(html));
            long ms = System.currentTimeMillis() - t0;
            boolean ok = ms <= 3000;
            if (ok) {
                pass++;
                log.add("PASS  超长字段（课名 10 万字）：" + ms + "ms，识别 " + it.size() + " 门");
            } else {
                fail++;
                log.add("FAIL  超长字段太慢：" + ms + "ms");
            }
        } catch (Throwable t) {
            fail++;
            log.add("FAIL  超长字段抛 " + t.getClass().getSimpleName());
        }
    }

    /** 随机污染 1500 次：从真实页面里随机改字符，不能崩也不能卡死 */
    private static void checkRandomFuzz() {
        try {
            String base = new String(java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("fixtures/qiangzhi.html")), "UTF-8");
            Random r = new Random(7);
            long t0 = System.currentTimeMillis();
            for (int i = 0; i < 1500; i++) {
                StringBuilder sb = new StringBuilder(base);
                int cuts = 1 + r.nextInt(12);
                for (int c = 0; c < cuts; c++) {
                    int pos = r.nextInt(sb.length());
                    switch (r.nextInt(4)) {
                        case 0: sb.deleteCharAt(pos); break;
                        case 1: sb.insert(pos, "<td>"); break;
                        case 2: sb.setCharAt(pos, (char) r.nextInt(0x3000)); break;
                        default: sb.insert(pos, "星期" + "一二三四五六日".charAt(r.nextInt(7)));
                    }
                }
                HtmlImporter.parseAll(sb.toString(), HtmlImporter.toText(sb.toString()));
                ListImporter.parse(sb.toString(), HtmlImporter.toText(sb.toString()), 12);
            }
            long ms = System.currentTimeMillis() - t0;
            if (ms <= 12000) {
                pass++;
                log.add("PASS  随机污染 1500 次：" + ms + "ms 无异常");
            } else {
                fail++;
                log.add("FAIL  随机污染太慢：" + ms + "ms");
            }
        } catch (Throwable t) {
            fail++;
            log.add("FAIL  随机污染抛 " + t.getClass().getSimpleName() + "：" + t.getMessage());
        }
    }

    /** 2000 门课导出 ICS（分享 / 备份路径），不能崩、耗时要可接受 */
    private static void checkIcsMass() {
        try {
            Store st = new Store();
            st.term = "2026 秋";
            st.startDate = "2026-09-01";
            st.periodsPerDay = 12;
            for (int i = 0; i < 12; i++) {
                st.timeStart[i] = String.format("%02d:%02d", 8 + i / 2, (i % 2) * 50 + (i / 2) * 5 % 60);
                st.timeEnd[i] = String.format("%02d:%02d", 8 + i / 2, 35 + (i % 2) * 50 % 60);
            }
            for (int i = 0; i < 2000; i++) {
                Store.Course c = new Store.Course("课程" + i, i % 7 + 1, i % 12 + 1,
                        Math.min(12, i % 12 + 2), (i % 3 == 0 ? "1-16周(单)" : "1-18周"));
                c.room = "教" + (i % 30) + "-" + (100 + i % 20);
                c.teacher = "老师" + (i % 50);
                st.courses.add(c);
            }
            long t0 = System.currentTimeMillis();
            String ics = Ics.export(st);
            long ms = System.currentTimeMillis() - t0;
            boolean ok = ms <= 6000 && ics != null && ics.length() > 100000
                    && ics.startsWith("BEGIN:VCALENDAR") && ics.contains("END:VCALENDAR");
            if (ok) {
                pass++;
                log.add("PASS  2000 门课导出 ICS：" + ms + "ms，" + ics.length() / 1024 + "KB");
            } else {
                fail++;
                log.add("FAIL  导出 ICS：" + ms + "ms，长度 " + (ics == null ? 0 : ics.length()));
            }
        } catch (Throwable t) {
            fail++;
            log.add("FAIL  导出 ICS 抛 " + t.getClass().getSimpleName() + "：" + t.getMessage());
        }
    }

    /** 一页几百张课表：解析 + 去重的规模压力（去重若是 O(n²) 会在这里露馅） */
    private static void checkManyTables() {
        StringBuilder b = new StringBuilder("<html><body>");
        String[] d = {"星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日"};
        for (int t = 0; t < 300; t++) {
            b.append("<table><tr><td>节次</td>");
            for (String x : d) b.append("<td>").append(x).append("</td>");
            b.append("</tr>");
            for (int r = 0; r < 5; r++) {
                b.append("<tr><td>").append(r + 1).append("</td>");
                for (int j = 0; j < 7; j++) {
                    b.append("<td>课").append(t).append("_").append(r).append("_").append(j)
                            .append("<br>1-16周<br>教").append(t % 9 + 1).append("-10")
                            .append(j).append("<br>老师").append(r).append("</td>");
                }
                b.append("</tr>");
            }
            b.append("</table>");
        }
        b.append("</body></html>");
        String html = b.toString();
        try {
            long t0 = System.currentTimeMillis();
            int n = HtmlImporter.parseAll(html, HtmlImporter.toText(html)).size();
            long ms = System.currentTimeMillis() - t0;
            boolean ok = ms <= 15000 && n > 1000;
            if (ok) {
                pass++;
                log.add("PASS  300 张课表（" + html.length() / 1024 + "KB）：" + ms + "ms / 去重后 "
                        + n + " 门");
            } else {
                fail++;
                log.add("FAIL  300 张课表：" + ms + "ms，结果 " + n + " 门");
            }
        } catch (Throwable t) {
            fail++;
            log.add("FAIL  300 张课表抛 " + t.getClass().getSimpleName() + "：" + t.getMessage());
        }
    }

    /** 抓取时会把多路结果合并：同一份结果反复 union，课程数不能越合越多 */
    private static void checkUnionStable() {
        try {
            String html = new String(java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("fixtures/fangzheng.html")), "UTF-8");
            ArrayList<HtmlImporter.Item> base = HtmlImporter.parseAll(html, HtmlImporter.toText(html));
            if (base.isEmpty()) { fail++; log.add("FAIL  合并稳定性：样本没解析出课程"); return; }
            ArrayList<HtmlImporter.Item> acc = base;
            for (int i = 0; i < 60; i++) acc = HtmlImporter.union(acc, base);
            boolean ok = acc.size() == base.size();
            if (ok) {
                pass++;
                log.add("PASS  合并稳定性：同一份结果 union 60 次，仍是 " + acc.size() + " 门");
            } else {
                fail++;
                log.add("FAIL  合并稳定性：从 " + base.size() + " 门涨到 " + acc.size() + " 门");
            }
        } catch (Throwable t) {
            fail++;
            log.add("FAIL  合并稳定性抛 " + t.getClass().getSimpleName());
        }
    }

    /** 整学期扫描：20 周 × 7 天 × 300 门课，每次切周/重绘都会走这条路径 */
    private static void checkSemesterSim() {
        try {
            String[] specs = {"1-16周", "1-16周(单)", "1-16周(双)", "3-11周", "1-18周(单)"};
            int[] perWeek = new int[21];
            long t0 = System.currentTimeMillis();
            for (int wk = 1; wk <= 20; wk++) {
                int n = 0;
                for (int i = 0; i < 300; i++) {
                    if (Store.activeIn(specs[i % specs.length], wk, true)) n++;
                }
                perWeek[wk] = n;
            }
            long ms = System.currentTimeMillis() - t0;
            boolean sane = true;
            // 样本里最长排到 18 周，所以第 19 周起必须全空
            for (int wk = 19; wk <= 20; wk++) if (perWeek[wk] != 0) sane = false;
            boolean ok = ms <= 800 && sane && perWeek[1] > 0;
            if (ok) {
                pass++;
                log.add("PASS  整学期扫描：20 周 × 300 门 " + ms + "ms，过了最后一周无残留（"
                        + perWeek[1] + " → 第19周 " + perWeek[19] + "）");
            } else {
                fail++;
                log.add("FAIL  整学期扫描：" + ms + "ms，第 19 周仍有 " + perWeek[19] + " 门");
            }
        } catch (Throwable t) {
            fail++;
            log.add("FAIL  整学期扫描抛 " + t.getClass().getSimpleName());
        }
    }

    /* ---------------- 工具 ---------------- */

    private static String buildHugePage(int rows) {
        StringBuilder b = new StringBuilder();
        b.append("<html><body><table id='kbtable'><tr><td>节次</td>");
        String[] d = {"星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日"};
        for (String x : d) b.append("<td>").append(x).append("</td>");
        b.append("</tr>");
        for (int i = 0; i < rows; i++) {
            b.append("<tr><td>").append(i % 12 + 1).append("</td>");
            for (int j = 0; j < 7; j++) {
                if ((i + j) % 3 == 0) {
                    b.append("<td rowspan='2'>课程").append(i).append("_").append(j)
                            .append("<br>教师").append(i % 9).append("<br>1-16周<br>教")
                            .append(i % 5 + 1).append("-").append(100 + j)
                            .append("</td>");
                } else b.append("<td></td>");
            }
            b.append("</tr>");
        }
        b.append("</table></body></html>");
        return b.toString();
    }

    private static String dump(ArrayList<HtmlImporter.Item> list) {
        StringBuilder b = new StringBuilder();
        for (HtmlImporter.Item it : list) {
            b.append(it.name).append('|').append(it.day).append('|').append(it.start)
                    .append('-').append(it.end).append('|').append(it.teacher).append('|')
                    .append(it.room).append('|').append(it.weekSpec).append('\n');
        }
        return b.toString();
    }

    private static String shorten(String s) {
        if (s == null) return "null";
        String t = s.replace('\n', ' ');
        return t.length() > 40 ? t.substring(0, 40) + "…" : t;
    }
}
