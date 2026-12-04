package com.cryndal.browser;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Offline password vault for the browser.
 * Entries are kept as a JSON array under the "entries" key of the
 * app-private "cryndal_vault" SharedPreferences file:
 * [{"h":"host","u":"user","p":"pass","t":millis}]
 * Restore backups are protected with PBKDF2 + AES-GCM encryption.
 */
public final class Creds {

    private static final String PREFS = "cryndal_vault";
    /** পুরনো প্লেইন JSON — শুধু মাইগ্রেশনের জন্য পড়া হয়, তারপর মুছে যায় */
    private static final String KEY = "entries";
    /** এনক্রিপ্ট করা আধার (v1:<base64 iv+ciphertext>) */
    private static final String BLOB = "blob";
    private static final String BLOB_TAG = "v1:";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String KS_ALIAS = "cryndal_vault_key";
    private static final int MAX_ENTRIES = 2000;
    private static final int PBKDF2_ITER = 120000;
    private static final int PBKDF2_KEY_BITS = 256;
    private static final int GCM_TAG_BITS = 128;
    private static final int IV_BYTES = 12;
    private static final int SALT_BYTES = 16;

    private Creds() { }

    public static final class Entry {
        public String id;      // host + "|" + user
        public String host;    // normalized
        public String user;
        public String pass;
        public long updated;   // System.currentTimeMillis()
        public Entry() { }
    }

    /** Normalizes host extracted from a URL. Returns null for non-http(s) or unparsable input. */
    public static String hostOf(String url) {
        if (url == null) return null;
        url = url.trim();
        if (url.isEmpty()) return null;
        try {
            URL u = new URL(url);
            String proto = u.getProtocol();
            if (!"http".equalsIgnoreCase(proto) && !"https".equalsIgnoreCase(proto)) return null;
            String h = u.getHost();
            if (h == null || h.isEmpty()) return null;
            return normalize(h);
        } catch (Exception e) {
            return null;
        }
    }

    /** Normalizes a host: lowercase, drop scheme/path/port/"www.". Also accepts a bare host. */
    private static String normalize(String host) {
        if (host == null) return null;
        int scheme = host.indexOf("://");
        if (scheme >= 0) host = host.substring(scheme + 3);
        for (int i = 0; i < host.length(); i++) {
            char ch = host.charAt(i);
            if (ch == '/' || ch == '?' || ch == '#') {
                host = host.substring(0, i);
                break;
            }
        }
        if (host.indexOf('[') < 0) {
            int port = host.lastIndexOf(":");
            if (port >= 0) {
                String p = host.substring(port + 1);
                // ডিফল্ট পোর্ট বাদ; অন্য পোর্ট (যেমন :8080) হোস্টের সাথে থাকে
                if ("80".equals(p) || "443".equals(p)) host = host.substring(0, port);
            }
        }
        host = host.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("www.")) host = host.substring(4);
        if (host.isEmpty()) return null;
        return host;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, 0);
    }

    /* ---------- আধার এনক্রিপশন: Android Keystore-এর AES-256-GCM ---------- */

    /** Keystore-এ রাখা কী; প্রথম বারে বানানো হয়, অ্যাপের বাইরে কেউ পড়তে পারে না */
    private static SecretKey vaultKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(KS_ALIAS)) {
            KeyStore.Entry en = ks.getEntry(KS_ALIAS, null);
            if (en instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) en).getSecretKey();
            }
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        kg.init(new KeyGenParameterSpec.Builder(KS_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    /** v1:<base64(iv||ciphertext)> — কী না বানালে null */
    private static String seal(String plain) {
        if (Build.VERSION.SDK_INT < 23) return null;
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, vaultKey());
            byte[] iv = c.getIV();
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return BLOB_TAG + Base64.encodeToString(out, Base64.NO_WRAP);
        } catch (Throwable t) {
            return null;
        }
    }

    /** খুলতে না পারলে null (কী মুছে গেলে বা অন্য ফোনে ফাইল কপি হলে) */
    private static String unseal(String blob) {
        if (blob == null || !blob.startsWith(BLOB_TAG)) return null;
        try {
            byte[] all = Base64.decode(blob.substring(BLOB_TAG.length()), Base64.NO_WRAP);
            if (all.length < 13) return null;
            byte[] iv = new byte[12];
            System.arraycopy(all, 0, iv, 0, 12);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, vaultKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] pt = c.doFinal(all, 12, all.length - 12);
            return new String(pt, StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return null;
        }
    }

    private static List<Entry> parse(String json) {
        List<Entry> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            Object o = new JSONTokener(json).nextValue();
            if (!(o instanceof JSONArray)) return out;
            JSONArray arr = (JSONArray) o;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject ob = arr.optJSONObject(i);
                if (ob == null) continue;
                Entry e = new Entry();
                e.host = ob.optString("h", "");
                e.user = ob.optString("u", "");
                e.pass = ob.optString("p", "");
                e.updated = ob.optLong("t", 0);
                e.id = e.host + "|" + e.user;
                out.add(e);
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** Reads all entries. Corrupt or missing data yields an empty list, never throws. */
    private static List<Entry> read(Context c) {
        SharedPreferences p = prefs(c);
        String blob = p.getString(BLOB, null);
        if (blob != null && !blob.isEmpty()) {
            String json = unseal(blob);
            if (json != null) return parse(json);
        }
        // পুরনো প্লেইন আধার: পড়ে সঙ্গে সঙ্গে এনক্রিপ্ট করে রেখে দিই
        String plain = p.getString(KEY, null);
        if (plain != null && !plain.isEmpty()) {
            List<Entry> out = parse(plain);
            if (!out.isEmpty()) {
                write(c, out);
            } else {
                p.edit().remove(KEY).apply();
            }
            return out;
        }
        return new ArrayList<>();
    }

    /** পাসওয়ার্ড সত্যিই এনক্রিপ্ট করা আছে কি না (সেটিংসে দেখানোর জন্য) */
    public static boolean isEncrypted(Context c) {
        String blob = prefs(c).getString(BLOB, null);
        return blob != null && blob.startsWith(BLOB_TAG);
    }

    private static void write(Context c, List<Entry> all) {
        JSONArray arr = new JSONArray();
        for (Entry e : all) {
            try {
                JSONObject o = new JSONObject();
                o.put("h", e.host == null ? "" : e.host);
                o.put("u", e.user == null ? "" : e.user);
                o.put("p", e.pass == null ? "" : e.pass);
                o.put("t", e.updated);
                arr.put(o);
            } catch (JSONException ex) {
                throw new IllegalStateException("cannot serialize entry", ex);
            }
        }
        SharedPreferences.Editor ed = prefs(c).edit().remove(KEY);
        String json = arr.toString();
        String blob = seal(json);
        if (blob != null) {
            ed.putString(BLOB, blob);
        } else {
            // API 23-এর নিচে Keystore AES নেই: তখন প্লেইন রাখা ছাড়া উপায় নেই
            ed.putString(KEY, json);
        }
        ed.apply();
    }

    /** Returns entries newest first. */
    public static List<Entry> list(Context c) {
        List<Entry> all = read(c);
        all.sort((a, b) -> Long.compare(b.updated, a.updated));
        return all;
    }

    /** Exact host match first, else subdomain match either way; most recently updated wins. */
    public static Entry find(Context c, String host) {
        if (host == null) return null;
        String h = normalize(host);
        if (h == null) return null;
        List<Entry> all = list(c);
        Entry bestSub = null;
        for (Entry e : all) {
            if (h.equals(e.host)) return e;            // list is newest first, so first match is newest
            if (e.host.endsWith("." + h) || h.endsWith("." + e.host)) {
                if (bestSub == null) bestSub = e;
            }
        }
        return bestSub;
    }

    /** Replaces an entry with the same host+user, otherwise adds one.
     * Host and user are trimmed; password is kept exactly as given.
     * Keeps at most MAX_ENTRIES entries, dropping the oldest. */
    public static void save(Context c, String host, String user, String pass) {
        String h = normalize(host);
        if (h == null) return;
        String u = user == null ? "" : user.trim();
        String p = pass == null ? "" : pass;
        long t = System.currentTimeMillis();
        List<Entry> all = read(c);
        for (Entry e : all) {
            if (h.equals(e.host) && u.equals(e.user)) {
                e.pass = p;
                e.updated = t;
                e.id = h + "|" + u;
                write(c, all);
                return;
            }
        }
        Entry e = new Entry();
        e.id = h + "|" + u;
        e.host = h;
        e.user = u;
        e.pass = p;
        e.updated = t;
        all.add(e);
        if (all.size() > MAX_ENTRIES) {
            all.sort((a, b) -> Long.compare(a.updated, b.updated));
            all = new ArrayList<>(all.subList(all.size() - MAX_ENTRIES, all.size()));
        }
        write(c, all);
    }

    public static void remove(Context c, String id) {
        if (id == null) return;
        List<Entry> all = read(c);
        boolean changed = false;
        Iterator<Entry> it = all.iterator();
        while (it.hasNext()) {
            if (id.equals(it.next().id)) {
                it.remove();
                changed = true;
            }
        }
        if (changed) write(c, all);
    }

    public static int count(Context c) {
        return read(c).size();
    }

    public static void clear(Context c) {
        prefs(c).edit().remove(KEY).apply();
    }

    private static String field(String[] row, int idx) {
        return idx >= 0 && idx < row.length ? row[idx] : null;
    }

    /** Parses Chrome's password export CSV (name,url,username,password,note).
     * Real state machine: quoted fields may contain commas and newlines,
     * CRLF or LF line endings, optional UTF-8 BOM. */
    public static int importChromeCsv(Context c, InputStream in) throws IOException {
        if (in == null) return 0;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[8192];
        int n;
        while ((n = in.read(tmp)) != -1) buf.write(tmp, 0, n);
        String csv = new String(buf.toByteArray(), StandardCharsets.UTF_8);
        if (csv.startsWith("\uFEFF")) csv = csv.substring(1);
        List<String[]> rows = parseCsv(csv);
        if (rows.isEmpty()) return 0;
        String[] header = rows.get(0);
        int urlIdx = -1, userIdx = -1, passIdx = -1;
        for (int i = 0; i < header.length; i++) {
            String col = header[i].trim();
            if (col.equalsIgnoreCase("url")) urlIdx = i;
            else if (col.equalsIgnoreCase("username")) userIdx = i;
            else if (col.equalsIgnoreCase("password")) passIdx = i;
        }
        if (urlIdx < 0 || passIdx < 0) return 0;
        int count = 0;
        for (int i = 1; i < rows.size(); i++) {
            String[] row = rows.get(i);
            String url = field(row, urlIdx);
            String pass = field(row, passIdx);
            if (url == null || url.isEmpty() || pass == null || pass.isEmpty()) continue;
            String h = hostOf(url);
            if (h == null) continue;
            String u = field(row, userIdx);
            if (u == null) u = "";
            save(c, h, u, pass);
            count++;
        }
        return count;
    }

    private static List<String[]> parseCsv(String csv) {
        List<String[]> rows = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        int i = 0, len = csv.length();
        while (i < len) {
            char ch = csv.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && csv.charAt(i + 1) == '"') {
                        cur.append('"');
                        i += 2;
                        continue;
                    }
                    inQuotes = false;
                    i++;
                    continue;
                }
                cur.append(ch);
                i++;
                continue;
            }
            if (ch == '"') {
                inQuotes = true;
                i++;
                continue;
            }
            if (ch == ',') {
                fields.add(cur.toString());
                cur.setLength(0);
                i++;
                continue;
            }
            if (ch == '\r') {
                fields.add(cur.toString());
                cur.setLength(0);
                rows.add(fields.toArray(new String[0]));
                fields = new ArrayList<>();
                if (i + 1 < len && csv.charAt(i + 1) == '\n') i++;
                i++;
                continue;
            }
            if (ch == '\n') {
                fields.add(cur.toString());
                cur.setLength(0);
                rows.add(fields.toArray(new String[0]));
                fields = new ArrayList<>();
                i++;
                continue;
            }
            cur.append(ch);
            i++;
        }
        if (cur.length() > 0 || !fields.isEmpty()) {
            fields.add(cur.toString());
            rows.add(fields.toArray(new String[0]));
        }
        return rows;
    }

    /** Writes all entries as an encrypted JSON backup to out. */
    public static void backup(Context c, OutputStream out, String passphrase) throws Exception {
        writeWrapped(out, "passwords", exportArray(c), passphrase);
    }

    /** সব এন্ট্রি JSON অ্যারেতে — পুরো ব্যাকআপেও এটাই ব্যবহার হয় */
    static JSONArray exportArray(Context c) {
        List<Entry> all = list(c);
        JSONArray arr = new JSONArray();
        for (Entry e : all) {
            try {
                JSONObject o = new JSONObject();
                o.put("h", e.host == null ? "" : e.host);
                o.put("u", e.user == null ? "" : e.user);
                o.put("p", e.pass == null ? "" : e.pass);
                o.put("t", e.updated);
                arr.put(o);
            } catch (JSONException ignored) { }
        }
        return arr;
    }

    /** passphrase দিয়ে এনক্রিপ্ট করে র্যাপার JSON লিখে দেয় (পাসওয়ার্ড আর পুরো ব্যাকআপ দুটোই) */
    static void writeWrapped(OutputStream out, String kind, Object payload, String passphrase)
            throws Exception {
        byte[] json = payload.toString().getBytes(StandardCharsets.UTF_8);
        SecureRandom rnd = new SecureRandom();
        byte[] salt = new byte[SALT_BYTES];
        byte[] iv = new byte[IV_BYTES];
        rnd.nextBytes(salt);
        rnd.nextBytes(iv);
        SecretKeyFactory fac = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
        PBEKeySpec spec = new PBEKeySpec(
                (passphrase == null ? "" : passphrase).toCharArray(), salt, PBKDF2_ITER, PBKDF2_KEY_BITS);
        SecretKey raw = fac.generateSecret(spec);
        SecretKey key = new SecretKeySpec(raw.getEncoded(), "AES");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] enc = cipher.doFinal(json);
        JSONObject wrap = new JSONObject();
        wrap.put("app", "cryndal-browser");
        wrap.put("kind", kind);
        wrap.put("v", 1);
        wrap.put("kdf", "PBKDF2WithHmacSHA1");
        wrap.put("iter", PBKDF2_ITER);
        wrap.put("salt", Base64.encodeToString(salt, Base64.NO_WRAP));
        wrap.put("iv", Base64.encodeToString(iv, Base64.NO_WRAP));
        wrap.put("data", Base64.encodeToString(enc, Base64.NO_WRAP));
        out.write(wrap.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /** র্যাপার খুলে ভেতরের JSON (অ্যারে বা অবজেক্ট) ফেরে; passphrase ভুল হলে GeneralSecurityException */
    static Object readWrapped(InputStream in, String passphrase) throws Exception {
        if (in == null) throw new IllegalArgumentException("no input stream");
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[8192];
        int n;
        while ((n = in.read(tmp)) != -1) buf.write(tmp, 0, n);
        String text = new String(buf.toByteArray(), StandardCharsets.UTF_8);
        JSONObject wrap;
        try {
            wrap = new JSONObject(new JSONTokener(text));
        } catch (JSONException e) {
            throw new IllegalArgumentException("corrupt backup file", e);
        }
        if (!"cryndal-browser".equals(wrap.optString("app", null))) {
            throw new IllegalArgumentException("unknown backup format");
        }
        Object ver = wrap.opt("v");
        if (!(ver instanceof Number) || ((Number) ver).intValue() != 1) {
            throw new IllegalArgumentException("unknown backup format");
        }
        byte[] salt = Base64.decode(wrap.optString("salt", ""), Base64.NO_WRAP);
        byte[] iv = Base64.decode(wrap.optString("iv", ""), Base64.NO_WRAP);
        byte[] enc = Base64.decode(wrap.optString("data", ""), Base64.NO_WRAP);
        String decrypted;
        try {
            SecretKeyFactory fac = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
            PBEKeySpec spec = new PBEKeySpec(
                    (passphrase == null ? "" : passphrase).toCharArray(), salt, PBKDF2_ITER, PBKDF2_KEY_BITS);
            SecretKey raw = fac.generateSecret(spec);
            SecretKey key = new SecretKeySpec(raw.getEncoded(), "AES");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
            decrypted = new String(cipher.doFinal(enc), StandardCharsets.UTF_8);
        } catch (java.security.GeneralSecurityException e) {
            throw new java.security.GeneralSecurityException(
                    "wrong passphrase or corrupt backup file", e);
        }
        try {
            Object o = new JSONTokener(decrypted).nextValue();
            if (!(o instanceof JSONArray) && !(o instanceof JSONObject)) {
                throw new JSONException("not a JSON value");
            }
            return o;
        } catch (JSONException e) {
            throw new IllegalArgumentException("corrupt backup data", e);
        }
    }

    /** ব্যাকআপের এন্ট্রিগুলো বর্তমানের সাথে মেলায় (নতুন timestamp জেতে)।
     *  কিছু না বদলে ফেরে যোগ/বদল হওয়া এন্ট্রির সংখ্যা। */
    static int mergeArray(Context c, JSONArray arr) {
        List<Entry> all = read(c);
        int added = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject ob = arr.optJSONObject(i);
            if (ob == null) continue;
            String h = ob.optString("h", "");
            String u = ob.optString("u", "");
            String p = ob.optString("p", "");
            long t = ob.optLong("t", 0);
            boolean found = false;
            for (Entry e : all) {
                if (h.equals(e.host) && u.equals(e.user)) {
                    // পুরোনো ব্যাকআপ নতুন পাসওয়ার্ড মুছে দেবে না
                    if (t >= e.updated) {
                        e.pass = p;
                        e.updated = t;
                    }
                    e.id = h + "|" + u;
                    found = true;
                    break;
                }
            }
            if (!found) {
                Entry e = new Entry();
                e.id = h + "|" + u;
                e.host = h;
                e.user = u;
                e.pass = p;
                e.updated = t;
                all.add(e);
            }
            added++;
        }
        if (all.size() > MAX_ENTRIES) {
            all.sort((a, b) -> Long.compare(a.updated, b.updated));
            all = new ArrayList<>(all.subList(all.size() - MAX_ENTRIES, all.size()));
        }
        write(c, all);
        return added;
    }

    /** Restores an encrypted backup, merging into existing entries.
     * Existing entries are untouched until decryption succeeds.
     * Returns the number of entries added or updated. */
    public static int restore(Context c, InputStream in, String passphrase) throws Exception {
        Object o = readWrapped(in, passphrase);
        if (o instanceof JSONObject) {
            // পুরো ব্যাকআপ ফাইলে দেওয়া হলেও শুধু পাসওয়ার্ডগুলো তুলে নিই
            JSONArray vault = ((JSONObject) o).optJSONArray("vault");
            return vault == null ? 0 : mergeArray(c, vault);
        }
        if (!(o instanceof JSONArray)) throw new IllegalArgumentException("unknown backup format");
        return mergeArray(c, (JSONArray) o);
    }
}
