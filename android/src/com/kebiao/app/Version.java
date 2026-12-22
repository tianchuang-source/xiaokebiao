/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import java.util.ArrayList;

/** 版本号比较（纯 Java，方便在电脑上直接测） */
public class Version {

    /** "v1.2.0" / "1.2" / "1.2.0-beta3" -> {1,2,0} / {1,2} / {1,2,0,3} */
    public static int[] nums(String v) {
        if (v == null || v.length() == 0) return new int[0];
        ArrayList<Integer> out = new ArrayList<Integer>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < v.length(); i++) {
            char ch = v.charAt(i);
            if (ch >= '0' && ch <= '9') {
                cur.append(ch);
            } else if (cur.length() > 0) {
                out.add(toInt(cur.toString()));
                cur.setLength(0);
            }
        }
        if (cur.length() > 0) out.add(toInt(cur.toString()));
        int[] a = new int[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    private static int toInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return 0;   // 超长数字串等异常当成 0，不让它把比较搞崩
        }
    }

    /** 远端版本是否比本机新；认不出来时不提示更新（宁可少提示，也不要误报） */
    public static boolean isNewer(String remote, String local) {
        int[] r = nums(remote), l = nums(local);
        if (r.length == 0) return false;
        int n = Math.max(r.length, l.length);
        for (int i = 0; i < n; i++) {
            int a = i < r.length ? r[i] : 0;
            int b = i < l.length ? l[i] : 0;
            if (a != b) return a > b;
        }
        return false;
    }

    /** "v1.1" -> "1.1"（没数字就原样返回） */
    public static String plain(String tag) {
        if (tag == null) return "";
        String t = tag.trim();
        int i = 0;
        while (i < t.length() && !(t.charAt(i) >= '0' && t.charAt(i) <= '9')) i++;
        return i >= t.length() ? t : t.substring(i);
    }
}
