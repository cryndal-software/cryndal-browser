package com.cryndal.browser;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Iterator;
import java.util.Map;

/**
 * পুরো অ্যাপের ব্যাকআপ: সেটিংস, বুকমার্ক, ইতিহাস, প্রিয় সাইট, প্রোফাইল,
 * avatar আর পাসওয়ার্ড — সব এক ফাইলে, পাসফ্রেজ দিয়ে এনক্রিপ্ট করা।
 * ফরম্যাট: Creds.writeWrapped-এর র্যাপার, ভেতরে {"prefs":{...},"vault":[...],"avatar":"..."}।
 */
public final class Backup {

    private static final String PREFS = "cryndal_browser";
    private static final long MAX_AVATAR = 2L * 1024 * 1024;

    private Backup() { }

    /** সব কিছু লিখে দেয়। kind "full" — পুরনো শুধু-পাসওয়ার্ড ব্যাকআপও রিস্টোর হয়। */
    public static void save(Context c, OutputStream out, String passphrase) throws Exception {
        JSONObject payload = new JSONObject();
        JSONObject settings = new JSONObject();
        Map<String, ?> all = prefs(c).getAll();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            Object v = e.getValue();
            // SharedPreferences-এ শুধু এই ধরনগুলোই থাকে; StringSet বাদ (অ্যাপে ব্যবহার নেই)
            if (v instanceof Boolean || v instanceof Integer || v instanceof Long
                    || v instanceof Float || v instanceof String) {
                settings.put(e.getKey(), v);
            }
        }
        payload.put("prefs", settings);
        payload.put("vault", Creds.exportArray(c));
        File avatar = avatarFile(c);
        if (avatar.exists() && avatar.length() > 0 && avatar.length() <= MAX_AVATAR) {
            byte[] data = readFile(avatar);
            if (data != null) payload.put("avatar", Base64.encodeToString(data, Base64.NO_WRAP));
        }
        Creds.writeWrapped(out, "full", payload, passphrase);
    }

    /** ব্যাকআপ ফিরিয়ে আনে। পুরনো শুধু-পাসওয়ার্ড ফাইলও চলে।
     *  ফেরে {পাসওয়ার্ড, বুকমার্ক, ইতিহাস} — পাসফ্রেজ ভুল হলে exception। */
    public static int[] restore(Context c, InputStream in, String passphrase) throws Exception {
        Object o = Creds.readWrapped(in, passphrase);
        if (o instanceof JSONArray) {
            // পুরনো ফরম্যাট: শুধু পাসওয়ার্ডের অ্যারে
            return new int[]{Creds.mergeArray(c, (JSONArray) o), 0, 0};
        }
        if (!(o instanceof JSONObject)) throw new IllegalArgumentException("unknown backup format");
        JSONObject payload = (JSONObject) o;

        JSONObject settings = payload.optJSONObject("prefs");
        if (settings != null) {
            SharedPreferences.Editor ed = prefs(c).edit();
            Iterator<String> keys = settings.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                Object v = settings.opt(k);
                if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
                else if (v instanceof Integer) ed.putInt(k, (Integer) v);
                else if (v instanceof Long) ed.putLong(k, (Long) v);
                else if (v instanceof Number) ed.putLong(k, ((Number) v).longValue());
                else if (v != null) ed.putString(k, String.valueOf(v));
            }
            ed.apply();
        }

        JSONArray vault = payload.optJSONArray("vault");
        int passwords = vault == null ? 0 : Creds.mergeArray(c, vault);

        String avatar = payload.optString("avatar", null);
        if (avatar != null && avatar.length() > 0) {
            try {
                byte[] data = Base64.decode(avatar, Base64.NO_WRAP);
                if (data != null && data.length > 0 && data.length <= MAX_AVATAR) {
                    FileOutputStream fo = new FileOutputStream(avatarFile(c));
                    try {
                        fo.write(data);
                    } finally {
                        fo.close();
                    }
                }
            } catch (Exception ignored) { }
        }

        return new int[]{passwords, countIn(settings, "bookmarks"), countIn(settings, "history")};
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, 0);
    }

    private static File avatarFile(Context c) {
        return new File(c.getFilesDir(), "avatar.png");
    }

    /** "bookmarks"/"history"-র JSON অ্যারের দৈর্ঘ্য */
    private static int countIn(JSONObject settings, String key) {
        if (settings == null) return 0;
        try {
            String raw = settings.optString(key, "");
            if (raw.isEmpty()) return 0;
            JSONArray arr = new JSONArray(raw);
            return arr.length();
        } catch (Exception e) {
            return 0;
        }
    }

    private static byte[] readFile(File f) {
        InputStream in = null;
        try {
            in = new FileInputStream(f);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[8192];
            int n;
            while ((n = in.read(tmp)) != -1) buf.write(tmp, 0, n);
            return buf.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) { }
        }
    }
}
