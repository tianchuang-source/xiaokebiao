package com.kebiao.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

public class MainActivity extends Activity implements TimetableView.OnCourseTap {

    private static final int REQ_PDF = 22;
    private static final int REQ_HTML = 44;
    private static final int REQ_BAK_OUT = 55;
    private static final int REQ_BAK_IN = 66;
    private static final int REQ_ICS_OUT = 77;
    private static final int REQ_ICS_IN = 88;
    private static final int REQ_JW = 33;
    private static final int REQ_BG = 99;
    private static final int REQ_NOTIFY = 501;
    private static final int REQ_EMPTY = 502;
    private static final int REQ_WBG = 503;

    private static final int BG = 0xFFF5F7FB;
    private static final int INK = 0xFF11161F;
    private static final int SUB = 0xFF98A1B0;
    private static final int BLUE = 0xFF3B6CF6;
    private static final int LINE = 0xFFEDF1F7;

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private Store st;
    private int tab = 1;
    private int week = 1;
    private boolean started = false;

    private FrameLayout content;
    private LinearLayout header;
    private TextView titleTv, subTv;
    private final ArrayList<IconView> navIcons = new ArrayList<IconView>();
    private final ArrayList<TextView> navLabels = new ArrayList<TextView>();
    private TimetableView grid;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        st = Store.get(this);
        week = st.currentWeek();
        setContentView(buildRoot());
        showTab(1);
        handleIncoming(getIntent());
        Updater.maybeAutoCheck(this);
    }

    @Override
    protected void onNewIntent(Intent it) {
        super.onNewIntent(it);
        setIntent(it);
        handleIncoming(it);
    }

    /** 从微信/QQ/文件管理器“用其他应用打开”一个 html 或备份文件 */
    private void handleIncoming(Intent it) {
        if (it == null) return;
        Uri u = it.getData();
        if (u == null && Intent.ACTION_SEND.equals(it.getAction())) {
            Object o = it.getParcelableExtra(Intent.EXTRA_STREAM);
            if (o instanceof Uri) u = (Uri) o;
        }
        if (u == null) return;
        String type = it.getType();
        String name = String.valueOf(u.getLastPathSegment()).toLowerCase();
        if (name.endsWith(".json")) {
            try { askRestore(readText(u)); } catch (Exception e) { toast("读取失败"); }
        } else if (name.endsWith(".ics")) {
            try {
                ArrayList<Store.Course> l = Ics.parse(readText(u), st);
                if (l.isEmpty()) toast("这个 .ics 里没识别到课程");
                else confirmImport(l, "ICS");
            } catch (Exception e) { toast("读取失败"); }
        } else if (name.endsWith(".pdf")) {
            importPdfUri(u);
        } else {
            importHtml(u, type != null && type.contains("html") ? "网页源码" : "导入文件");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (started) {
            week = Math.max(1, Math.min(st.totalWeeks, week));
            showTab(tab);
        }
        started = true;
        try { Remind.schedule(this); } catch (Throwable ignored) {}
        try { maybeRemindPopup(); } catch (Throwable ignored) {}
        try { WidgetProvider.refresh(this); } catch (Throwable ignored) {}
        startFrontCheck();
    }

    private final android.os.Handler frontHandler = new android.os.Handler();
    private final Runnable frontCheck = new Runnable() {
        @Override public void run() {
            try { maybeRemindPopup(); } catch (Throwable ignored) {}
            frontHandler.postDelayed(this, 45000);
        }
    };

    /** App 在前台时，每 45 秒看一眼“有没有快到上课时间” */
    private void startFrontCheck() {
        frontHandler.removeCallbacks(frontCheck);
        if (st.remindOn) frontHandler.postDelayed(frontCheck, 45000);
    }

    @Override
    protected void onPause() {
        super.onPause();
        frontHandler.removeCallbacks(frontCheck);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_NOTIFY) {
            toast(res.length > 0 && res[0] == 0 ? "已允许提醒" : "没给通知权限，提醒不会显示");
        }
    }

    private int dp(float v) { return Ui.dp(this, v); }

    private void toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    /* ================= 骨架 ================= */

    private View buildRoot() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        header = buildHeader();
        root.addView(header, new LinearLayout.LayoutParams(MATCH, WRAP));
        root.addView(hairline());

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        root.addView(hairline());
        root.addView(buildNav(), new LinearLayout.LayoutParams(MATCH, dp(54)));

        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(0xFFFFFFFF);
            getWindow().setNavigationBarColor(0xFFFFFFFF);
        }
        return root;
    }

    private View hairline() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, Math.max(1, dp(0.8f))));
        return v;
    }

    /* ================= 顶部 ================= */

    private LinearLayout buildHeader() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setBackgroundColor(0xFFFFFFFF);
        h.setPadding(dp(16), dp(8), dp(10), dp(8));

        LinearLayout row = Ui.row(this);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        titleTv = tv("", 19, INK, true);
        subTv = tv("", 11.5f, SUB, false);
        col.addView(titleTv);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WRAP, WRAP);
        slp.topMargin = dp(2);
        col.addView(subTv, slp);
        col.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { goToday(); }
        });
        row.addView(col, new LinearLayout.LayoutParams(0, WRAP, 1f));

        row.addView(circleBtn("‹", new View.OnClickListener() {
            @Override public void onClick(View v) { changeWeek(-1); }
        }));
        row.addView(circleBtn("›", new View.OnClickListener() {
            @Override public void onClick(View v) { changeWeek(1); }
        }));
        row.addView(circleBtn("＋", new View.OnClickListener() {
            @Override public void onClick(View v) { editCourse(null); }
        }));
        row.addView(importBtn());

        h.addView(row);
        updateHeader();
        return h;
    }

    private TextView circleBtn(String s, View.OnClickListener l) {
        TextView t = tv(s, 17, 0xFF48525F, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(0xFFF2F5FA, dp(16)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(32), dp(32));
        lp.leftMargin = dp(5);
        t.setLayoutParams(lp);
        t.setOnClickListener(l);
        return t;
    }

    private TextView importBtn() {
        TextView t = tv("导入", 13, BLUE, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(0xFFEAF0FF, dp(16)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(50), dp(32));
        lp.leftMargin = dp(5);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showImportMenu(); }
        });
        return t;
    }

    private void updateHeader() {
        int cur = st.currentWeek();
        String base = "第 " + week + " 周";
        String tail = "（" + (week == cur ? "本周" : "非本周") + "）";
        SpannableString ss = new SpannableString(base + tail);
        ss.setSpan(new ForegroundColorSpan(week == cur ? BLUE : SUB),
                base.length(), ss.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new RelativeSizeSpan(0.55f),
                base.length(), ss.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        titleTv.setText(ss);

        Calendar a = st.dateOf(week, 1), z = st.dateOf(week, 7);
        subTv.setText(String.format(Locale.US, "%d/%d – %d/%d · %s",
                a.get(Calendar.MONTH) + 1, a.get(Calendar.DAY_OF_MONTH),
                z.get(Calendar.MONTH) + 1, z.get(Calendar.DAY_OF_MONTH),
                st.parityCN(week)));
    }

    private void changeWeek(int d) {
        int nw = Math.max(1, Math.min(st.totalWeeks, week + d));
        if (nw == week) return;
        week = nw;
        updateHeader();
        if (tab == 1 && grid != null) grid.setWeek(week);
        else if (tab == 0) showTab(0);
    }

    private void goToday() {
        week = st.currentWeek();
        updateHeader();
        if (tab == 1 && grid != null) grid.setWeek(week);
        else if (tab == 0) showTab(0);
        toast("已回到本周");
    }

    /* ================= 底部导航 ================= */

    private LinearLayout buildNav() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0xFFFFFFFF);
        bar.addView(navItem("日程", 0, 0));
        bar.addView(navItem("课表", 1, 1));
        bar.addView(navItem("我的", 2, 2));
        return bar;
    }

    private View navItem(String label, int kind, final int idx) {
        LinearLayout it = new LinearLayout(this);
        it.setOrientation(LinearLayout.VERTICAL);
        it.setGravity(Gravity.CENTER);
        it.setLayoutParams(new LinearLayout.LayoutParams(0, MATCH, 1f));

        IconView ic = new IconView(this, kind);
        it.addView(ic, new LinearLayout.LayoutParams(dp(21), dp(21)));

        TextView t = tv(label, 10.5f, 0xFF9AA3B2, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
        lp.topMargin = dp(3);
        it.addView(t, lp);

        it.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTab(idx); }
        });
        navIcons.add(ic);
        navLabels.add(t);
        return it;
    }

    private void updateNav() {
        for (int i = 0; i < navIcons.size(); i++) {
            boolean on = i == tab;
            navIcons.get(i).setColor(on ? BLUE : 0xFF9AA3B2);
            navLabels.get(i).setTextColor(on ? BLUE : 0xFF9AA3B2);
            navLabels.get(i).setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private void showTab(int t) {
        tab = t;
        content.removeAllViews();
        header.setVisibility(t == 2 ? View.GONE : View.VISIBLE);
        if (t != 2) updateHeader();
        updateNav();
        View page;
        if (t == 0) page = buildAgenda();
        else if (t == 1) page = buildGrid();
        else page = buildMine();
        content.addView(page);
        // 切换标签时内容轻轻淡入、往上托一点，比“硬切”舒服。
        // 动画期间把内容缓存成一张硬件层纹理，避免整页每帧重新排版文字（课表页文字很多）。
        if (Build.VERSION.SDK_INT >= 21) page.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        page.setAlpha(0f);
        page.setTranslationY(dp(5));
        page.animate().alpha(1f).translationY(0f)
                .setDuration(170).setInterpolator(new DecelerateInterpolator(2f))
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        if (Build.VERSION.SDK_INT >= 21) page.setLayerType(View.LAYER_TYPE_NONE, null);
                    }
                }).start();
    }

    /* ================= 课表页 ================= */

    private View buildGrid() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFFFFFFFF);
        sv.setVerticalScrollBarEnabled(false);
        grid = new TimetableView(this);
        grid.bind(st, week, this);
        grid.setOnWeekSwitch(new TimetableView.OnWeekSwitch() {
            @Override public void onWeekSwitch(int w) {
                week = w;
                updateHeader();
            }
        });
        sv.addView(grid, new FrameLayout.LayoutParams(MATCH, WRAP));
        return sv;
    }

    /* ================= 日程页 ================= */

    private int todayDow() {
        return (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1;
    }

    private View buildAgenda() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(12), dp(14), dp(24));

        int days = st.showWeekend ? 7 : 5;
        boolean thisWeek = week == st.currentWeek();
        int td = todayDow();

        for (int d = 1; d <= days; d++) {
            Calendar day = st.dateOf(week, d);
            boolean today = thisWeek && d == td;

            LinearLayout head = Ui.row(this);
            LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(WRAP, WRAP);
            headLp.topMargin = dp(d == 1 ? 2 : 14);
            headLp.bottomMargin = dp(7);

            TextView dl = tv(String.format(Locale.US, "%d/%d",
                    day.get(Calendar.MONTH) + 1, day.get(Calendar.DAY_OF_MONTH)),
                    today ? 15 : 13.5f, today ? BLUE : 0xFF5B6676, true);
            head.addView(dl);
            TextView wl = tv("  周" + Store.WD[d - 1] + (today ? " · 今天" : ""),
                    11.5f, today ? BLUE : SUB, false);
            head.addView(wl);
            col.addView(head, headLp);

            ArrayList<Store.Course> list = st.activeOn(week, d);
            if (list.isEmpty()) {
                if (st.emptyImg != null && st.emptyImg.length() > 0) {
                    android.widget.ImageView iv = new android.widget.ImageView(this);
                    iv.setImageBitmap(android.graphics.BitmapFactory.decodeFile(st.emptyImg));
                    iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                    iv.setAlpha(0.9f);
                    iv.setBackground(Ui.round(0xFFF6F8FB, dp(10)));
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(MATCH, dp(66));
                    ilp.leftMargin = dp(1);
                    ilp.rightMargin = dp(1);
                    col.addView(iv, ilp);
                    TextView none2 = tv("无课", 12, 0xFFBFC7D3, false);
                    LinearLayout.LayoutParams nlp2 = new LinearLayout.LayoutParams(WRAP, WRAP);
                    nlp2.leftMargin = dp(2);
                    nlp2.topMargin = dp(4);
                    col.addView(none2, nlp2);
                } else {
                    TextView none = tv("无课", 12.5f, 0xFFBFC7D3, false);
                    LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(WRAP, WRAP);
                    nlp.leftMargin = dp(2);
                    col.addView(none, nlp);
                }
            } else {
                for (int i = 0; i < list.size(); i++) {
                    col.addView(agendaRow(list.get(i)), agendaLp(i == list.size() - 1));
                }
            }
        }
        sv.addView(col);
        return sv;
    }

    private LinearLayout.LayoutParams agendaLp(boolean last) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = dp(last ? 4 : 8);
        return lp;
    }

    private View agendaRow(final Store.Course c) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackground(Ui.round(0xFFFFFFFF, dp(12)));
        row.setPadding(dp(11), dp(10), dp(12), dp(10));
        row.setGravity(Gravity.CENTER_VERTICAL);

        View bar = new View(this);
        bar.setBackground(Ui.round(Store.colorOf(c.color, BLUE), dp(3)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(3), dp(34));
        blp.rightMargin = dp(10);
        row.addView(bar, blp);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.addView(tv(c.name, 14.5f, INK, true));

        String t1 = st.timeStart[Math.min(15, Math.max(0, c.start - 1))];
        String t2 = st.timeEnd[Math.min(15, Math.max(0, c.end - 1))];
        StringBuilder meta = new StringBuilder();
        if (t1 != null && t1.length() > 0 && t2 != null && t2.length() > 0) {
            meta.append(t1).append("-").append(t2).append("   ");
        }
        if (c.room != null && c.room.length() > 0) meta.append(c.room);
        if (c.teacher != null && c.teacher.length() > 0) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(c.teacher);
        }
        if (meta.length() == 0) meta.append("第 ").append(c.start).append("-").append(c.end).append(" 节");

        TextView sub = tv(meta.toString(), 11, SUB, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WRAP, WRAP);
        slp.topMargin = dp(3);
        mid.addView(sub, slp);
        row.addView(mid, new LinearLayout.LayoutParams(0, WRAP, 1f));

        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showCourse(c, st.isActive(c, week)); }
        });
        return row;
    }

    /* ================= 我的 ================= */

    private View buildMine() {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(16), dp(14), dp(28));

        TextView mineTitle = tv("我的", 25, INK, true);
        mineTitle.setLetterSpacing(-0.01f);
        col.addView(mineTitle);
        TextView s = tv("学期 · 外观与桌面 · 提醒 · 数据", 12, SUB, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(WRAP, WRAP);
        slp.topMargin = dp(4);
        slp.bottomMargin = dp(16);
        col.addView(s, slp);

        // ① 顶部学期卡：本周一眼可见，点进去改学期
        col.addView(heroCard());

        // ①b 学期设置：只留最常用的两条
        LinearLayout c1 = card("作息与容量");
        c1.addView(row("上课时间", "第 1 节 " + st.timeStart[0] + " 起 · 改后自动顺延", true,
                new View.OnClickListener() {
            @Override public void onClick(View v) { editTimes(); }
        }));
        c1.addView(divider());
        c1.addView(row("容量与校正", st.periodsPerDay + " 节/天 · 共 " + st.totalWeeks + " 周", true,
                new View.OnClickListener() {
            @Override public void onClick(View v) { showTermMoreMenu(); }
        }));
        col.addView(c1);

        // ② 外观与桌面：小组件那 6 行合并成一个入口
        LinearLayout c2 = card("外观与桌面");
        c2.addView(row("显示与外观",
                (st.showWeekend ? "显示周末" : "隐藏周末") + " · "
                        + (st.showOtherWeek ? "非本周半透明" : "隐藏非本周") + " · 背景", true,
                new View.OnClickListener() {
            @Override public void onClick(View v) { showDisplayMenu(); }
        }));
        c2.addView(divider());
        c2.addView(row("桌面小组件",
                (st.widgetMode == 1 ? "日视图" : "周视图") + " · " + WidgetDraw.borderName(st.wBorder)
                        + " · " + WidgetSkin.name(st.wStyle), true,
                new View.OnClickListener() {
            @Override public void onClick(View v) { showWidgetMenu(); }
        }));
        c2.addView(divider());
        c2.addView(row("加组件前先看权限", "缺权限，桌面里会找不到小课表", true,
                new View.OnClickListener() {
            @Override public void onClick(View v) { widgetPermHint(); }
        }));
        col.addView(c2);

        // ③ 提醒
        LinearLayout cR = card("上课提醒");
        cR.addView(rowPill("上课提醒", st.remindOn ? "已开启" : "已关闭",
                st.remindOn ? 0xFF12A05A : 0xFF8B94A3,
                st.remindOn ? 0xFFE7F8EF : 0xFFF2F4F8,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                st.remindOn = !st.remindOn;
                st.save();
                if (st.remindOn) askNotifyPermission();
                Remind.schedule(MainActivity.this);
                showTab(2);
            }
        }));
        cR.addView(divider());
        cR.addView(row("提醒方式", remindSummary(), true, new View.OnClickListener() {
            @Override public void onClick(View v) { showRemindMenu(); }
        }));
        cR.addView(divider());
        cR.addView(rowPill("后台感知", st.bgSense ? "关 App 也提醒" : "仅前台",
                st.bgSense ? 0xFF3B6CF6 : 0xFF8B94A3,
                st.bgSense ? 0xFFE9F0FF : 0xFFF2F4F8,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                st.bgSense = !st.bgSense;
                st.save();
                Remind.schedule(MainActivity.this);
                showTab(2);
            }
        }));
        cR.addView(divider());
        cR.addView(row("测试与系统设置", "试弹一条 / 去系统设置", true, new View.OnClickListener() {
            @Override public void onClick(View v) { remindMoreMenu(); }
        }));
        col.addView(cR);

        // ④ 数据
        LinearLayout c3 = card("数据");
        c3.addView(row("分享课表给他人", "生成分享码", true, new View.OnClickListener() {
            @Override public void onClick(View v) { shareCode(); }
        }));
        c3.addView(divider());
        c3.addView(row("备份与导出", "备份、导出、恢复、清空", true, new View.OnClickListener() {
            @Override public void onClick(View v) { showDataMenu(); }
        }));
        c3.addView(divider());
        c3.addView(row("撤销上次导入", "还原到导入前的课表", true, new View.OnClickListener() {
            @Override public void onClick(View v) { undoImport(); }
        }));
        col.addView(c3);

        // ⑤ 关于
        final String ver = Updater.installed(this);
        LinearLayout c4 = card("关于");
        c4.addView(row("检查更新", "当前 v" + ver + " · 点一下查新版", true, new View.OnClickListener() {
            @Override public void onClick(View v) { Updater.check(MainActivity.this, true); }
        }));
        c4.addView(divider());
        c4.addView(rowPill("自动检查更新", st.autoUpdate ? "每天一次" : "已关闭",
                st.autoUpdate ? 0xFF12A05A : 0xFF8B94A3,
                st.autoUpdate ? 0xFFE7F8EF : 0xFFF2F4F8,
                new View.OnClickListener() {
            @Override public void onClick(View v) {
                st.autoUpdate = !st.autoUpdate;
                st.save();
                toast(st.autoUpdate ? "已开启自动检查更新" : "已关闭自动检查更新");
                showTab(2);
            }
        }));
        c4.addView(divider());
        c4.addView(row("关于小课表", "v" + ver + " · 作者与授权说明", true,
                new View.OnClickListener() {
            @Override public void onClick(View v) { showAboutDialog(); }
        }));
        col.addView(c4);

        TextView footer = tv("小课表 v" + ver + " · 天窗tianchuang", 11, 0xFFAEB7C4, false);
        footer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(MATCH, WRAP);
        flp.topMargin = dp(6);
        col.addView(footer, flp);

        sv.addView(col);
        return sv;
    }

    /** 学期：名称 / 开学日期 / 当前第几周 */
    private void showTermMenu() {
        final String[] items = new String[]{
                "学期名称：" + st.term,
                "开学日期（第 1 周周一）：" + st.startDate,
                "当前是第几周：第 " + st.currentWeek() + " 周"
        };
        new AlertDialog.Builder(this).setTitle("学期")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == 0) editTerm();
                        else if (i == 1) pickStart();
                        else pickCurrentWeek();
                    }
                }).show();
    }

    /** 学期容量与校正：总周数 / 每天节数 / 把这周设为第 1 周 */
    private void showTermMoreMenu() {
        final String[] items = new String[]{
                "学期总周数：" + st.totalWeeks + " 周",
                "每天节数：" + st.periodsPerDay + " 节",
                "把当前显示的第 " + week + " 周设为第 1 周"
        };
        new AlertDialog.Builder(this).setTitle("容量与校正")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == 0) editNumber("学期总周数", 1, 30, st.totalWeeks, 0);
                        else if (i == 1) editNumber("每天节数", 4, 16, st.periodsPerDay, 1);
                        else setThisWeekAsFirst();
                    }
                }).show();
    }

    /** 桌面小组件：把原来散在外面的 6 行收进来 */
    private void showWidgetMenu() {
        final String[] items = new String[]{
                "预览组件外观",
                "组件内容：" + (st.widgetMode == 1 ? "日视图 · 今天的课" : "周视图 · 整周课表"),
                "组件边框：" + WidgetDraw.borderName(st.wBorder),
                "组件样式：" + WidgetSkin.name(st.wStyle),
                "组件背景图片：" + (st.wBg != null && st.wBg.length() > 0 ? "已设置" : "未设置"),
                "图片淡化：" + st.wDim + "%"
        };
        new AlertDialog.Builder(this).setTitle("桌面小组件")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == 0) widgetPreview();
                        else if (i == 1) widgetModeMenu();
                        else if (i == 2) widgetBorderMenu();
                        else if (i == 3) widgetStyleMenu();
                        else if (i == 4) widgetPicMenu();
                        else widgetDim();
                    }
                }).show();
    }

    /** 关于：版本、能做什么、署名与授权，单独一层，不占首页 */
    private void showAboutDialog() {
        String ver = Updater.installed(this);
        String msg = "小课表 v" + ver + "\n\n"
                + "· 登录学校教务系统后自动抓取课表（内置浏览器，验证码可正常输入）\n"
                + "· 内置全国 2749 所高校名单，按校名搜索即可找到入口（教育部名单）\n"
                + "· 适配正方/强智/金智URP/青果/汇文/新开普等主流教务系统\n"
                + "· 也支持导入教务导出的 PDF 课表、粘贴文本、ICS 日历\n"
                + "· 单双周按周次编号自动识别\n"
                + "· 数据只保存在本机，不会上传\n\n"
                + "作者：天窗tianchuang\n"
                + "© 2026 天窗tianchuang 保留所有权利\n"
                + "授权：PolyForm Noncommercial License 1.0.0\n"
                + "仅限个人学习、研究与自用，禁止任何商业用途";
        new AlertDialog.Builder(this)
                .setTitle("关于小课表")
                .setMessage(msg)
                .setPositiveButton("知道了", null)
                .show();
    }

    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Ui.round(0xFFFFFFFF, dp(16)));
        c.setPadding(dp(16), dp(12), dp(16), dp(6));
        if (Build.VERSION.SDK_INT >= 21) c.setElevation(dp(1.5f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = dp(14);
        c.setLayoutParams(lp);

        // 标题前一根 4dp 的小色条，比纯灰字更有层次
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        View bar = new View(this);
        bar.setBackground(Ui.round(BLUE, dp(2)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(3), dp(11));
        blp.rightMargin = dp(7);
        head.addView(bar, blp);

        TextView t = tv(title, 12, 0xFF8C97A8, true);
        t.setLetterSpacing(0.04f);
        head.addView(t);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        hlp.topMargin = dp(6);
        hlp.bottomMargin = dp(4);
        c.addView(head, hlp);
        return c;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(0xFFF1F4F8);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, Math.max(1, dp(0.7f))));
        return v;
    }

    /** 点按反馈：用系统水波纹，不额外画东西 */
    private void pressable(View v) {
        android.util.TypedValue tv = new android.util.TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            v.setBackgroundResource(tv.resourceId);
        }
    }

    /** 带状态胶囊的行：开关类设置用颜色表态，比一串灰字好认 */
    private View rowPill(String label, String pill, int fg, int bg, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        pressable(r);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(13), 0, dp(13));

        r.addView(tv(label, 14.5f, 0xFF242C39, false),
                new LinearLayout.LayoutParams(0, WRAP, 1f));

        TextView p = tv(pill, 11.5f, fg, true);
        p.setGravity(Gravity.CENTER);
        p.setBackground(Ui.round(bg, dp(9)));
        p.setPadding(dp(9), dp(3), dp(9), dp(3));
        r.addView(p);

        TextView a = tv("›", 18, 0xFFCBD3DE, false);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(WRAP, WRAP);
        alp.leftMargin = dp(6);
        r.addView(a, alp);

        r.setOnClickListener(l);
        return r;
    }

    /** 顶部学期卡：一眼看清第几周、日期、单双周，点一下进学期设置 */
    private View heroCard() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFE7F0FF, 0xFFF7FAFF});
        g.setCornerRadius(dp(20));
        h.setBackground(g);
        h.setPadding(dp(18), dp(16), dp(18), dp(15));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView term = tv(st.term == null || st.term.length() == 0 ? "未命名学期" : st.term,
                12.5f, 0xFF5B7BAA, false);
        top.addView(term, new LinearLayout.LayoutParams(0, WRAP, 1f));

        final int cw = st.currentWeek();
        TextView par = tv(st.parityCN(cw), 11, 0xFF3B6CF6, true);
        par.setBackground(Ui.round(0x1A3B6CF6, dp(8)));
        par.setPadding(dp(8), dp(2), dp(8), dp(2));
        top.addView(par);
        h.addView(top);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.HORIZONTAL);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        mlp.topMargin = dp(6);
        TextView wk = tv("第 " + cw + " 周", 27, 0xFF173764, true);
        mid.addView(wk, new LinearLayout.LayoutParams(WRAP, WRAP));
        TextView tot = tv("  / 共 " + st.totalWeeks + " 周", 12.5f, 0xFF6F8AB0, false);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        tlp.leftMargin = dp(2);
        tlp.topMargin = dp(9);
        mid.addView(tot, tlp);
        h.addView(mid, mlp);

        Calendar a = st.dateOf(week, 1), z = st.dateOf(week, 7);
        String range = String.format(Locale.US, "%d/%d – %d/%d",
                a.get(Calendar.MONTH) + 1, a.get(Calendar.DAY_OF_MONTH),
                z.get(Calendar.MONTH) + 1, z.get(Calendar.DAY_OF_MONTH));
        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(MATCH, WRAP);
        blp.topMargin = dp(5);
        TextView rg = tv(range, 11.5f, 0xFF7C93B4, false);
        bot.addView(rg, new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView more = tv("学期设置 ›", 11.5f, 0xFF3B6CF6, true);
        bot.addView(more);
        h.addView(bot, blp);

        h.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTermMenu(); }
        });

        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        hlp.bottomMargin = dp(14);
        h.setLayoutParams(hlp);
        return h;
    }

    private View row(String label, String value, boolean arrow, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        pressable(r);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(14), 0, dp(14));

        TextView lb = tv(label, 14.5f, 0xFF242C39, false);
        lb.setSingleLine(true);
        r.addView(lb, new LinearLayout.LayoutParams(0, WRAP, 1f));

        if (value != null && value.length() > 0) {
            TextView v = tv(value, 12.5f, 0xFF98A1B0, false);
            v.setMaxWidth(dp(144));
            v.setSingleLine(true);
            v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(WRAP, WRAP);
            vp.leftMargin = dp(8);
            r.addView(v, vp);
        }
        if (arrow) {
            TextView a = tv("›", 18, 0xFFCBD3DE, false);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(WRAP, WRAP);
            alp.leftMargin = dp(6);
            r.addView(a, alp);
        }
        r.setOnClickListener(l);
        return r;
    }

    private void pickLead() {
        final String[] items = {"5 分钟", "10 分钟", "15 分钟", "20 分钟", "30 分钟"};
        final int[] vals = {5, 10, 15, 20, 30};
        int cur = 1;
        for (int i = 0; i < vals.length; i++) if (vals[i] == st.remindLead) cur = i;
        new AlertDialog.Builder(this).setTitle("提前几分钟提醒")
                .setSingleChoiceItems(items, cur, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        st.remindLead = vals[i];
                        st.save();
                        Remind.schedule(MainActivity.this);
                        d.dismiss();
                        showTab(2);
                    }
                }).show();
    }

    /** 跳到系统里本应用的设置页（自启动/省电/通知权限都在那） */
    private void openAppSettings() {
        try {
            Intent it = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            it.setData(Uri.parse("package:" + getPackageName()));
            startActivity(it);
        } catch (Exception e) {
            toast("打不开系统设置，请手动到「设置 → 应用 → 课表」里允许后台运行");
        }
    }

    private void askNotifyPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && !Remind.canNotify(this)) {
            try {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIFY);
            } catch (Throwable ignored) {}
        }
    }

    private void testRemind() {
        Remind.Next n = Remind.next(st, System.currentTimeMillis() - 60000L);
        if (n == null) { toast("课表里还没有可提醒的课"); return; }
        if (!Remind.canNotify(this)) { askNotifyPermission(); }
        Remind.push(this, n.c, n.start, st.remindLead);
        toast("已发出一条提醒（下拉通知栏看看）");
    }

    /** 打开 App 时，如果正好在“提前几分钟”的窗口内，直接在应用里弹窗提示 */
    private void maybeRemindPopup() {
        if (!st.remindOn) return;
        Remind.Next n = Remind.next(st, System.currentTimeMillis() - 60000L);
        if (n == null) return;
        long diff = n.start.getTimeInMillis() - System.currentTimeMillis();
        if (diff > Math.max(1, st.remindLead) * 60000L || diff < -5 * 60000L) return;
        String key = "popup_" + n.c.name + "_" + n.start.getTimeInMillis() / 60000;
        android.content.SharedPreferences sp = getSharedPreferences("kebiao_popup", MODE_PRIVATE);
        if (sp.getBoolean(key, false)) return;
        sp.edit().putBoolean(key, true).apply();

        StringBuilder msg = new StringBuilder();
        msg.append("上课时间  ").append(String.format(Locale.US, "%02d:%02d",
                n.start.get(Calendar.HOUR_OF_DAY), n.start.get(Calendar.MINUTE)));
        msg.append("\n节次  第 ").append(n.c.start).append("-").append(n.c.end).append(" 节");
        if (n.c.room != null && n.c.room.length() > 0) msg.append("\n楼号教室  ").append(n.c.room);
        if (n.c.teacher != null && n.c.teacher.length() > 0) msg.append("\n教师  ").append(n.c.teacher);
        new AlertDialog.Builder(this)
                .setTitle("快到上课时间了 · " + n.c.name)
                .setMessage(msg.toString())
                .setPositiveButton("知道了", null)
                .setNegativeButton("看课表", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { showTab(1); }
                }).show();
    }

    /** 显示与外观：所有显示类设置集中在一个清单里 */
    private void showDisplayMenu() {
        final String[] items = new String[]{
                "显示周末：" + (st.showWeekend ? "已显示" : "已隐藏"),
                "显示非本周课程：" + (st.showOtherWeek
                        ? "已显示（半透明，仅在开课区间内）" : "已隐藏"),
                "非本周课程透明度：" + st.otherWeekAlpha + "%",
                "课表背景：" + (st.bgPath.length() > 0 ? "自定义照片" : "默认（纯白）"),
                "背景淡化程度：" + st.bgDim + "%",
                "空视图图片：" + (st.emptyImg.length() > 0 ? "已设置" : "未设置")
        };
        new AlertDialog.Builder(this).setTitle("显示与外观")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == 0) {
                            st.showWeekend = !st.showWeekend;
                            st.save();
                            showTab(2);
                            showDisplayMenu();
                        } else if (i == 1) {
                            st.showOtherWeek = !st.showOtherWeek;
                            st.save();
                            showTab(2);
                            showDisplayMenu();
                        } else if (i == 2) pickOtherAlpha();
                        else if (i == 3) bgMenu();
                        else if (i == 4) pickBgDim();
                        else emptyImgMenu();
                    }
                }).show();
    }

    /** 提醒方式：提前分钟 + 响铃/震动/横幅（点一项立即切换，面板不关） */
    private void showRemindMenu() {
        final String[] items = new String[]{
                "提前提醒：" + st.remindLead + " 分钟",
                "提醒时响铃：" + (st.remindSound ? "开" : "关"),
                "提醒时震动：" + (st.remindVibrate ? "开" : "关"),
                "亮屏弹横幅：" + (st.remindHeadsUp ? "开" : "关")
        };
        new AlertDialog.Builder(this).setTitle("提醒方式")
                .setMessage("点一项就切换，改完点「完成」返回。若手机收不到提醒，去「测试与后台保护」里开自启动/省电白名单。")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == 0) { pickLead(); return; }
                        if (i == 1) st.remindSound = !st.remindSound;
                        else if (i == 2) st.remindVibrate = !st.remindVibrate;
                        else st.remindHeadsUp = !st.remindHeadsUp;
                        st.save();
                        Remind.schedule(MainActivity.this);
                        showTab(2);
                        showRemindMenu();
                    }
                })
                .setPositiveButton("完成", null)
                .show();
    }

    /** 自定义空视图图片：相册选图 / 清除 */
    private void emptyImgMenu() {
        new AlertDialog.Builder(this)
                .setTitle("自定义空视图图片")
                .setItems(new String[]{"从相册选择图片", "清除（恢复默认）"}, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == 0) pickEmptyImg();
                        else {
                            st.emptyImg = "";
                            st.save();
                            TimetableView.clearBgCache();
                            toast("已清除空视图图片");
                            showTab(tab);
                        }
                    }
                }).show();
    }

    private void pickEmptyImg() {
        try {
            Intent it = new Intent(Intent.ACTION_GET_CONTENT);
            it.setType("image/*");
            it.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(it, "选择没课时显示的图片"), REQ_EMPTY);
        } catch (Exception e) {
            toast("打不开相册：" + e.getMessage());
        }
    }

    private void applyEmptyImg(Uri uri) {
        try {
            java.io.InputStream in = getContentResolver().openInputStream(uri);
            java.io.File dir = new java.io.File(getFilesDir(), "bg");
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, "empty.jpg");
            java.io.OutputStream os = new java.io.FileOutputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            in.close();
            os.close();
            st.emptyImg = f.getAbsolutePath();
            st.save();
            TimetableView.clearBgCache();
            toast("空视图图片已设置");
            showTab(tab);
        } catch (Exception e) {
            toast("设置失败：" + e.getMessage());
        }
    }

    private void widgetStyleMenu() {
        final String[] names = new String[]{"白底（默认）", "自定义图片", "磨砂半透"};
        new AlertDialog.Builder(this).setTitle("小组件样式")
                .setSingleChoiceItems(names, Math.max(0, Math.min(2, st.wStyle)),
                        new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        st.wStyle = i;
                        st.save();
                        WidgetProvider.refresh(MainActivity.this);
                        d.dismiss();
                        showTab(2);
                        if (i == WidgetSkin.STYLE_PHOTO && (st.wBg == null || st.wBg.length() == 0)) widgetPicMenu();
                    }
                }).show();
    }

    private void widgetPicMenu() {
        new AlertDialog.Builder(this)
                .setTitle("小组件背景图片")
                .setItems(new String[]{"从相册选择图片", "清除（恢复白底）"}, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == 0) pickWidgetBg();
                        else {
                            st.wBg = "";
                            st.wStyle = WidgetSkin.STYLE_WHITE;
                            st.save();
                            WidgetProvider.refresh(MainActivity.this);
                            showTab(2);
                            toast("已清除小组件图片");
                        }
                    }
                }).show();
    }

    private void pickWidgetBg() {
        try {
            Intent it = new Intent(Intent.ACTION_GET_CONTENT);
            it.setType("image/*");
            it.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(it, "选择小组件背景图"), REQ_WBG);
        } catch (Exception e) {
            toast("打不开相册：" + e.getMessage());
        }
    }

    private void widgetDim() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(8));
        final TextView val = tv(st.wDim + "%", 15, INK, true);
        box.addView(val);
        TextView hint = tv("数值越大，图片越淡、课表字越清楚；0% 为原图", 11.5f, SUB, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        hlp.topMargin = dp(4);
        box.addView(hint, hlp);
        final android.widget.SeekBar sb = new android.widget.SeekBar(this);
        sb.setMax(90);
        sb.setProgress(Math.max(0, Math.min(90, st.wDim)));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = dp(12);
        box.addView(sb, slp);
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s, int p2, boolean fromUser) { val.setText(p2 + "%"); }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) {}
        });
        new AlertDialog.Builder(this).setTitle("小组件图片淡化").setView(box)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        st.wDim = sb.getProgress();
                        st.save();
                        WidgetProvider.refresh(MainActivity.this);
                        showTab(2);
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    private void applyWidgetBg(Uri uri) {
        try {
            java.io.InputStream in = getContentResolver().openInputStream(uri);
            java.io.File dir = new java.io.File(getFilesDir(), "bg");
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, "wbg.jpg");
            java.io.OutputStream os = new java.io.FileOutputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            in.close();
            os.close();
            st.wBg = f.getAbsolutePath();
            st.wStyle = WidgetSkin.STYLE_PHOTO;
            st.save();
            WidgetProvider.refresh(this);
            toast("小组件图片已设置");
            showTab(2);
        } catch (Exception e) {
            toast("设置失败：" + e.getMessage());
        }
    }

    /** 小组件权限说明：很多系统要先允许“桌面快捷方式/悬浮窗”才能添加组件 */
    private void widgetPermHint() {
        new AlertDialog.Builder(this)
                .setTitle("添加小组件需要先授权")
                .setMessage("不同系统名字不一样，找到下面这些并全部允许：\n\n"
                        + "· 小米/HyperOS：设置 → 应用设置 → 应用管理 → 小课表 → 权限管理 → 桌面快捷方式（部分版本叫「创建桌面快捷方式」）\n"
                        + "· 同时建议打开：显示在其他应用上层、自启动、后台弹出界面\n"
                        + "· 华为/荣耀：应用 → 权限 → 创建桌面快捷方式\n"
                        + "· OPPO/vivo：权限管理 → 桌面快捷方式 / 悬浮窗\n\n"
                        + "授权后回到桌面长按空白处 → 小组件 → 搜索「小课表」即可。")
                .setPositiveButton("打开应用设置", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.parse("package:" + getPackageName())));
                        } catch (Throwable e) {
                            toast("请手动到系统设置 → 应用 → 小课表");
                        }
                    }
                })
                .setNegativeButton("知道了", null)
                .show();
    }

    /** 小组件预览 + 添加：先预览，再一键添加；不支持时给可照做的步骤 */
    private void widgetPreview() {
        final boolean day = st.widgetMode == 1;
        final String name = day ? "日视图" : "周视图";
        int dw = getResources().getDisplayMetrics().widthPixels;
        int pw = Math.max(360, (int) (dw * 0.86f));
        int ph = day ? (int) (pw * 0.44f) : (int) (pw * 0.98f);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(6));
        try {
            android.graphics.Bitmap bmp = day ? WidgetDraw.day(this, st, pw, ph)
                    : WidgetDraw.week(this, st, pw, ph, st.currentWeek());
            if (bmp != null) {
                android.widget.ImageView iv = new android.widget.ImageView(this);
                iv.setImageBitmap(bmp);
                iv.setAdjustViewBounds(true);
                iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(MATCH, WRAP);
                ilp.bottomMargin = dp(10);
                box.addView(iv, ilp);
            }
        } catch (Throwable ignored) {}
        TextView tip = tv("上面是组件当前的「" + name + "」样子，边框：" + WidgetDraw.borderName(st.wBorder) + "。\n\n"
                + "重要：添加小组件需要应用有「桌面快捷方式」权限。小米/HyperOS 请到 设置 → 应用 → 小课表 → 权限管理，"
                + "把「桌面快捷方式」和「显示在其他应用上层」都允许，再回来点下面的按钮。\n\n"
                + widgetSelfCheck(), 12f, SUB, false);
        tip.setLineSpacing(dp(2), 1f);
        box.addView(tip);
        new AlertDialog.Builder(this)
                .setTitle("桌面组件 · 小课表")
                .setView(box)
                .setPositiveButton("添加到桌面", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { pinWidget(); }
                })
                .setNeutralButton("手动添加方法", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { manualPinHint(); }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    /** 系统到底认没认出本应用的小组件，用于判断是注册问题还是桌面面板问题 */
    private String widgetSelfCheck() {
        StringBuilder sb = new StringBuilder("系统识别到：");
        try {
            java.util.List<android.appwidget.AppWidgetProviderInfo> list =
                    android.appwidget.AppWidgetManager.getInstance(this).getInstalledProviders();
            int n = 0;
            java.util.List<String> names = new java.util.ArrayList<String>();
            for (int i = 0; i < list.size(); i++) {
                android.appwidget.AppWidgetProviderInfo pi = list.get(i);
                if (pi == null || pi.provider == null) continue;
                if (!getPackageName().equals(pi.provider.getPackageName())) continue;
                n++;
                if (pi.label != null) names.add(String.valueOf(pi.label));
            }
            sb.append(n).append(" 个本应用小组件");
            if (n > 0) {
                sb.append("（");
                for (int i = 0; i < names.size(); i++) {
                    if (i > 0) sb.append(" / ");
                    sb.append(names.get(i));
                }
                sb.append("）");
            } else {
                sb.append("，说明系统还没登记，把应用停掉重开或重启手机后再进来看看");
            }
        } catch (Throwable e) {
            sb.append("读取失败（").append(e.getClass().getSimpleName()).append("）");
        }
        return sb.toString();
    }

    private void pinWidget() {
        boolean asked = false;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                android.appwidget.AppWidgetManager mgr =
                        android.appwidget.AppWidgetManager.getInstance(this);
                android.content.ComponentName cn = new android.content.ComponentName(this, WidgetProvider.class);
                // 不塞预览 Bitmap：大图会让这次跨进程调用直接失败，桌面就什么都不弹
                mgr.requestPinAppWidget(cn, null, null);
                asked = true;
            }
        } catch (Throwable ignored) {}
        if (asked) toast("已请求添加，请在系统弹出的窗口里点「添加」");
        else manualPinHint();
    }

    private void manualPinHint() {
        new AlertDialog.Builder(this)
                .setTitle("手动添加小组件")
                .setMessage("1. 回到桌面，双指捏合或长按空白处；\n"
                        + "2. 点「添加小部件 / 小组件 / 微件」；\n"
                        + "3. 搜索「小课表」，把「小课表」拖到桌面空白处。\n\n"
                        + "小米/HyperOS：长按桌面 → 添加小部件 → 搜索「小课表」。\n"
                        + "若列表里没有，先到「添加小组件前的权限」里把桌面快捷方式权限打开。")
                .setPositiveButton("知道了", null)
                .show();
    }

    /** 组件内容：周视图 / 日视图 */
    private void widgetModeMenu() {
        final String[] names = new String[]{"周视图（整周课表）", "日视图（今天的课）"};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(4), 0, dp(4));
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            boolean on = st.widgetMode == i;
            TextView t = tv((on ? "● " : "○ ") + names[i], 15, on ? 0xFF2F6BF0 : INK, on);
            t.setPadding(dp(22), dp(14), dp(22), dp(14));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    st.widgetMode = idx;
                    st.save();
                    WidgetProvider.refresh(MainActivity.this);
                    showTab(2);
                }
            });
            box.addView(t);
        }
        new AlertDialog.Builder(this).setTitle("组件内容").setView(box)
                .setPositiveButton("完成", null).show();
    }

    /** 组件边框：软件自带的多款边框 */
    private void widgetBorderMenu() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(4), 0, dp(4));
        for (int i = 0; i < WidgetDraw.BORDER_NAMES.length; i++) {
            final int idx = i;
            boolean on = st.wBorder == i;
            TextView t = tv((on ? "● " : "○ ") + WidgetDraw.BORDER_NAMES[i], 15, on ? 0xFF2F6BF0 : INK, on);
            t.setPadding(dp(22), dp(13), dp(22), dp(13));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    st.wBorder = idx;
                    st.save();
                    WidgetProvider.refresh(MainActivity.this);
                    showTab(2);
                }
            });
            box.addView(t);
        }
        new AlertDialog.Builder(this).setTitle("组件边框").setView(box)
                .setPositiveButton("完成", null).show();
    }

    /** 提醒方式一句话摘要 */
    private String remindSummary() {
        return "提前 " + st.remindLead + " 分钟 · 响铃" + (st.remindSound ? "开" : "关")
                + " · 震动" + (st.remindVibrate ? "开" : "关")
                + " · 横幅" + (st.remindHeadsUp ? "开" : "关");
    }

    /** 测试提醒 + 后台保护 */
    private void remindMoreMenu() {
        new AlertDialog.Builder(this)
                .setTitle("测试与后台保护")
                .setItems(new String[]{"试一下提醒效果", "去系统设置做后台保护", "通知权限状态"},
                        new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == 0) testRemind();
                        else if (i == 1) openAppSettings();
                        else toast(Remind.canNotify(MainActivity.this) ? "通知权限：已允许" : "通知权限：未允许，去系统里打开");
                    }
                }).show();
    }

    /** 手动指定当前第几周 */
    private void pickCurrentWeek() {
        final android.widget.EditText e = new android.widget.EditText(this);
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        e.setText(String.valueOf(st.currentWeek()));
        e.setSelection(e.getText().length());
        e.setPadding(dp(18), dp(10), dp(18), dp(10));
        new AlertDialog.Builder(this)
                .setTitle("当前是第几周")
                .setMessage("用于把“今天”对齐到课表的对应周次，输入 1-" + st.totalWeeks + "。")
                .setView(e)
                .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        int n;
                        try { n = Integer.parseInt(e.getText().toString().trim()); }
                        catch (Exception ex) { toast("请输入数字"); return; }
                        st.setCurrentWeek(n);
                        week = st.currentWeek();
                        toast("已设为第 " + week + " 周");
                        showTab(2);
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    /** 生成分享码给同学 */
    private void shareCode() {
        if (st.courses.isEmpty()) { toast("课表还是空的，先导入课程"); return; }
        final String code = ShareCode.encode(st);
        if (code == null) { toast("生成分享码失败"); return; }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(6), dp(18), dp(4));
        TextView tip = tv("把下面这段分享码发给同学，他在「导入 → 输入分享码导入」里粘贴即可得到同一张课表。",
                11.5f, SUB, false);
        tip.setLineSpacing(dp(2), 1f);
        box.addView(tip);
        final TextView tvCode = tv(code, 10, 0xFF3A4553, false);
        tvCode.setTextIsSelectable(true);
        tvCode.setBackground(Ui.round(0xFFF5F7FB, dp(8)));
        tvCode.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, dp(150));
        clp.topMargin = dp(10);
        box.addView(tvCode, clp);

        new AlertDialog.Builder(this)
                .setTitle("分享码（" + st.courses.size() + " 门课）")
                .setView(box)
                .setPositiveButton("复制", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(ClipData.newPlainText("课表分享码", code));
                        toast("分享码已复制");
                    }
                })
                .setNegativeButton("发送给朋友", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            Intent it = new Intent(Intent.ACTION_SEND);
                            it.setType("text/plain");
                            it.putExtra(Intent.EXTRA_SUBJECT, "我的课表分享码");
                            it.putExtra(Intent.EXTRA_TEXT, "课表分享码（在课表 App 里选「导入 → 输入分享码导入」粘贴即可）：\n" + code);
                            startActivity(Intent.createChooser(it, "发送分享码"));
                        } catch (Exception e) {
                            toast("没有可用的分享应用");
                        }
                    }
                })
                .setNeutralButton("关闭", null)
                .show();
    }

    /** 粘贴分享码导入 */
    private void codeImport() {
        final android.widget.EditText e = new android.widget.EditText(this);
        e.setHint("粘贴 KB1: 开头的分享码");
        e.setMinLines(5);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setTextSize(11);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setBackground(Ui.roundStroke(0xFFF7F9FC, dp(8), Math.max(1, dp(1)), 0xFFE7ECF3));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(8), dp(18), dp(4));
        box.addView(e, new LinearLayout.LayoutParams(MATCH, dp(150)));
        new AlertDialog.Builder(this)
                .setTitle("输入分享码导入")
                .setView(box)
                .setPositiveButton("导入", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        ShareCode.Pack p = ShareCode.decode(e.getText().toString());
                        if (p == null) { toast("分享码不正确，检查有没有复制完整"); return; }
                        if (p.totalWeeks > st.totalWeeks) st.totalWeeks = p.totalWeeks;
                        if (p.periodsPerDay > st.periodsPerDay) st.periodsPerDay = p.periodsPerDay;
                        st.save();
                        confirmImport(p.courses, "分享码");
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    /** 数据管理：所有导出/备份/恢复集中在这一个入口 */
    private void showDataMenu() {
        new AlertDialog.Builder(this)
                .setTitle("数据管理")
                .setItems(new String[]{
                        "导出课表图片（分享）",
                        "导出 .ics（日历/其他课表软件）",
                        "导出备份文件",
                        "从备份文件恢复",
                        "备份（复制到剪贴板）",
                        "从剪贴板恢复",
                        "载入示例课表",
                        "清空所有课程"
                }, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == 0) shareImage();
                        else if (i == 1) exportIcs();
                        else if (i == 2) backupOut();
                        else if (i == 3) backupIn();
                        else if (i == 4) {
                            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                            cm.setPrimaryClip(ClipData.newPlainText("课表备份", st.exportJson()));
                            toast("已复制，粘贴到备忘录即可保存");
                        } else if (i == 5) restore();
                        else if (i == 6) {
                            st.loadDemo();
                            week = st.currentWeek();
                            toast("已载入示例课表");
                            showTab(tab);
                        } else confirmClear();
                    }
                }).show();
    }

    /** 课表背景：从相册选图 / 清除 */
    private void bgMenu() {
        new AlertDialog.Builder(this)
                .setTitle("课表背景")
                .setItems(new String[]{"从相册选择照片", "恢复默认（纯白背景）"}, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == 0) pickBg();
                        else {
                            st.bgPath = "";
                            st.save();
                            TimetableView.clearBgCache();
                            toast("已恢复纯白背景");
                            showTab(2);
                        }
                    }
                }).show();
    }

    private void pickBg() {
        try {
            Intent it = new Intent(Intent.ACTION_GET_CONTENT);
            it.setType("image/*");
            it.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(it, "选择背景照片"), REQ_BG);
        } catch (Exception e) {
            toast("打不开相册：" + e.getMessage());
        }
    }

    /** 背景淡化程度：越大越淡，字越清楚 */
    private void pickBgDim() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(8));
        final TextView val = tv(st.bgDim + "%", 15, INK, true);
        box.addView(val);
        TextView hint = tv("越大越淡、字越清楚；0% 为原图", 11.5f, SUB, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        hlp.topMargin = dp(4);
        box.addView(hint, hlp);
        final android.widget.SeekBar sb = new android.widget.SeekBar(this);
        sb.setMax(90);
        sb.setProgress(Math.max(0, Math.min(90, st.bgDim)));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = dp(12);
        box.addView(sb, slp);
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s, int p2, boolean fromUser) { val.setText(p2 + "%"); }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) {}
        });
        new AlertDialog.Builder(this).setTitle("背景淡化程度").setView(box)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        st.bgDim = sb.getProgress();
                        st.save();
                        showTab(2);
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    /** 把选中的相册照片复制到应用私有目录，避免之后权限失效 */
    private void applyBg(Uri uri) {
        try {
            java.io.InputStream in = getContentResolver().openInputStream(uri);
            java.io.File dir = new java.io.File(getFilesDir(), "bg");
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, "bg.jpg");
            java.io.OutputStream os = new java.io.FileOutputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            in.close();
            os.close();
            st.bgPath = f.getAbsolutePath();
            st.save();
            TimetableView.clearBgCache();
            toast("背景已更换");
            showTab(2);
        } catch (Exception e) {
            toast("设置背景失败：" + e.getMessage());
        }
    }

    /** 拖动条设置“非本周课程”的透明度 */
    private void pickOtherAlpha() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(8));

        final TextView val = tv(st.otherWeekAlpha + "%", 15, INK, true);
        box.addView(val);
        TextView hint = tv("数值越小越淡；只影响非本周的课", 11.5f, SUB, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        hlp.topMargin = dp(4);
        box.addView(hint, hlp);

        final android.widget.SeekBar sb = new android.widget.SeekBar(this);
        sb.setMax(85);
        sb.setProgress(Math.max(0, Math.min(85, st.otherWeekAlpha - 5)));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = dp(12);
        box.addView(sb, slp);
        sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar s, int p, boolean fromUser) {
                val.setText((p + 5) + "%");
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar s) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar s) {}
        });

        new android.app.AlertDialog.Builder(this)
                .setTitle("非本周课程透明度")
                .setView(box)
                .setPositiveButton("保存", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        st.otherWeekAlpha = sb.getProgress() + 5;
                        st.save();
                        showTab(2);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /* ================= 课程详情 / 编辑 ================= */

    @Override
    public void onTap(Store.Course c, boolean active) {
        showCourse(c, active);
    }

    private void showCourse(final Store.Course c, boolean active) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(6), dp(20), dp(2));

        box.addView(tv(c.name, 19, INK, true));

        TextView meta = tv("周" + Store.WD[c.day - 1] + " 第 " + c.start + "-" + c.end + " 节 · "
                + Store.weeksLabel(c.weekSpec), 12.5f, SUB, false);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        mlp.topMargin = dp(6);
        box.addView(meta, mlp);

        if (c.room != null && c.room.length() > 0) box.addView(infoRow("地点", c.room));
        if (c.teacher != null && c.teacher.length() > 0) box.addView(infoRow("教师", c.teacher));
        String t1 = st.timeStart[Math.min(15, Math.max(0, c.start - 1))];
        String t2 = st.timeEnd[Math.min(15, Math.max(0, c.end - 1))];
        if (t1 != null && t1.length() > 0) box.addView(infoRow("时间", t1 + " - " + t2));
        if (c.note != null && c.note.length() > 0) box.addView(infoRow("备注", c.note));
        if (!active) box.addView(infoRow("提示", "本周不上这门课"));

        new AlertDialog.Builder(this)
                .setView(box)
                .setPositiveButton("编辑", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) { editCourse(c); }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private View infoRow(String k, String v) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, dp(9), 0, 0);

        TextView kl = tv(k, 12.5f, SUB, false);
        kl.setLayoutParams(new LinearLayout.LayoutParams(dp(44), WRAP));
        r.addView(kl);
        r.addView(tv(v, 13.5f, 0xFF2A3240, false), new LinearLayout.LayoutParams(0, WRAP, 1f));
        return r;
    }

    private void editCourse(final Store.Course src) {
        final Store.Course c = src == null ? new Store.Course("", 1, 1, 2, "1-16") : src.copy();
        final int idx = src == null ? -1 : st.courses.indexOf(src);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(6), dp(18), dp(2));

        final EditText name = input("课程名称", c.name);
        final EditText teacher = input("任课教师（可空）", c.teacher);
        final EditText room = input("上课地点（可空）", c.room);
        final EditText weeks = input("周次，如 1-16 / 1-8,10-16 / 1-16双", c.weekSpec);
        final EditText note = input("备注（可空）", c.note);
        box.addView(name);
        box.addView(teacher);
        box.addView(room);
        box.addView(weeks);

        LinearLayout r1 = Ui.row(this);
        r1.setPadding(0, dp(4), 0, dp(4));
        r1.addView(tv("星期", 13, 0xFF5B6676, false), new LinearLayout.LayoutParams(0, WRAP, 1f));
        final Spinner spDay = spinner(new String[]{"周一", "周二", "周三", "周四", "周五", "周六", "周日"}, c.day - 1);
        r1.addView(spDay, new LinearLayout.LayoutParams(dp(112), dp(40)));
        box.addView(r1);

        String[] ps = new String[st.periodsPerDay];
        for (int i = 0; i < ps.length; i++) ps[i] = "第 " + (i + 1) + " 节";
        LinearLayout r2 = Ui.row(this);
        r2.setPadding(0, dp(4), 0, dp(4));
        r2.addView(tv("节次", 13, 0xFF5B6676, false), new LinearLayout.LayoutParams(0, WRAP, 1f));
        final Spinner spStart = spinner(ps, c.start - 1);
        r2.addView(spStart, new LinearLayout.LayoutParams(dp(82), dp(40)));
        r2.addView(tv("—", 12, SUB, false), new LinearLayout.LayoutParams(dp(18), WRAP));
        final Spinner spEnd = spinner(ps, c.end - 1);
        r2.addView(spEnd, new LinearLayout.LayoutParams(dp(82), dp(40)));
        box.addView(r2);

        TextView ct = tv("颜色", 13, 0xFF5B6676, false);
        LinearLayout.LayoutParams ctlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        ctlp.topMargin = dp(8);
        box.addView(ct, ctlp);

        final String[] picked = {c.color == null ? Store.PALETTE[0] : c.color};
        final LinearLayout colors = Ui.row(this);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(WRAP, WRAP);
        colLp.topMargin = dp(6);
        colors.setLayoutParams(colLp);
        for (int i = 0; i < Store.PALETTE.length; i++) {
            final String hex = Store.PALETTE[i];
            View v = new View(this);
            GradientDrawable g = Ui.round(Store.colorOf(hex, BLUE), dp(9));
            if (hex.equals(picked[0])) g.setStroke(dp(2), 0xFF1B2230);
            v.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(23), dp(23));
            lp.rightMargin = dp(7);
            v.setLayoutParams(lp);
            v.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) {
                    picked[0] = hex;
                    for (int k = 0; k < colors.getChildCount() && k < Store.PALETTE.length; k++) {
                        GradientDrawable gg = Ui.round(Store.colorOf(Store.PALETTE[k], BLUE), dp(9));
                        if (Store.PALETTE[k].equals(hex)) gg.setStroke(dp(2), 0xFF1B2230);
                        colors.getChildAt(k).setBackground(gg);
                    }
                }
            });
            colors.addView(v);
        }
        box.addView(colors);

        TextView nt = tv("备注", 13, 0xFF5B6676, false);
        LinearLayout.LayoutParams ntlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        ntlp.topMargin = dp(10);
        box.addView(nt, ntlp);
        box.addView(note);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(src == null ? "添加课程" : "编辑课程")
                .setView(sv)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .create();
        if (src != null) {
            d.setButton(DialogInterface.BUTTON_NEUTRAL, "删除", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface dlg, int w) {
                    if (idx >= 0) st.courses.remove(idx);
                    st.save();
                    toast("已删除");
                    showTab(tab);
                }
            });
        }
        d.show();
        d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String nm = name.getText().toString().trim();
                if (nm.length() == 0) { toast("请填写课程名称"); return; }
                c.name = nm;
                c.teacher = teacher.getText().toString().trim();
                c.room = room.getText().toString().trim();
                String wk = weeks.getText().toString().trim();
                c.weekSpec = wk.length() == 0 ? "1-16" : wk;
                c.note = note.getText().toString().trim();
                c.day = spDay.getSelectedItemPosition() + 1;
                c.start = spStart.getSelectedItemPosition() + 1;
                c.end = Math.max(c.start, spEnd.getSelectedItemPosition() + 1);
                c.color = picked[0];
                if (idx >= 0) st.courses.set(idx, c);
                else st.courses.add(c);
                st.save();
                showTab(tab);
            }
        });
    }

    private EditText input(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setTextSize(14);
        e.setTextColor(INK);
        e.setHintTextColor(0xFFB6BECB);
        e.setSingleLine(true);
        e.setBackground(Ui.roundStroke(0xFFF7F9FC, dp(10), Math.max(1, dp(1)), 0xFFE7ECF3));
        e.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(3);
        lp.bottomMargin = dp(3);
        e.setLayoutParams(lp);
        return e;
    }

    private Spinner spinner(String[] items, int idx) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, items);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(ad);
        s.setSelection(Math.max(0, Math.min(items.length - 1, idx)));
        return s;
    }

    /* ================= 学期设置 ================= */

    private void editTerm() {
        final EditText e = input("如 2026-2027 学年第一学期", st.term);
        new AlertDialog.Builder(this).setTitle("学期名称").setView(wrapBox(e))
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        st.term = e.getText().toString().trim();
                        st.save();
                        showTab(2);
                    }
                }).setNegativeButton("取消", null).show();
    }

    private View wrapBox(View v) {
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(18), dp(12), dp(18), dp(2));
        box.addView(v);
        return box;
    }

    /** 把当前正在看的第 N 周当成第 1 周，反推开学日期（导入后周次对不上时手动纠正） */
    private void setThisWeekAsFirst() {
        Calendar monday = st.dateOf(week, 1);
        st.startDate = Store.fmt(monday);
        st.firstWeekOdd = (week % 2 == 1);
        st.save();
        toast("已把原第 " + week + " 周设为第 1 周（" + st.startDate + "）");
        week = 1;
        updateHeader();
        if (tab == 1 && grid != null) grid.setWeek(1);
        else showTab(1);
    }

    private void pickStart() {
        Calendar cur = st.week1Monday();
        DatePickerDialog dpd = new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override public void onDateSet(DatePicker view, int y, int m, int d) {
                Calendar c = Calendar.getInstance();
                c.set(y, m, d, 0, 0, 0);
                c.set(Calendar.MILLISECOND, 0);
                int shift = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;
                c.add(Calendar.DAY_OF_MONTH, -shift);
                st.startDate = Store.fmt(c);
                st.save();
                week = st.currentWeek();
                toast("开学日设为 " + st.startDate + "（周一）");
                showTab(2);
            }
        }, cur.get(Calendar.YEAR), cur.get(Calendar.MONTH), cur.get(Calendar.DAY_OF_MONTH));
        dpd.setTitle("选择第 1 周的周一");
        dpd.show();
    }

    /** which: 0=总周数 1=每天节数 */
    private void editNumber(String title, final int min, final int max, int cur, final int which) {
        final EditText e = input("", String.valueOf(cur));
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        new AlertDialog.Builder(this).setTitle(title).setView(wrapBox(e))
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        int n;
                        try { n = Integer.parseInt(e.getText().toString().trim()); }
                        catch (Exception ex) { toast("请输入数字"); return; }
                        n = Math.max(min, Math.min(max, n));
                        if (which == 0) st.totalWeeks = n;
                        else st.periodsPerDay = n;
                        st.save();
                        week = Math.max(1, Math.min(st.totalWeeks, week));
                        showTab(2);
                    }
                }).setNegativeButton("取消", null).show();
    }

    private void editTimes() {
        final int N = st.periodsPerDay;
        // 基线：打开对话框时的作息，用来判断“原本的间隔”（午休、大课间原样保留）
        final String[] baseStart = new String[N];
        final String[] baseEnd = new String[N];
        for (int i = 0; i < N; i++) {
            baseStart[i] = st.timeStart[i];
            baseEnd[i] = st.timeEnd[i];
        }

        final LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(4));

        TextView hint = tv("改任意一节的时间，后面的节次会自动顺延：一节课 " + Store.CLASS_MIN
                + " 分钟、课间 " + Store.BREAK_MIN + " 分钟；午休这类大间隔保持不变。", 11.5f, SUB, false);
        hint.setPadding(dp(16), dp(10), dp(16), dp(2));
        box.addView(hint);

        final ArrayList<EditText> starts = new ArrayList<EditText>();
        final ArrayList<EditText> ends = new ArrayList<EditText>();
        final boolean[] sync = {false};

        for (int i = 0; i < N; i++) {
            LinearLayout r = Ui.row(this);
            r.setPadding(0, dp(3), 0, dp(3));
            TextView lbl = tv("第 " + (i + 1) + " 节", 12.5f, 0xFF5B6676, false);
            lbl.setLayoutParams(new LinearLayout.LayoutParams(dp(48), WRAP));
            r.addView(lbl);

            EditText a = timeInput(st.timeStart[i]);
            EditText b = timeInput(st.timeEnd[i]);
            r.addView(a, new LinearLayout.LayoutParams(0, dp(38), 1f));
            r.addView(tv("—", 12, SUB, false), new LinearLayout.LayoutParams(dp(16), WRAP));
            r.addView(b, new LinearLayout.LayoutParams(0, dp(38), 1f));
            starts.add(a);
            ends.add(b);
            box.addView(r);
        }
        for (int i = 0; i < N; i++) {
            watchTime(starts, ends, i, true, baseStart, baseEnd, sync);
            watchTime(starts, ends, i, false, baseStart, baseEnd, sync);
        }

        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        new AlertDialog.Builder(this).setTitle("上课时间（HH:mm）").setView(sv)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        for (int k = 0; k < starts.size(); k++) {
                            st.timeStart[k] = starts.get(k).getText().toString().trim();
                            st.timeEnd[k] = ends.get(k).getText().toString().trim();
                        }
                        st.save();
                        Remind.schedule(MainActivity.this);
                        showTab(2);
                    }
                })
                .setNeutralButton("按 45+10 重排", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        // 以当前第 1 节的开始时间为准，全天按 45 分钟一节重排（大间隔照旧保留）
                        String[] cs = new String[N];
                        String[] ce = new String[N];
                        for (int k = 0; k < N; k++) {
                            cs[k] = starts.get(k).getText().toString();
                            ce[k] = ends.get(k).getText().toString();
                        }
                        int first = Store.hmToMin(cs[0]);
                        if (first < 0) {
                            toast("第 1 节的开始时间填得不对，先填成 08:00 这样");
                            return;
                        }
                        cs[0] = Store.minToHm(first);
                        ce[0] = Store.minToHm(Math.min(first + Store.CLASS_MIN, 24 * 60 - 1));
                        Store.cascadeAfter(cs, ce, N, 0, baseStart, baseEnd);
                        for (int k = 0; k < N; k++) {
                            starts.get(k).setText(cs[k]);
                            ends.get(k).setText(ce[k]);
                        }
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    /** 改一节的时间，下面各节跟着顺延（上课 45 分钟 + 课间 10 分钟） */
    private void watchTime(final ArrayList<EditText> starts, final ArrayList<EditText> ends,
                           final int i, final boolean isStart,
                           final String[] baseStart, final String[] baseEnd, final boolean[] sync) {
        (isStart ? starts.get(i) : ends.get(i)).addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (sync[0]) return;
                int m = Store.hmToMin(s.toString());
                if (m < 0) return;          // 还没输完，等下一个字符
                sync[0] = true;
                try {
                    if (isStart) {          // 改开始时间：本节结束 = 开始 + 45
                        int e = Math.min(m + Store.CLASS_MIN, 24 * 60 - 1);
                        ends.get(i).setText(Store.minToHm(e));
                    }
                    int n = starts.size();
                    String[] cs = new String[n];
                    String[] ce = new String[n];
                    for (int k = 0; k < n; k++) {
                        cs[k] = starts.get(k).getText().toString();
                        ce[k] = ends.get(k).getText().toString();
                    }
                    Store.cascadeAfter(cs, ce, n, i, baseStart, baseEnd);
                    for (int k = i + 1; k < n; k++) {
                        if (!cs[k].equals(starts.get(k).getText().toString()))
                            starts.get(k).setText(cs[k]);
                        if (!ce[k].equals(ends.get(k).getText().toString()))
                            ends.get(k).setText(ce[k]);
                    }
                } finally {
                    sync[0] = false;
                }
            }
        });
    }

    private EditText timeInput(String v) {
        EditText e = new EditText(this);
        e.setText(v == null ? "" : v);
        e.setTextSize(13);
        e.setGravity(Gravity.CENTER);
        e.setSingleLine(true);
        e.setBackground(Ui.roundStroke(0xFFF7F9FC, dp(8), Math.max(1, dp(1)), 0xFFE7ECF3));
        e.setPadding(dp(4), 0, dp(4), 0);
        return e;
    }

    /* ================= 导入 ================= */

    private void showImportMenu() {
        new AlertDialog.Builder(this)
                .setTitle("导入课表")
                .setItems(new String[]{
                        "登录教务系统导入（推荐）",
                        "从 HTML 文件导入（网页源码）",
                        "从 PDF 文件导入",
                        "粘贴文本导入",
                        "输入分享码导入（同学发来的）",
                        "从 .ics 文件导入",
                        "从备份文件恢复",
                        "从剪贴板恢复",
                        "手动添加一门课"
                }, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == 0) startActivityForResult(new Intent(MainActivity.this, JwActivity.class), REQ_JW);
                        else if (i == 1) openHtml();
                        else if (i == 2) openPdf();
                        else if (i == 3) textImport();
                        else if (i == 4) codeImport();
                        else if (i == 5) importIcs();
                        else if (i == 6) backupIn();
                        else if (i == 7) restore();
                        else editCourse(null);
                    }
                }).show();
    }

    /* ---------- HTML（网页源码）导入 ---------- */

    private void openHtml() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("*/*");
        it.putExtra(Intent.EXTRA_MIME_TYPES,
                new String[]{"text/html", "application/xhtml+xml", "text/plain", "*/*"});
        try {
            startActivityForResult(it, REQ_HTML);
        } catch (Exception e) {
            toast("没有可用的文件选择器");
        }
    }

    /** 读文件并按 BOM/meta/GBK 自动判断编码（教务导出的源码常见 GBK） */
    private String readText(Uri uri) throws Exception {
        java.io.InputStream in = getContentResolver().openInputStream(uri);
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n, total = 0;
        while ((n = in.read(buf)) > 0) {
            bo.write(buf, 0, n);
            total += n;
            if (total > 12 * 1024 * 1024) break;
        }
        in.close();
        byte[] b = bo.toByteArray();
        if (b.length > 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) {
            return new String(b, 3, b.length - 3, "UTF-8");
        }
        String utf8 = new String(b, "UTF-8");
        // 先看 meta charset
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("charset\\s*=\\s*[\"']?([\\w-]+)",
                        java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(utf8.substring(0, Math.min(3000, utf8.length())));
        if (m.find()) {
            String cs = m.group(1).toLowerCase();
            if (cs.contains("gb")) {
                try { return new String(b, "GBK"); } catch (Exception ignored) { }
            }
        }
        // UTF-8 解出替换符 → 大概率是 GBK
        if (utf8.indexOf('\uFFFD') >= 0) {
            try {
                String gbk = new String(b, "GBK");
                if (gbk.indexOf('\uFFFD') < 0) return gbk;
            } catch (Exception ignored) { }
        }
        return utf8;
    }

    private void importHtml(final Uri uri, final String from) {
        toast("正在解析 " + from + "…");
        new Thread(new Runnable() {
            @Override public void run() {
                String html = null, err = null;
                ArrayList<Store.Course> list = new ArrayList<Store.Course>();
                try {
                    html = readText(uri);
                    if (html != null && html.trim().startsWith("{")) {
                        final String raw = html;
                        runOnUiThread(new Runnable() {
                            @Override public void run() { askRestore(raw); }
                        });
                        return;
                    }
                    ArrayList<HtmlImporter.Item> its =
                            HtmlImporter.parseAll(html, HtmlImporter.toText(html));
                    if (its.isEmpty()) its = HtmlImporter.parseAll(html, html);
                    // 再走一遍“粘连文本”识别（CSS 挤行、字段无分隔的那种页面）
                    if (ListImporter.looksLikeList(HtmlImporter.toText(html))) {
                        its = ListImporter.parse(html, HtmlImporter.toText(html), st.periodsPerDay);
                    }
                    its = HtmlImporter.union(GluedImporter.parse(html, st.periodsPerDay), its);
                    Consistency.pending.addAll(GluedImporter.warnings);
                    Consistency.fix(its, HtmlImporter.toText(html));
                    for (int i = 0; i < its.size(); i++) {
                        HtmlImporter.Item it = its.get(i);
                        Store.Course c = new Store.Course(it.name, it.day,
                                Math.max(1, it.start), Math.max(it.start, it.end), it.weekSpec);
                        c.teacher = it.teacher == null ? "" : it.teacher;
                        c.room = it.room == null ? "" : it.room;
                        c.note = it.note == null ? "" : it.note;
                        list.add(c);
                    }
                    if (list.isEmpty()) {
                        list = PdfImporter.parsePlainText(
                                HtmlImporter.toText(html), st.periodsPerDay);
                    }
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final ArrayList<Store.Course> fl = list;
                final String ferr = err;
                final int fsize = html == null ? 0 : html.length();
                final String fhtml = html;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (fl.isEmpty()) {
                            String why = ImportQA.diagnose(fhtml, ferr);
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("没从文件里识别到课程")
                                    .setMessage("文件 " + fsize + " 字"
                                            + (ferr == null ? "" : "；读取异常：" + ferr)
                                            + "\n\n判断：" + why
                                            + "\n\n可以按顺序试：\n"
                                            + "① 课表表格内部右键 →「查看框架的源代码」→ 全选复制 → 存 UTF-8 的 .html\n"
                                            + "② 在教务系统点「输出PDF」，把 PDF 发到手机用本 App 打开\n"
                                            + "③ 直接在 App 的「教务导入」里登录后点 ② 导入本页课表")
                                    .setPositiveButton("知道了", null).show();
                            return;
                        }
                        confirmImport(fl, from);
                    }
                });
            }
        }).start();
    }

    /** 直接给一个 Uri 解析 PDF（供外部打开复用） */
    private void importPdfUri(final Uri uri) {
        toast("正在解析 PDF…");
        new Thread(new Runnable() {
            @Override public void run() {
                final PdfImporter.Result r = PdfImporter.parse(MainActivity.this, uri);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (r.error != null) { toast("解析失败：" + r.error); return; }
                        confirmImport(r.courses, "PDF");
                    }
                });
            }
        }).start();
    }

    /* ---------- 分享 / ICS ---------- */

    private void shareImage() {
        try {
            TimetableView v = new TimetableView(this);
            v.bind(st, week, null);
            int w = getResources().getDisplayMetrics().widthPixels;
            v.measure(android.view.View.MeasureSpec.makeMeasureSpec(w,
                            android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(0,
                            android.view.View.MeasureSpec.UNSPECIFIED));
            int h = Math.max(1, v.getMeasuredHeight());
            android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(
                    w, h, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(bm);
            c.drawColor(0xFFFFFFFF);
            v.drawShare(c);
            String uriStr = android.provider.MediaStore.Images.Media.insertImage(
                    getContentResolver(), bm, "课表_第" + week + "周", st.term);
            if (uriStr == null) { toast("生成图片失败"); return; }
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("image/png");
            send.putExtra(Intent.EXTRA_STREAM, Uri.parse(uriStr));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "分享课表图片"));
        } catch (Exception e) {
            toast("生成图片失败：" + e.getMessage());
        }
    }

    private void exportIcs() {
        Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("text/calendar");
        it.putExtra(Intent.EXTRA_TITLE, "课表_" + st.term + ".ics");
        try {
            startActivityForResult(it, REQ_ICS_OUT);
        } catch (Exception e) {
            toast("没有可用的文件保存器");
        }
    }

    private void importIcs() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("*/*");
        try {
            startActivityForResult(it, REQ_ICS_IN);
        } catch (Exception e) {
            toast("没有可用的文件选择器");
        }
    }

    private void backupOut() {
        Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("text/plain");
        it.putExtra(Intent.EXTRA_TITLE, "课表备份_" + st.term + ".json");
        try {
            startActivityForResult(it, REQ_BAK_OUT);
        } catch (Exception e) {
            toast("没有可用的文件保存器");
        }
    }

    private void backupIn() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("*/*");
        try {
            startActivityForResult(it, REQ_BAK_IN);
        } catch (Exception e) {
            toast("没有可用的文件选择器");
        }
    }

    private void askRestore(final String raw) {
        new AlertDialog.Builder(this).setTitle("这是课表备份文件")
                .setMessage("要用它覆盖当前课表吗？")
                .setPositiveButton("恢复", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (st.importJson(raw)) {
                            week = 1;
                            toast("恢复成功");
                            showTab(1);
                        } else toast("内容不是有效的备份");
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    private void openPdf() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("*/*");
        it.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf"});
        try {
            startActivityForResult(it, REQ_PDF);
        } catch (Exception e) {
            toast("没有可用的文件选择器");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_BG && res == RESULT_OK && data != null && data.getData() != null) {
            applyBg(data.getData());
            return;
        }
        if (req == REQ_WBG && res == RESULT_OK && data != null && data.getData() != null) {
            applyWidgetBg(data.getData());
            return;
        }
        if (req == REQ_EMPTY && res == RESULT_OK && data != null && data.getData() != null) {
            applyEmptyImg(data.getData());
            return;
        }
        if (req == REQ_HTML && res == RESULT_OK && data != null && data.getData() != null) {
            importHtml(data.getData(), "HTML 文件");
            return;
        }
        if (req == REQ_ICS_OUT && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                java.io.OutputStream os = getContentResolver().openOutputStream(data.getData());
                os.write(Ics.export(st).getBytes("UTF-8"));
                os.close();
                toast("已导出 .ics，可导入系统日历或其他课表 App");
            } catch (Exception e) {
                toast("导出失败：" + e.getMessage());
            }
            return;
        }
        if (req == REQ_ICS_IN && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                String txt = readText(data.getData());
                ArrayList<Store.Course> list = Ics.parse(txt, st);
                if (list.isEmpty()) { toast("这个 .ics 里没识别到课程"); return; }
                confirmImport(list, "ICS");
            } catch (Exception e) {
                toast("读取失败：" + e.getMessage());
            }
            return;
        }
        if (req == REQ_BAK_OUT && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                java.io.OutputStream os = getContentResolver().openOutputStream(data.getData());
                os.write(st.exportJson().getBytes("UTF-8"));
                os.close();
                toast("备份已保存");
            } catch (Exception e) {
                toast("保存失败：" + e.getMessage());
            }
            return;
        }
        if (req == REQ_BAK_IN && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                String raw = readText(data.getData());
                askRestore(raw);
            } catch (Exception e) {
                toast("读取失败：" + e.getMessage());
            }
            return;
        }
        if (req == REQ_JW && res == RESULT_OK && data != null) {
            String raw = data.getStringExtra("courses");
            if (raw == null || raw.length() == 0) return;
            ArrayList<Store.Course> list = new ArrayList<Store.Course>();
            try {
                org.json.JSONArray arr = new org.json.JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) list.add(Store.Course.from(arr.getJSONObject(i)));
            } catch (Exception e) {
                toast("导入数据有误");
                return;
            }
            confirmImport(list, "教务系统");
            return;
        }
        if (req == REQ_PDF && res == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            toast("正在解析 PDF…");
            new Thread(new Runnable() {
                @Override public void run() {
                    final PdfImporter.Result r = PdfImporter.parse(MainActivity.this, uri);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (r.error != null) { toast("解析失败：" + r.error); return; }
                            confirmImport(r.courses, "PDF");
                        }
                    });
                }
            }).start();
        }
    }

    private void textImport() {
        final EditText e = new EditText(this);
        e.setHint("把课表文字粘进来，例如：\n高等数学 周一 1-2节 1-16周 教三301 张伟");
        e.setTextSize(13);
        e.setMinLines(8);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setBackground(Ui.roundStroke(0xFFF7F9FC, dp(10), Math.max(1, dp(1)), 0xFFE7ECF3));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(16), dp(10), dp(16), dp(2));
        box.addView(e, new LinearLayout.LayoutParams(MATCH, WRAP));

        new AlertDialog.Builder(this).setTitle("粘贴文本导入").setView(box)
                .setPositiveButton("解析", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        String txt = e.getText().toString();
                        if (txt.trim().length() == 0) { toast("内容是空的"); return; }
                        // 先按课表版式识别（表格/分列/卡片式），都不行再按课程行识别
                        ArrayList<Store.Course> list = new ArrayList<Store.Course>();
                        ArrayList<HtmlImporter.Item> its =
                                HtmlImporter.parseAll(txt, txt, st.timeStart, st.timeEnd);
                        for (int k = 0; k < its.size(); k++) {
                            HtmlImporter.Item it = its.get(k);
                            Store.Course c = new Store.Course(it.name, it.day,
                                    Math.max(1, it.start), Math.max(it.start, it.end), it.weekSpec);
                            c.teacher = it.teacher == null ? "" : it.teacher;
                            c.room = it.room == null ? "" : it.room;
                            c.note = it.note == null ? "" : it.note;
                            list.add(c);
                        }
                        if (list.isEmpty()) list = PdfImporter.parsePlainText(txt, st.periodsPerDay);
                        confirmImport(list, "文本");
                    }
                }).setNegativeButton("取消", null).show();
    }

    public void confirmImport(final ArrayList<Store.Course> list, final String from) {
        if (list == null || list.isEmpty()) {
            toast("没识别到课程，可换个文件或稍后手动添加");
            return;
        }
        // ① 先体检：修掉越界节次、空周次、课名残留，并把问题攒起来给用户看
        final ImportQA.Report qa = new ImportQA.Report();
        if (!Consistency.pending.isEmpty()) {
            qa.warns.addAll(Consistency.pending);
            Consistency.pending.clear();
        }
        ImportQA.clean(list, st.periodsPerDay, qa);
        if (list.isEmpty()) {
            toast("识别结果是空的，换一种导入方式试试");
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            Store.Course c = list.get(i);
            if (c.name == null) c.name = "";
            c.color = Store.PALETTE[Math.abs(c.name.hashCode()) % Store.PALETTE.length];
            // 同一个格子挤了多门课（多半年周日/周末的实践课），颜色区分开
            for (int j = 0; j < i; j++) {
                Store.Course o = list.get(j);
                if (o.day == c.day && o.start == c.start && o.name.equals(c.name)) {
                    c.color = Store.PALETTE[(Math.abs(c.name.hashCode()) + 3) % Store.PALETTE.length];
                }
            }
        }

        final boolean[] checked = new boolean[list.size()];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(6), dp(16), dp(2));

        if (!qa.warns.isEmpty() || qa.fixed > 0) {
            TextView warn = tv("导入体检：自动修正 " + qa.fixed + " 处，另有 "
                    + qa.warns.size() + " 条提示", 11.5f, 0xFF9A6A00, true);
            warn.setBackground(Ui.round(0xFFFFF7E0, dp(8)));
            warn.setPadding(dp(10), dp(8), dp(10), dp(8));
            box.addView(warn);
            if (!qa.warns.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(6, qa.warns.size()); i++) {
                    sb.append("· ").append(qa.warns.get(i)).append('\n');
                }
                if (qa.warns.size() > 6) sb.append("· …共 ").append(qa.warns.size()).append(" 条\n");
                TextView detail = tv(sb.toString().trim(), 11, 0xFF7A5B00, false);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(MATCH, WRAP);
                dlp.topMargin = dp(2);
                dlp.bottomMargin = dp(6);
                box.addView(detail, dlp);
            }
        }

        for (int i = 0; i < list.size(); i++) {
            checked[i] = true;
            Store.Course c = list.get(i);
            CheckBox cb = new CheckBox(this);
            String meta = "周" + Store.WD[Math.max(0, Math.min(6, c.day - 1))] + " " + c.start + "-" + c.end + "节 · "
                    + Store.weeksLabel(c.weekSpec);
            if (c.room != null && c.room.length() > 0) meta += " · " + c.room;
            if (c.teacher != null && c.teacher.length() > 0) meta += " · " + c.teacher;
            cb.setText(c.name + "\n" + meta);
            cb.setTextSize(12);
            cb.setChecked(true);
            final int idx = i;
            cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                    checked[idx] = v;
                }
            });
            box.addView(cb);
        }

        final CheckBox clear = new CheckBox(this);
        clear.setText("导入前先清空现有课程");
        clear.setTextSize(12.5f);
        box.addView(clear);

        ScrollView sv = new ScrollView(this);
        sv.addView(box);

        new AlertDialog.Builder(this)
                .setTitle("识别到 " + list.size() + " 门课程 · 来自" + from)
                .setView(sv)
                .setPositiveButton("导入", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        ArrayList<Store.Course> pick = new ArrayList<Store.Course>();
                        for (int k = 0; k < list.size(); k++) {
                            if (checked[k]) pick.add(list.get(k));
                        }
                        // ② 先存一份“导入前快照”，出问题能一键还原
                        final String undo = st.exportJson();
                        getSharedPreferences("kebiao", MODE_PRIVATE).edit()
                                .putString("undo", undo).apply();
                        // ③ 合并导入：同名同节次的周次取并集，不再“当成重复丢掉”
                        ImportQA.Report r = ImportQA.mergeInto(st, pick,
                                clear.isChecked(), st.periodsPerDay);
                        week = 1;
                        String msg = "已导入 " + r.added + " 门";
                        if (r.merged > 0) msg += "，合并 " + r.merged + " 门";
                        if (r.dup > 0) msg += "，完全重复 " + r.dup + " 门";
                        toast(msg + "，已跳到第 1 周");
                        if (tab == 1 && grid != null) grid.setWeek(1);
                        else showTab(1);
                        if (!r.warns.isEmpty()) {
                            StringBuilder sb = new StringBuilder();
                            for (int k = 0; k < Math.min(5, r.warns.size()); k++) {
                                sb.append("· ").append(r.warns.get(k)).append('\n');
                            }
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("导入完成，有几处建议核对")
                                    .setMessage(sb.toString().trim()
                                            + "\n\n可在课表里长按课程修改；周次不对可用\n我的 → 学期 → 把当前显示的第 N 周设为第 1 周。")
                                    .setPositiveButton("知道了", null)
                                    .setNeutralButton("撤销这次导入", new DialogInterface.OnClickListener() {
                                        @Override public void onClick(DialogInterface d2, int i2) {
                                            st.importJson(undo);
                                            week = st.currentWeek();
                                            toast("已还原到导入前的课表");
                                            if (tab == 1 && grid != null) { grid.bind(st, week, MainActivity.this); }
                                            else showTab(tab);
                                        }
                                    }).show();
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 撤销上一次导入：用导入前自动存的快照还原 */
    private void undoImport() {
        final String snap = getSharedPreferences("kebiao", MODE_PRIVATE).getString("undo", null);
        if (snap == null || snap.length() == 0) {
            toast("还没有可撤销的导入记录");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("撤销上次导入")
                .setMessage("会把课表还原到上次导入之前的样子，本次导入的内容全部撤掉。继续？")
                .setPositiveButton("撤销", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (st.importJson(snap)) {
                            getSharedPreferences("kebiao", MODE_PRIVATE).edit()
                                    .remove("undo").apply();
                            week = st.currentWeek();
                            toast("已还原到导入前的课表");
                            if (tab == 1 && grid != null) { grid.bind(st, week, MainActivity.this); }
                            else showTab(tab);
                        } else {
                            toast("快照损坏，无法还原");
                        }
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    private boolean exists(Store.Course c) {
        for (Store.Course x : st.courses) {
            if (x.day == c.day && x.start == c.start && x.end == c.end && x.name.equals(c.name)) return true;
        }
        return false;
    }

    private void restore() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm.getPrimaryClip() == null || cm.getPrimaryClip().getItemCount() == 0) {
            toast("剪贴板是空的");
            return;
        }
        final String raw = cm.getPrimaryClip().getItemAt(0).getText().toString();
        new AlertDialog.Builder(this).setTitle("从剪贴板恢复")
                .setMessage("会用剪贴板里的备份覆盖当前课表，继续？")
                .setPositiveButton("恢复", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (st.importJson(raw)) {
                            week = st.currentWeek();
                            toast("恢复成功");
                            showTab(tab);
                        } else {
                            toast("内容不是有效的备份");
                        }
                    }
                }).setNegativeButton("取消", null).show();
    }

    private void confirmClear() {
        new AlertDialog.Builder(this).setTitle("清空所有课程")
                .setMessage("这会删除全部课程，不可撤销。建议先备份。")
                .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        st.courses.clear();
                        st.save();
                        toast("已清空");
                        showTab(tab);
                    }
                }).setNegativeButton("取消", null).show();
    }

    /* ================= 工具 ================= */

    private TextView tv(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /* ================= 底部图标 ================= */

    static class IconView extends View {
        private final int kind;
        private int color = 0xFF9AA3B2;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconView(Context c, int kind) {
            super(c);
            this.kind = kind;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(getResources().getDisplayMetrics().density * 1.6f);
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        void setColor(int c) {
            color = c;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            p.setColor(color);
            float w = getWidth(), h = getHeight();
            float pad = w * 0.12f;

            if (kind == 0) {
                RectF r = new RectF(pad, h * 0.18f, w - pad, h - pad);
                c.drawRoundRect(r, w * 0.14f, w * 0.14f, p);
                c.drawLine(pad + w * 0.1f, h * 0.38f, w - pad - w * 0.1f, h * 0.38f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(w * 0.36f, h * 0.58f, w * 0.055f, p);
                c.drawCircle(w * 0.62f, h * 0.58f, w * 0.055f, p);
                c.drawCircle(w * 0.36f, h * 0.75f, w * 0.055f, p);
                p.setStyle(Paint.Style.STROKE);
            } else if (kind == 1) {
                p.setStyle(Paint.Style.FILL);
                float s = (w - pad * 2) / 3.4f;
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) {
                        float x = pad + j * (s * 1.25f), y = h * 0.2f + i * (s * 1.25f);
                        c.drawRoundRect(new RectF(x, y, x + s, y + s), s * 0.25f, s * 0.25f, p);
                    }
                }
                p.setStyle(Paint.Style.STROKE);
            } else {
                c.drawCircle(w * 0.5f, h * 0.33f, w * 0.16f, p);
                RectF r = new RectF(w * 0.2f, h * 0.56f, w * 0.8f, h * 1.06f);
                c.drawArc(r, 180, 180, false, p);
            }
        }
    }
}
