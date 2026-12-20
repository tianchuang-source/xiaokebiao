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
