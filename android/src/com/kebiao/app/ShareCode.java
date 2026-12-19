/*
 * 小课表 (Xiao Ke Biao)
 * Copyright (c) 2026 天窗tianchuang. All rights reserved.
 * Licensed under the PolyForm Noncommercial License 1.0.0.
 * 仅允许个人学习、研究等非商业用途，禁止任何商业使用。
 * https://polyformproject.org/licenses/noncommercial/1.0.0
 */
package com.kebiao.app;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * 分享码：把整张课表压成一段可复制的文字（KB1: 开头），
 * 通过微信/QQ 发给同学，对方粘贴进 App 就能直接得到同一张课表。
 */
public class ShareCode {

    public static final String PREFIX = "KB1:";

    public static final class Pack {
        public ArrayList<Store.Course> courses = new ArrayList<Store.Course>();
        public String term = "";
        public int totalWeeks = 0;
        public int periodsPerDay = 0;
        public boolean firstWeekOdd = true;
    }

    public static String encode(Store st) {
        try {
            JSONObject o = new JSONObject();
            o.put("v", 1);
            o.put("term", st.term);
            o.put("totalWeeks", st.totalWeeks);
            o.put("ppd", st.periodsPerDay);
            o.put("odd", st.firstWeekOdd);
            JSONArray arr = new JSONArray();
            for (int i = 0; i < st.courses.size(); i++) {
                Store.Course c = st.courses.get(i);
                JSONObject j = new JSONObject();
                j.put("n", c.name);
                if (c.teacher != null && c.teacher.length() > 0) j.put("t", c.teacher);
                if (c.room != null && c.room.length() > 0) j.put("r", c.room);
                j.put("w", c.weekSpec);
                j.put("d", c.day);
                j.put("s", c.start);
                j.put("e", c.end);
                arr.put(j);
            }
            o.put("c", arr);
            byte[] raw = o.toString().getBytes("UTF-8");
            Deflater def = new Deflater(9);
            def.setInput(raw);
            def.finish();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            while (!def.finished()) {
                int n = def.deflate(buf);
                if (n > 0) bos.write(buf, 0, n);
            }
            def.end();
            String b64 = Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
            return PREFIX + b64;
        } catch (Exception e) {
            return null;
        }
    }

    public static Pack decode(String code) {
        if (code == null) return null;
        String s = code.trim().replace("\n", "").replace("\r", "").replace(" ", "");
        if (s.startsWith(PREFIX)) s = s.substring(PREFIX.length());
        try {
            byte[] packed = Base64.decode(s, Base64.DEFAULT);
            Inflater inf = new Inflater();
            inf.setInput(packed);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n <= 0) break;
                bos.write(buf, 0, n);
            }
            inf.end();
            String json = new String(bos.toByteArray(), "UTF-8");
            JSONObject o = new JSONObject(json);
            Pack p = new Pack();
            p.term = o.optString("term", "");
            p.totalWeeks = o.optInt("totalWeeks", 0);
            p.periodsPerDay = o.optInt("ppd", 0);
            p.firstWeekOdd = o.optBoolean("odd", true);
            JSONArray arr = o.optJSONArray("c");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject j = arr.getJSONObject(i);
                    Store.Course c = new Store.Course();
                    c.name = j.optString("n", "");
                    c.teacher = j.optString("t", "");
                    c.room = j.optString("r", "");
                    c.weekSpec = j.optString("w", "1-16");
                    c.day = j.optInt("d", 1);
                    c.start = j.optInt("s", 1);
                    c.end = j.optInt("e", 1);
                    if (c.name != null && c.name.length() > 0) p.courses.add(c);
                }
            }
            return p.courses.isEmpty() ? null : p;
        } catch (Exception e) {
            return null;
        }
    }
}
