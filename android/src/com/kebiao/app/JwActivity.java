/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;

/**
 * 内置浏览器登录教务系统，抓取课表页面的 DOM 后解析成课程。
 * 登录（含验证码、统一身份认证）由用户直接在网页里完成，兼容性最好。
 */
public class JwActivity extends Activity {

    private static final int INK = 0xFF11161F;
    private static final int SUB = 0xFF98A1B0;
    private static final int BLUE = 0xFF3B6CF6;

    /** 预置：河北北方学院 新正方教务系统（jwglxt） */
    private static final String PRESET = "https://jw.hebeinu.edu.cn/";
    /** 正方课表页的几种常见路径，登录后可直接跳 */
    private static final String[] KB_PATHS = {
            "/jwglxt/xskbcx/xskbcx_cxXsKb.html?gnmkdm=N2151&layout=default",
            "/jwglxt/kbcx/xskbcx_cxXsKb.html?gnmkdm=N2151&layout=default",
            "/jsxsd/xskbcx.jsp?gnmkdm=N2151"
    };

    private static final String JS_CLICK =
            "(function(){var re=/我的课表|学生课表|个人课表|班级课表|课表查询|查看课表|我的课表查询|课表/;"
                    + "var els=document.querySelectorAll('a,li,span,div');"
                    + "for(var i=0;i<els.length;i++){var e=els[i];"
                    + "if(e.children&&e.children.length>3)continue;"
                    + "var t=(e.innerText||e.textContent||'').replace(/\\s/g,'');"
                    + "if(!t||t.length>12)continue;"
                    + "if(re.test(t)){try{e.click();}catch(x){}return t;}}"
                    + "return '';})()";

    /**
     * 抓页面：主文档 + 所有同源 iframe（老正方用 frameset，课表在子框架里）。
     * 同时返回：#kbtable（或任意含“星期X”表头的表格）、整页 HTML、可见文字。
     */
    private static final String JS_GRAB =
            // ① 把每个表格的每一格压缩成“一行纯文字”再重建表格——CSS 换行把课名/地点切断，是识别不全的主因
            "(function(){"
                    + "function esc(x){return String(x).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');}"
                    + "function one(x){return String(x||'').replace(/[\\s\\u00a0]+/g,' ').trim();}"
                    + "function cleanTb(tb){"
                    + "var out='<table>',rows=tb.rows||[];"
                    + "for(var i=0;i<rows.length;i++){out+='<tr>';var cs=rows[i].cells||[];"
                    + "for(var j=0;j<cs.length;j++){var c=cs[j];var t=one(c.textContent);"
                    + "if(t.length>500)t=t.substring(0,500);"
                    + "out+='<td';if(c.colSpan>1)out+=' colspan=\"'+c.colSpan+'\"';"
                    + "if(c.rowSpan>1)out+=' rowspan=\"'+c.rowSpan+'\"';"
                    + "out+='>'+esc(t)+'</td>';}out+='</tr>';}"
                    + "return out+'</table>';}"
                    + "function btext(n){var o='';"
                    + "function walk(x){for(var i=0;i<x.childNodes.length;i++){var k=x.childNodes[i];"
                    + "if(k.nodeType===3){o+=k.nodeValue;}"
                    + "else if(k.nodeType===1){var tg=k.tagName.toLowerCase();"
                    + "if(tg==='script'||tg==='style')continue;"
                    + "if(tg==='br'){o+=' ';continue;}"
                    + "if(tg==='div'||tg==='p'||tg==='li'||tg==='tr'||tg.charAt(0)==='h'){o+=' ';walk(k);o+=' ';}"
                    + "else walk(k);}}}"
                    + "walk(n);return o;}"
                    + "function cleanTb2(tb){var out='<table>',rows=tb.rows||[];"
                    + "for(var i=0;i<rows.length;i++){out+='<tr>';var cs=rows[i].cells||[];"
                    + "for(var j=0;j<cs.length;j++){var c=cs[j];var t=one(btext(c));"
                    + "if(t.length>500)t=t.substring(0,500);"
                    + "out+='<td';if(c.colSpan>1)out+=' colspan=\"'+c.colSpan+'\"';"
                    + "if(c.rowSpan>1)out+=' rowspan=\"'+c.rowSpan+'\"';"
                    + "out+='>'+esc(t)+'</td>';}out+='</tr>';}"
                    + "return out+'</table>';}"
                    + "function tables2(doc){var s='',ts=doc.querySelectorAll('table');"
                    + "for(var i=0;i<ts.length;i++){var tb=ts[i];"
                    + "var tx=(tb.textContent||'').replace(/[\\s\\u00a0]+/g,' ');"
                    + "if(tx.length<40)continue;"
                    + "if(!/星期[一二三四五六日天]|周[一二三四五六日天]/.test(tx))continue;"
                    + "s+=cleanTb2(tb);}"
                    + "return s;}"
                    + "function tables(doc){var s='',ts=doc.querySelectorAll('table');"
                    + "for(var i=0;i<ts.length;i++){var tb=ts[i];"
                    + "var tx=(tb.textContent||'').replace(/[\\s\\u00a0]+/g,' ');"
                    + "if(tx.length<40)continue;"
                    + "if(!/星期[一二三四五六日天]|周[一二三四五六日天]/.test(tx))continue;"
                    + "s+=cleanTb(tb);}"
                    + "return s;}"
                    + "function g(doc){var o={h:'',t:'',kb:'',kb2:'',kb3:''};try{"
                    + "var t=doc.getElementById('kbtable')||doc.querySelector('table.kbtable');"
                    + "if(t)o.kb=t.outerHTML;"
                    + "if(o.kb.length===0){var ts=doc.querySelectorAll('table');"
                    + "for(var i=0;i<ts.length;i++){var x=ts[i];"
                    + "if(/星期[一二三四五六日天]/.test(x.innerText||'')&&(x.innerText||'').length>60)"
                    + "{o.kb=x.outerHTML;break;}}}"
                    + "function cap(x,n){return x&&x.length>n?x.substring(0,n):(x||'');}"
                    + "o.h=cap(doc.documentElement?doc.documentElement.outerHTML:'',500000);"
                    + "o.t=cap(doc.body?(doc.body.innerText||''):'',150000);"
                    + "o.kb2=cap(tables(doc),300000);o.kb3=cap(tables2(doc),300000);}catch(e){}return o;}"
                    + "var a=g(document),h=a.h,t=a.t,kb=a.kb,k2=a.kb2,k3=a.kb3,n=0;"
                    + "if(k2.length===0&&kb.length>0){k2=kb;}"
                    + "if(k3.length===0)k3=k2;"
                    // 老正方/URP 常是 frameset 套 frameset：递归往下找，最多 3 层、12 个框架
                    + "var seen=0;"
                    + "function scan(w,depth){if(depth>2||seen>12)return;"
                    + "var nf=0;try{nf=w.frames.length;}catch(e){return;}"
                    + "for(var i=0;i<nf;i++){if(seen>12)return;seen++;"
                    + "var f=null;try{f=w.frames[i];}catch(e){continue;}"
                    + "var b=null;try{b=g(f.document);n++;}catch(e){b=null;}"
                    + "if(b){if(b.h)h+='\\n<!--FRAME-->\\n'+b.h;"
                    + "if(b.t)t+='\\n'+b.t;"
                    + "if(b.kb2&&b.kb2.length>40)k2+=b.kb2;"
                    + "if(b.kb3&&b.kb3.length>40)k3+=b.kb3;"
                    + "if(kb.length===0&&b.kb&&b.kb.length>40)kb=b.kb;}"
                    + "try{scan(f,depth+1);}catch(e){}}}"
                    + "try{scan(window,0);}catch(e){}"
                    + "return JSON.stringify({h:h,t:t,kb:kb,kb2:k2,kb3:k3,fr:n,url:location.href,"
                    + "j:(window.__kbJ||[]).join('\\n')});})()";

    /**
     * 注入 XHR / fetch 钩子：教务系统（正方、强智等）的课表大多是先拿一段 JSON 再画表格，
     * 把这批 JSON 存起来，DOM 抓不全时用它兜底。同一页面只注入一次。
     */
    private static final String JS_HOOK =
            "(function(){if(window.__kbHooked)return '1';window.__kbHooked=1;window.__kbJ=[];"
                    + "function keep(u,t){try{if(!t||t.length<20)return;"
                    + "if(!/课程|kcmc|xqj|zcd|kbList|节次|周次|kcmcDisplay/i.test(t))return;"
                    + "if(window.__kbJ.length>4)window.__kbJ.shift();"
                    + "window.__kbJ.push('URL:'+String(u||'').slice(0,300)+'\\n'+t.slice(0,120000));"
                    + "}catch(e){}}"
                    + "try{var op=XMLHttpRequest.prototype.open,sd=XMLHttpRequest.prototype.send;"
                    + "XMLHttpRequest.prototype.open=function(m,u){try{this.__u=u;}catch(e){}return op.apply(this,arguments);};"
                    + "XMLHttpRequest.prototype.send=function(){var x=this;try{"
                    + "x.addEventListener('load',function(){try{keep(x.__u,x.responseText);}catch(e){}});"
                    + "}catch(e){}return sd.apply(this,arguments);};}catch(e){}"
                    + "try{if(window.fetch){var f=window.fetch;window.fetch=function(){"
                    + "var u=(arguments[0]&&arguments[0].url)||arguments[0];"
                    + "return f.apply(this,arguments).then(function(r){try{r.clone().text().then("
                    + "function(t){keep(u,t);});}catch(e){}return r;});};}}catch(e){}"
                    + "return '1';})()";

    /** 正方课表页自带“输出PDF/导出PDF/打印”，点它比解析表格更准 */
    private static final String JS_PDF =
            "(function(){var re=/^(输出PDF|导出PDF|打印|打印课表|下载PDF)$/;"
                    + "var els=document.querySelectorAll('button,a,span,div,li,i');"
                    + "for(var i=0;i<els.length;i++){var e=els[i];"
                    + "if(e.children&&e.children.length>2)continue;"
                    + "var t=(e.innerText||e.textContent||'').replace(/\\s/g,'');"
                    + "if(!t||t.length>8)continue;"
                    + "if(re.test(t)){try{e.click();return t;}catch(x){}}}return '';})()";

    private WebView web;
    private EditText urlEt;
    private TextView status;
    private ProgressBar bar;
    private SharedPreferences sp;
    /** 当前选中的学校名（选过一次后记住） */
    private String mSchool = "";

    private int dp(float v) { return Ui.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("kebiao_jw", Context.MODE_PRIVATE);
        setContentView(build());
        // 首次进入给一次三步引导：不少同学卡在“找不到教务系统入口 / 不知道该在哪一页点导入”
        if (!sp.getBoolean("jwGuideShown", false)) {
            sp.edit().putBoolean("jwGuideShown", true).apply();
            new AlertDialog.Builder(this)
                    .setTitle("教务系统导入怎么用")
                    .setMessage("① 先选学校或输入网址，打开教务系统\n"
                            + "② 用学号密码登录，点到「学生课表查询」，让课表完整显示出来\n"
                            + "③ 点顶部「导入本页课表」\n\n"
                            + "打不开、或找不到教务系统在哪：停在官网首页点「找入口」，"
                            + "会自动列出可能是教务系统的链接；也可以点「学校」按校名搜索。")
                    .setPositiveButton("知道了", null)
                    .show();
        }

        String last = sp.getString("url", "");
        if (last.length() == 0) last = PRESET;
        mSchool = sp.getString("school", "");
        if (mSchool.length() > 0) setTitle("教务系统导入 · " + mSchool);
        urlEt.setText(last);
        load(last);
    }

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFFFFFFF);
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(0xFFFFFFFF);
            getWindow().setNavigationBarColor(0xFFFFFFFF);
        }

        // 顶栏
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(8), dp(12), dp(6));

        TextView back = tv("‹", 24, 0xFF48525F, false);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        top.addView(back);

        TextView title = tv("教务系统导入", 16, INK, true);
        top.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1f));

        TextView school = tv("学校", 12.5f, BLUE, true);
        school.setPadding(dp(8), dp(6), dp(4), dp(6));
        school.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickSchool(); }
        });
        top.addView(school);

        TextView entry = tv("找入口", 12.5f, BLUE, true);
        entry.setPadding(dp(8), dp(6), dp(4), dp(6));
        entry.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { findEntry(); }
        });
        top.addView(entry);

        TextView diag = tv("诊断", 12.5f, SUB, true);
        diag.setPadding(dp(8), dp(6), dp(2), dp(6));
        diag.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showDiag(true); }
        });
        top.addView(diag);
        root.addView(top, new LinearLayout.LayoutParams(MATCH, WRAP));

        // 地址栏
        LinearLayout urlRow = new LinearLayout(this);
        urlRow.setOrientation(LinearLayout.HORIZONTAL);
        urlRow.setGravity(Gravity.CENTER_VERTICAL);
        urlRow.setPadding(dp(12), 0, dp(12), dp(6));

        urlEt = new EditText(this);
        urlEt.setHint("教务系统网址 / 学校域名，点右上角「学校」可直接选");
        urlEt.setTextSize(13);
        urlEt.setSingleLine(true);
        urlEt.setTextColor(INK);
        urlEt.setHintTextColor(0xFFB6BECB);
        urlEt.setBackground(Ui.roundStroke(0xFFF5F8FC, dp(9), Math.max(1, dp(1)), 0xFFE7ECF3));
        urlEt.setPadding(dp(10), dp(8), dp(10), dp(8));
        urlRow.addView(urlEt, new LinearLayout.LayoutParams(0, dp(40), 1f));

        TextView open = tv("打开", 13, 0xFFFFFFFF, true);
        open.setGravity(Gravity.CENTER);
        open.setBackground(Ui.round(BLUE, dp(9)));
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(dp(54), dp(40));
        olp.leftMargin = dp(8);
        open.setLayoutParams(olp);
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String u = urlEt.getText().toString().trim();
                if (u.length() == 0) { toast("先输入教务系统网址，或点右上角「学校」选一个"); return; }
                // 输入的是中文校名而不是网址：直接跳去选学校，省得用户自己找域名
                if (hasCJK(u)) { pickSchool(u); return; }
                openSmart(u);
            }
        });
        urlRow.addView(open);

        TextView reload = tv("⟳", 15, BLUE, true);
        reload.setGravity(Gravity.CENTER);
        reload.setBackground(Ui.roundStroke(0xFFF5F8FC, dp(9), Math.max(1, dp(1)), 0xFFE7ECF3));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(34), dp(40));
        rlp.leftMargin = dp(6);
        reload.setLayoutParams(rlp);
        reload.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { web.reload(); }
        });
        urlRow.addView(reload);

        root.addView(urlRow, new LinearLayout.LayoutParams(MATCH, WRAP));

        status = tv("① 登录教务系统　② 打开课表页　③ 导入本页课表", 11.5f, SUB, false);
        status.setPadding(dp(14), dp(6), dp(14), dp(6));
        status.setBackgroundColor(0xFFF7F9FC);
        status.setLineSpacing(dp(2), 1f);
        root.addView(status, new LinearLayout.LayoutParams(MATCH, WRAP));

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        root.addView(bar, new LinearLayout.LayoutParams(MATCH, dp(2)));

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 21) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 21) {
            CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        }
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String u) {
                return false;
            }

            @Override
            public void onPageStarted(WebView v, String u, android.graphics.Bitmap fav) {
                // 尽早注入钩子，才能接住课表 JSON
                v.evaluateJavascript(JS_HOOK, null);
            }

            @Override
            public void onPageFinished(WebView v, String u) {
                bar.setVisibility(View.GONE);
                v.evaluateJavascript(JS_HOOK, null);
                if (u != null && !u.startsWith("data:")) {
                    sp.edit().putString("url", urlEt.getText().toString().trim()).apply();
                }
            }
        });
        web.setDownloadListener(new DownloadListener() {
            @Override public void onDownloadStart(String url, String ua, String cd,
                                                  String mime, long len) {
                fetchPdf(url, ua);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                bar.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
                bar.setProgress(p);
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // 底部操作
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setPadding(dp(12), dp(8), dp(12), dp(10));
        bottom.setBackgroundColor(0xFFFFFFFF);

        TextView step1 = actionBtn("① 打开课表页", 0xFFEAF0FF, BLUE, new View.OnClickListener() {
            @Override public void onClick(View v) { autoOpenTimetable(); }
        });
        bottom.addView(step1, new LinearLayout.LayoutParams(0, dp(42), 1f));

        TextView step2 = actionBtn("② 导入本页课表", BLUE, 0xFFFFFFFF, new View.OnClickListener() {
            @Override public void onClick(View v) { grab(); }
        });
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, dp(42), 1.15f);
        p2.leftMargin = dp(8);
        bottom.addView(step2, p2);

        TextView step3 = actionBtn("③ 导出PDF", 0xFFEAF7EE, 0xFF18A058, new View.OnClickListener() {
            @Override public void onClick(View v) { grabPdf(); }
        });
        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(0, dp(42), 0.85f);
        p3.leftMargin = dp(8);
        bottom.addView(step3, p3);
        root.addView(bottom, new LinearLayout.LayoutParams(MATCH, WRAP));

        return root;
    }

    private TextView actionBtn(String s, int bg, int fg, View.OnClickListener l) {
        TextView t = tv(s, 13.5f, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(bg, dp(11)));
        t.setOnClickListener(l);
        return t;
    }

    private TextView tv(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private void toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void load(String u) {
        urlEt.setText(u);
        sp.edit().putString("url", u).apply();
        bar.setVisibility(View.VISIBLE);
        web.loadUrl(u);
        status.setText("① 登录教务系统　② 打开课表页　③ 导入本页课表");
    }

    /* ---------------- 多院校：选学校 / 自动找入口 ---------------- */

    /**
     * 选学校：全国 2749 所（教育部名单）都能搜到。
     * 有内置入口的标「直达」，其余点「搜索」在应用内搜「校名 + 教务系统」，
     * 点进学校教务系统登录后回来点 ② 即可 —— 这样任何学校都有入口。
     */
    private void pickSchool() { pickSchool(null); }

    private void pickSchool(final String prefill) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(10), dp(16), 0);

        final EditText q = new EditText(this);
        q.setHint("输入学校名，如：河北北方学院");
        q.setTextSize(14);
        q.setSingleLine(true);
        q.setTextColor(INK);
        q.setHintTextColor(0xFFB6BECB);
        q.setBackground(Ui.roundStroke(0xFFF5F8FC, dp(9), Math.max(1, dp(1)), 0xFFE7ECF3));
        q.setPadding(dp(10), dp(8), dp(10), dp(8));
        box.addView(q, new LinearLayout.LayoutParams(MATCH, dp(42)));

        final android.widget.ListView lv = new android.widget.ListView(this);
        lv.setDividerHeight(0);
        box.addView(lv, new LinearLayout.LayoutParams(MATCH, dp(360)));

        final ArrayList<String> show = new ArrayList<String>();
        final ArrayList<String> action = new ArrayList<String>();   // "search:校名" / "open:网址" / "manual"
        final android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<String>(
                this, android.R.layout.simple_list_item_1, show);
        lv.setAdapter(ad);

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("选择学校（共 " + SchoolPresets.totalSchools() + " 所）")
                .setView(box)
                .setNeutralButton("说明", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        new AlertDialog.Builder(JwActivity.this)
                                .setTitle("支持哪些学校")
                                .setMessage(SchoolPresets.tip())
                                .setPositiveButton("知道了", null)
                                .show();
                    }
                })
                .setNegativeButton("取消", null)
                .create();

        final Runnable refresh = new Runnable() {
            @Override public void run() {
                String k = q.getText().toString().trim();
                show.clear();
                action.clear();

                // ① 搜索入口：百度 / 必应 两条都摆出来，哪个能开用哪个
                String kw = k.length() == 0 ? "（先输入校名）" : k;
                show.add("🔍 百度搜索「" + kw + " 教务系统」");
                action.add(k.length() == 0 ? "manual" : "search_bd:" + k);
                show.add("🔍 必应搜索「" + kw + " 教务系统」");
                action.add(k.length() == 0 ? "manual" : "search_bing:" + k);

                // ② 有直达入口的学校
                for (SchoolPresets.S sc : SchoolPresets.search(k)) {
                    if (k.length() == 0 || show.size() <= 6) {
                        show.add("直达  " + sc.name + "  · " + sc.vendor);
                        action.add("open:" + sc.url);
                    }
                }

                // ③ 全国名单里的匹配项
                ArrayList<String> hits = k.length() == 0
                        ? SchoolData.hebeiBenke() : SchoolData.search(k, 60);
                String head = k.length() == 0 ? "河北本科院校" : "搜索结果";
                if (!hits.isEmpty()) {
                    show.add("—— " + head + "（" + hits.size() + "）——");
                    action.add("");
                }
                for (String nm : hits) {
                    if (action.contains("open:" + nm)) continue;
                    String direct = SchoolPresets.urlOf(nm);
                    show.add((direct != null ? "直达  " : "") + nm);
                    action.add(direct != null ? "open:" + direct : "search:" + nm);
                }

                show.add("—— 手动 ——");
                action.add("");
                show.add("手动输入学校网址");
                action.add("manual");
                ad.notifyDataSetChanged();
            }
        };

        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { refresh.run(); }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });

        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                if (pos < 0 || pos >= action.size()) return;
                String a = action.get(pos);
                if (a.length() == 0) return;
                dlg.dismiss();
                if (a.equals("manual")) {
                    urlEt.requestFocus();
                    toast("填学校域名即可，例如 xxx.edu.cn，点「打开」会自动找入口");
                } else if (a.startsWith("open:")) {
                    String u = a.substring(5);
                    String nm = show.get(pos).replace("直达  ", "").split("  · ")[0];
                    sp.edit().putString("school", nm).apply();
                    load(u);
                    SchoolPresets.S sc = SchoolPresets.byName(nm);
                    status.setText(nm + (sc == null ? "" : " · " + sc.vendor)
                            + "\n① 登录 ② 打开课表页 ③ 导入本页课表");
                } else if (a.startsWith("search:")) {
                    searchEntry(a.substring(7), 0);
                } else if (a.startsWith("search_bd:")) {
                    searchEntry(a.substring(10), 0);
                } else if (a.startsWith("search_bing:")) {
                    searchEntry(a.substring(12), 1);
                }
            }
        });

        if (prefill != null && prefill.length() > 0) {
            q.setText(prefill);
            q.setSelection(q.getText().length());
        }
        refresh.run();
        dlg.show();
        q.requestFocus();
    }

    /**
     * 在应用内搜索「校名 + 教务系统」。没有预置网址的学校都走这条：
     * 搜索结果里点开学校的教务系统 → 登录 → 回来点 ② 导入。
     */
    private void searchEntry(String school, int engine) {
        // 上次导入成功时记过这所学校的入口，就直接进，省得再搜一次
        String cached = sp.getString("site_" + school, "");
        if (cached.length() > 8 && engine == 0) {
            mSchool = school;
            load(cached);
            status.setText(school + "\n① 登录 ② 打开课表页 ③ 导入本页课表");
            return;
        }
        String kw;
        try {
            kw = java.net.URLEncoder.encode(school + " 教务系统 学生登录", "UTF-8");
        } catch (Exception e) {
            kw = school;
        }
        String u = engine == 1
                ? "https://cn.bing.com/search?q=" + kw
                : "https://m.baidu.com/s?word=" + kw;
        mSchool = school;
        sp.edit().putString("school", school).apply();
        load(u);
        status.setText("正在用" + (engine == 1 ? "必应" : "百度") + "搜索「" + school + " 教务系统」\n"
                + "点开学校教务系统 → 登录 → 回来点 ② 导入本页课表");
    }

    /**
     * 打开入口：没有 http 前缀自动补；只给了域名时，后台依次试
     * “原地址 / jw.子域 / /jwglxt / /jsxsd”，谁先能打开就进谁。
     */
    private void openSmart(String input) {
        final ArrayList<String> cs = SchoolPresets.entryCandidates(input);
        if (cs.isEmpty()) { toast("网址看不懂，检查一下"); return; }
        if (cs.size() == 1) { load(cs.get(0)); return; }
        toast("正在找这所学校的教务入口…");
        status.setText("正在尝试常见入口：\n" + cs.get(0) + "\n" + cs.get(1) + " …");
        final String first = cs.get(0);
        new Thread(new Runnable() {
            @Override public void run() {
                String hit = first;
                // 候选有十几个，逐个全试太慢：先试前 8 个，限时 20 秒，有就停
                long deadline = System.currentTimeMillis() + 20000;
                int tried = 0;
                for (String u : cs) {
                    if (tried++ >= 8 || System.currentTimeMillis() > deadline) break;
                    if (reachable(u)) { hit = u; break; }
                }
                final String h = hit;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        load(h);
                        if (!h.equals(first)) {
                            status.setText("已匹配到入口：" + h + "\n① 登录 ② 打开课表页 ③ 导入本页课表");
                        }
                    }
                });
            }
        }).start();
    }

    /** 只判断“这个地址能不能打开”，不做任何登录，失败也不报错 */
    private static boolean reachable(String u) {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(3000);
            c.setReadTimeout(4000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36");
            int code = c.getResponseCode();
            return code > 0 && code < 500;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) try { c.disconnect(); } catch (Exception ignored) {}
        }
    }

    /* ---------------- 抓取 ---------------- */

    private void autoOpenTimetable() {
        toast("正在找课表入口…");
        web.evaluateJavascript(JS_CLICK, new ValueCallback<String>() {
            @Override public void onReceiveValue(String value) {
                String name = unquote(value);
                if (name != null && name.length() > 0) {
                    toast("已打开：" + name);
                } else {
                    // 没找到菜单，直接按正方标准网址跳课表页
                    openKbByUrl(0);
                }
            }
        });
    }

    /** 依次尝试正方课表页的标准路径 */
    private void openKbByUrl(final int idx) {
        if (idx >= KB_PATHS.length) {
            toast("没能自动跳到课表页，请手动点开“我的课表/学生课表查询”");
            return;
        }
        String cur = web.getUrl();
        if (cur == null || cur.length() == 0) cur = urlEt.getText().toString().trim();
        String base = origin(cur);
        String u = base + KB_PATHS[idx];
        status.setText("正在打开课表页：" + u);
        web.loadUrl(u);
        // 若页面明显不是课表（被踢回登录页），再试下一种
        web.postDelayed(new Runnable() {
            @Override public void run() {
                String u2 = web.getUrl() == null ? "" : web.getUrl();
                if (u2.contains("login") || u2.endsWith("/") || u2.contains("index_initMenu")) {
                    openKbByUrl(idx + 1);
                }
            }
        }, 2600);
    }

    private static String origin(String u) {
        try {
            java.net.URL url = new java.net.URL(u);
            String p = url.getPort() > 0 ? ":" + url.getPort() : "";
            return url.getProtocol() + "://" + url.getHost() + p;
        } catch (Exception e) {
            return PRESET.substring(0, PRESET.length() - 1);
        }
    }

    private String lastHtml = "", lastText = "", lastKb = "", lastKb2 = "";
    /** 页面里 XHR/fetch 拿到的课表 JSON（第④路兜底用） */
    private String lastJson = "";
    private boolean pdfRetried = false;
    private static final java.util.regex.Pattern PDFLINK = java.util.regex.Pattern.compile(
            "(?:href|src|url)\\s*=\\s*[\"']([^\"']+\\.pdf[^\"']*)",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    private int lastFrames = 0;

    private void grab() {
        uiToast("正在读取页面…");
        web.evaluateJavascript(JS_GRAB, new ValueCallback<String>() {
            @Override public void onReceiveValue(String value) {
                final String json = unquote(value);
                uiStatus("正在识别页面内容…");
                // 解析放到后台线程：大页面（上百 KB）在 UI 线程解析会明显卡一下
                new Thread(new Runnable() {
                    @Override public void run() {
                        parseGrab(json);
                    }
                }).start();
            }
        });
    }

    /** 抓取结果 → 课程（在后台线程跑，界面更新都回到主线程） */
    private void parseGrab(String json) {
                String html = "", text = "", kb = "", k2 = "", k3 = "", blob = "";
                int frames = 0;
                if (json != null && json.length() > 0) {
                    try {
                        JSONObject o = new JSONObject(json);
                        html = o.optString("h", "");
                        text = o.optString("t", "");
                        kb = o.optString("kb", "");
                        k2 = o.optString("kb2", "");
                        k3 = o.optString("kb3", "");
                        frames = o.optInt("fr", 0);
                        blob = o.optString("j", "");
                    } catch (Exception ignored) {}
                }
                lastHtml = html; lastText = text; lastKb = kb; lastKb2 = k2; lastFrames = frames;
                lastJson = blob;
                saveDebug(html, text);

                // 第①路（优先）：每格压成单行的“干净表格”，按“文字顺序”硬拆字段
                Store s0 = Store.get(JwActivity.this);
                int ppd = s0.periodsPerDay;
                // 页面只写“08:00-09:40”这类时间时，按用户设置的作息表反推节次
                String[] tStarts = new String[s0.timeStart.length];
                String[] tEnds = new String[s0.timeEnd.length];
                System.arraycopy(s0.timeStart, 0, tStarts, 0, s0.timeStart.length);
                System.arraycopy(s0.timeEnd, 0, tEnds, 0, s0.timeEnd.length);
                ArrayList<HtmlImporter.Item> items = new ArrayList<HtmlImporter.Item>();
                // 第⓪路：「列表」视图（星期 / 节次 / 课表信息）字段最全，先认它
                boolean listView = ListImporter.looksLikeList(text) || ListImporter.looksLikeList(k3);
                if (listView) {
                    // 列表视图字段最全，直接用它的结果，不再和网格解析混在一起（混了会把标题读成课）
                    items = ListImporter.parse(html.length() > 0 ? html : k3, text, ppd, tStarts, tEnds);
                }
                if (k3.length() > 40 && items.isEmpty() && !listView) {
                    items = GluedImporter.parse(k3, ppd);       // 按块级结构带分隔的版本，最准
                    Consistency.pending.addAll(GluedImporter.warnings);
                }
                if (k2.length() > 40 && !listView) {
                    items = HtmlImporter.union(items, GluedImporter.parse(k2, ppd));
                    Consistency.pending.addAll(GluedImporter.warnings);
                    items = HtmlImporter.union(items, HtmlImporter.parseAll(k2, text, tStarts, tEnds));
                }
                // 第②路：原始表格结构 + 逐表 + 文字分列 + 卡片式
                if (items.isEmpty()) {
                    String src = kb.length() > 0 ? kb + "\n" + html : html;
                    items = HtmlImporter.parseAll(src, text, tStarts, tEnds);
                }
                // 第③路：把“干净表格”剥成纯文本，按行/分列再认一遍（只补不覆盖）
                if (k2.length() > 40) {
                    String plain = HtmlImporter.toText(k2);
                    ArrayList<HtmlImporter.Item> more = HtmlImporter.parseAll("", plain, tStarts, tEnds);
                    if (!more.isEmpty()) items = HtmlImporter.union(items, more);
                    ArrayList<Store.Course> pc =
                            PdfImporter.parsePlainText(plain, Store.get(JwActivity.this).periodsPerDay);
                    if (!pc.isEmpty()) {
                        if (items.isEmpty()) { uiDeliverCourses(pc); return; }
                        items = HtmlImporter.union(items, toItems(pc));
                    }
                }
                // 第④路：页面偷偷拿到的课表 JSON（正方/强智最常见），DOM 读不全时补上
                if (blob.length() > 20) {
                    ArrayList<HtmlImporter.Item> js = JsonImporter.parseAny(blob, ppd);
                    if (!js.isEmpty()) items = HtmlImporter.union(items, js);
                }
                if (items.isEmpty()) {
                    ArrayList<HtmlImporter.Item> js = JsonImporter.parseAny(text, ppd);
                    if (!js.isEmpty()) items = js;
                }
                if (!items.isEmpty()) {
                    rememberSite();
                    // 复核：同一节的课如果读出了两个地点/两个老师，回到页面原文修正
                    ArrayList<String> cw = Consistency.fix(items, text);
                    if (!cw.isEmpty()) {
                        uiStatus("已按页面原文校正 " + cw.size() + " 处地点/教师冲突");
                    }
                    if (items.size() > 0) {
                        int withWeeks = 0, withRoom = 0, withTeacher = 0;
                        ArrayList<Store.Course> probe = new ArrayList<Store.Course>();
                        for (HtmlImporter.Item it : items) {
                            if (it.weekSpec != null && it.weekSpec.length() > 0
                                    && !"1-30".equals(it.weekSpec)) withWeeks++;
                            if (it.room != null && it.room.length() > 0) withRoom++;
                            if (it.teacher != null && it.teacher.length() > 0) withTeacher++;
                        }
                        uiStatus("识别到 " + items.size() + " 门课"
                                + (withWeeks > 0 ? " · " + withWeeks + " 门有明确周次" : "")
                                + (withRoom > 0 ? " · " + withRoom + " 门有教室" : "")
                                + (withTeacher > 0 ? " · " + withTeacher + " 门有教师" : ""));
                    }
                    if (items.size() <= 3) {
                        uiStatus("只读到 " + items.size() + " 门（页面文字 " + text.length()
                                + " 字），可能不全；建议点「输出PDF」那条路更准");
                    }
                    uiDeliverItems(items);
                    return;
                }
                if (text.length() < 120) {
                    uiStatus("页面几乎没内容（" + text.length()
                            + " 字）：还没登录，或课表还没显示出来。先登录、点到「学生课表查询」"
                            + "让表格完整显示，再点「导入本页课表」。\n"
                            + "如果现在停在的是学校官网首页，点顶部「找入口」直接跳教务系统。");
                }
                // 最后退化到整页纯文本课程行
                ArrayList<Store.Course> cs =
                        PdfImporter.parsePlainText(text, Store.get(JwActivity.this).periodsPerDay);
                if (!cs.isEmpty()) { uiDeliverCourses(cs); return; }
                uiDiag();
    }

    /** 导入成功后记住“这所学校用的是哪个域名”，下次直接进，不用再搜 */
    private void rememberSite() {
        if (mSchool == null || mSchool.length() == 0) return;
        String u = web == null ? "" : web.getUrl();
        if (u == null || u.length() < 8) return;
        if (u.contains("bing.com") || u.contains("baidu.com") || u.contains("so.com")) return;
        sp.edit().putString("site_" + mSchool, origin(u)).apply();
    }

    /** Course → Item，便于和表格识别结果取并集 */
    private static ArrayList<HtmlImporter.Item> toItems(ArrayList<Store.Course> cs) {
        ArrayList<HtmlImporter.Item> out = new ArrayList<HtmlImporter.Item>();
        for (int i = 0; i < cs.size(); i++) {
            Store.Course c = cs.get(i);
            HtmlImporter.Item it = new HtmlImporter.Item();
            it.name = c.name;
            it.day = c.day;
            it.start = c.start;
            it.end = c.end;
            it.weekSpec = c.weekSpec;
            it.room = c.room == null ? "" : c.room;
            it.teacher = c.teacher == null ? "" : c.teacher;
            out.add(it);
        }
        return out;
    }

    /**
     * 在当前的学校官网页面上找“教务系统入口”：
     * 很多学校的教务系统没有独立好记的域名，都在官网“教务处 → 教务管理系统”里，
     * 用户手动翻很容易找不到，这里按链接文字打分给出最可能的几个。
     */
    private static final String JS_FIND_ENTRY =
            "(function(){var kw=[[/(教务管理系统|教务系统|教务平台|教务在线|学生教务)/,100],"
                    + "[/网上选课|选课系统/,80],[/教务/,60],[/教学管理|教学服务|教学平台/,50],"
                    + "[/学生登录|学生端|统一身份|统一认证|URP|强智|正方|青果|汇文|新教务/,40],"
                    + "[/成绩查询|课表查询|培养方案/,25]];"
                    + "var out=[],seen={};var as=document.querySelectorAll('a');"
                    + "for(var i=0;i<as.length;i++){var a=as[i];"
                    + "var t=(a.innerText||a.textContent||'').replace(/\\s/g,'');"
                    + "if(!t||t.length>20)continue;var u=a.href||'';"
                    + "if(!/^https?:/i.test(u))continue;"
                    + "if(/\\.(jpg|png|gif|pdf|doc|docx|xls|xlsx|zip)$/i.test(u))continue;"
                    + "if(seen[u])continue;var sc=0;"
                    + "for(var k=0;k<kw.length;k++){if(kw[k][0].test(t)){sc=kw[k][1];break;}}"
                    + "if(sc<=0)sc=10*((/教务|教学/.test(u))?1:0);"
                    + "if(sc<=0)continue;seen[u]=1;out.push({t:t.slice(0,20),u:u,s:sc});}"
                    + "out.sort(function(a,b){return b.s-a.s;});"
                    + "return JSON.stringify(out.slice(0,8));})()";

    /** 点「找入口」：把当前页里像教务系统的链接列出来，用户点一下直接跳过去 */
    private void findEntry() {
        toast("正在本页找教务系统入口…");
        web.evaluateJavascript(JS_FIND_ENTRY, new ValueCallback<String>() {
            @Override public void onReceiveValue(String value) {
                String json = unquote(value);
                final ArrayList<String> labels = new ArrayList<String>();
                final ArrayList<String> urls = new ArrayList<String>();
                try {
                    JSONArray arr = new JSONArray(json == null ? "[]" : json);
                    for (int i = 0; i < arr.length() && i < 8; i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        String t = o.optString("t", "");
                        String u = o.optString("u", "");
                        if (u.length() < 8) continue;
                        urls.add(u);
                        labels.add(t + "\n" + shortUrl(u));
                    }
                } catch (Exception ignored) {}
                if (urls.isEmpty()) {
                    status.setText("这一页没找到教务入口链接。可以：回到学校官网首页再点「找入口」，"
                            + "或直接输入教务系统网址（如 jw.xxx.edu.cn）。");
                    toast("本页没找到教务入口");
                    return;
                }
                String[] items = labels.toArray(new String[labels.size()]);
                new AlertDialog.Builder(JwActivity.this)
                        .setTitle("找到 " + urls.size() + " 个可能是教务系统的入口")
                        .setItems(items, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                load(urls.get(which));
                            }
                        })
                        .setNegativeButton("取消", null)
                        .show();
            }
        });
    }

    private static boolean hasCJK(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FA5) return true;
        }
        return false;
    }

    /* ---- 后台线程解析时，界面更新统一 post 回主线程 ---- */

    private void uiStatus(final String msg) {
        runOnUiThread(new Runnable() {
            @Override public void run() { status.setText(msg); }
        });
    }

    private void uiToast(final String msg) {
        runOnUiThread(new Runnable() {
            @Override public void run() { toast(msg); }
        });
    }

    private void uiDeliverItems(final ArrayList<HtmlImporter.Item> items) {
        runOnUiThread(new Runnable() {
            @Override public void run() { deliverItems(items); }
        });
    }

    private void uiDeliverCourses(final ArrayList<Store.Course> cs) {
        runOnUiThread(new Runnable() {
            @Override public void run() { deliverCourses(cs); }
        });
    }

    private void uiDiag() {
        runOnUiThread(new Runnable() {
            @Override public void run() { showDiag(true); }
        });
    }

    private static String shortUrl(String u) {
        try {
            String t = u.replace("https://", "").replace("http://", "");
            return t.length() > 46 ? t.substring(0, 45) + "…" : t;
        } catch (Exception e) {
            return u;
        }
    }

    /** 点页面上的“输出PDF”，由 DownloadListener 接住，再交给 PDF 解析（最准的一条路） */
    private void grabPdf() {
        pdfRetried = false;
        toast("正在找“输出PDF”按钮…");
        web.evaluateJavascript(JS_PDF, new ValueCallback<String>() {
            @Override public void onReceiveValue(String value) {
                String t = unquote(value);
                if (t == null || t.length() == 0) {
                    status.setText("没找到“输出PDF”，请手动点页面上的输出PDF/打印，或改用②");
                    toast("没找到“输出PDF”按钮");
                } else {
                    status.setText("已点击“" + t + "”，正在生成 PDF…");
                }
            }
        });
    }

    /** 用当前登录 Cookie 下载课表 PDF，交给 PdfImporter；失败时给出可定位的诊断信息 */
    private void fetchPdf(final String url, final String ua) {
        toast("正在下载课表 PDF…");
        status.setText("正在下载课表 PDF…");
        new Thread(new Runnable() {
            @Override public void run() {
                long total = 0;
                String head = "";
                byte[] data = null;
                String err = null;
                try {
                    String cookie = CookieManager.getInstance().getCookie(url);
                    java.net.HttpURLConnection c =
                            (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                    c.setRequestProperty("User-Agent",
                            ua == null || ua.length() == 0 ? "Mozilla/5.0 (Linux; Android)" : ua);
                    if (cookie != null && cookie.length() > 0) c.setRequestProperty("Cookie", cookie);
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(40000);
                    c.setInstanceFollowRedirects(true);
                    java.io.InputStream in = c.getInputStream();
                    java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        bo.write(buf, 0, n);
                        total += n;
                        if (total > 30L * 1024 * 1024) break;
                    }
                    in.close();
                    data = bo.toByteArray();
                    if (data.length >= 8) {
                        head = new String(data, 0, 8, "ISO-8859-1");
                    }
                } catch (Exception e) {
                    err = e.getClass().getSimpleName() + ": " + e.getMessage();
                }

                final long bytes = total;
                final String headStr = head;
                final byte[] fileData = data;
                final String netErr = err;

                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (netErr != null) {
                            showPdfFail(bytes, headStr, 0, 0, "网络/权限：" + netErr);
                            return;
                        }
                        if (fileData == null || !headStr.startsWith("%PDF")) {
                            // 有的学校“输出PDF”先返回一个中间页，里面藏着真正的 PDF 地址，跟一次
                            if (!pdfRetried && fileData != null && fileData.length > 0) {
                                String body = new String(fileData);
                                java.util.regex.Matcher m = PDFLINK.matcher(body);
                                if (m.find()) {
                                    pdfRetried = true;
                                    String u2 = m.group(1);
                                    if (!u2.startsWith("http")) {
                                        String base = origin(url);
                                        u2 = u2.startsWith("/") ? base + u2 : base + "/" + u2;
                                    }
                                    status.setText("换个地址重试下载…");
                                    fetchPdf(u2, ua);
                                    return;
                                }
                            }
                            showPdfFail(bytes, headStr, 0, 0,
                                    "下载到的不是 PDF（可能是登录失效、按钮是前端打印，或导出需要另存）");
                            return;
                        }
                        parsePdfBytes(fileData, bytes, headStr);
                    }
                });
            }
        }).start();
    }

    private void parsePdfBytes(final byte[] data, final long bytes,
                               final String head) {
        new Thread(new Runnable() {
            @Override public void run() {
                int chars = 0, courses = 0;
                String err = null;
                ArrayList<Store.Course> list = null;
                java.io.File f = new java.io.File(getCacheDir(), "kb_from_jw.pdf");
                try {
                    java.io.FileOutputStream out = new java.io.FileOutputStream(f);
                    out.write(data);
                    out.close();
                    PdfImporter.Result r = PdfImporter.parse(JwActivity.this, Uri.fromFile(f));
                    err = r.error;
                    chars = r.raw == null ? 0 : r.raw.length();
                    if (r.courses != null) {
                        courses = r.courses.size();
                        list = r.courses;
                    }
                } catch (Exception e) {
                    err = e.getClass().getSimpleName() + ": " + e.getMessage();
                }
                final int fChars = chars, fCourses = courses;
                final String fErr = err;
                final ArrayList<Store.Course> fList = list;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (fList != null && !fList.isEmpty()) { deliverCourses(fList); return; }
                        String why;
                        if (fErr != null) why = "解析异常：" + fErr;
                        else if (fChars == 0) why = "这份 PDF 里没有可提取的文字（课表是图片/曲线）";
                        else why = "PDF 有文字（" + fChars + " 字），但没拼出课表结构";
                        showPdfFail(bytes, head, fChars, fCourses, why);
                    }
                });
            }
        }).start();
    }

    /** PDF 路子失败时：说清原因，并给一条立刻能用的退路 */
    private void showPdfFail(long bytes, String head, int chars, int courses, String why) {
        String msg = why + "\n\n"
                + "文件大小：" + bytes + " 字节\n"
                + "文件头：" + (head == null ? "" : head) + "\n"
                + "提取文字：" + chars + " 字\n"
                + "识别课程：" + courses + " 门\n\n"
                + "可以先点下面的「改用②」直接解析当前表格页面。";
        status.setText("PDF 失败：" + why);
        new AlertDialog.Builder(this)
                .setTitle("PDF 解析失败")
                .setMessage(msg)
                .setPositiveButton("改用②导入本页课表", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) { grab(); }
                })
                .setNeutralButton("复制诊断", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        copy(why + " | bytes=" + bytes + " head=" + head + " chars=" + chars,
                                "已复制诊断信息");
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void saveDebug(String html, String text) {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "kb_debug.html");
            java.io.FileWriter w = new java.io.FileWriter(f);
            w.write(html == null ? "" : html);
            w.write("\n<!-- ===== 可见文字 ===== -->\n");
            w.write(text == null ? "" : text);
            w.close();
        } catch (Exception ignored) {}
    }

    private void copy(String s, String tip) {
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("kebiao", s));
            toast(tip);
        } catch (Exception e) {
            toast("复制失败");
        }
    }

    /** 诊断：告诉用户到底抓到了什么，并能把源码发给开发者 */
    private void showDiag(final boolean fail) {
        String msg = (fail ? "没识别到课程。\n\n" : "")
                + "抓取情况：\n"
                + "· 页面文字：" + lastText.length() + " 字\n"
                + "· 整页 HTML：" + lastHtml.length() + " 字\n"
                + "· 内嵌框架：" + lastFrames + " 个\n"
                + "· 课表 JSON：" + (lastJson.length() > 20
                        ? "已抓到（" + lastJson.length() + " 字）" : "没抓到") + "\n"
                + "· 课表表格：" + (lastKb.length() > 0
                        ? "已找到（" + lastKb.length() + " 字）" : "未找到") + "\n"
                + "· 压缩成单行的表格：" + (lastKb2.length() > 0
                        ? "已生成（" + lastKb2.length() + " 字）" : "未生成") + "\n\n"
                + (fail
                        ? (lastText.length() < 120
                            ? "页面几乎是空的（" + lastText.length() + " 字），先确认已登录、且课表表格已经显示出来，再点 ②。\n\n"
                            : "常见原因：还停在登录页 / 课表要点“查询”才显示 / 表格用图片渲染。\n\n")
                          + "如果页面已经显示完整课表，请点“复制网页源码”，把它发给我，我按你学校的真实页面改解析。"
                        : "解析结果异常时，可复制源码发给我定位。");
        new AlertDialog.Builder(this)
                .setTitle(fail ? "没识别到课表" : "导入诊断")
                .setMessage(msg)
                .setPositiveButton("复制网页源码", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        copy(lastHtml, "已复制源码，发给开发者即可");
                    }
                })
                .setNeutralButton("复制页面文字", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        copy(lastText, "已复制页面文字");
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    /** evaluateJavascript 返回的是 JSON 字符串常量，去掉外层引号并反转义 */
    private static String unquote(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if ("null".equals(s)) return "";
        if (s.startsWith("\"") && s.endsWith("\"") && s.length() >= 2) {
            try {
                return new JSONArray("[" + s + "]").getString(0);
            } catch (Exception e) {
                return s.substring(1, s.length() - 1);
            }
        }
        return s;
    }

    private void deliverItems(ArrayList<HtmlImporter.Item> items) {
        ArrayList<Store.Course> list = new ArrayList<Store.Course>();
        for (HtmlImporter.Item it : items) {
            Store.Course c = new Store.Course(it.name, it.day,
                    Math.max(1, it.start), Math.max(it.start, it.end), it.weekSpec);
            c.teacher = it.teacher == null ? "" : it.teacher;
            c.room = it.room == null ? "" : it.room;
            c.note = it.note == null ? "" : it.note;
            c.color = Store.PALETTE[Math.abs(c.name.hashCode()) % Store.PALETTE.length];
            list.add(c);
        }
        deliverCourses(list);
    }

    private void deliverCourses(ArrayList<Store.Course> list) {
        JSONArray arr = new JSONArray();
        for (Store.Course c : list) arr.put(c.toJson());
        Intent data = new Intent();
        data.putExtra("courses", arr.toString());
        setResult(RESULT_OK, data);
        finish();
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
