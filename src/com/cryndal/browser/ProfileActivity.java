package com.cryndal.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.net.Uri;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/** অফলাইন প্রোফাইল স্ক্রিন: নাম, avatar ছবি, পাসওয়ার্ড বাক্সের ব্যাকআপ ও রিস্টোর। */
public class ProfileActivity extends Activity {

    private static final String PREFS = "cryndal_browser";
    private static final String KEY_NAME = "profile_name";

    private static final int REQ_AVATAR = 4401;
    private static final int REQ_BACKUP = 4402;
    private static final int REQ_RESTORE = 4403;
    private static final int REQ_IMPORT = 4404;
    private static final int REQ_PW_BACKUP = 4405;
    private static final int REQ_PW_RESTORE = 4406;

    /** পাসফ্রেজ নেওয়ার পরে কোন কাজ চলবে */
    private static final int MODE_FULL_BACKUP = 1;
    private static final int MODE_FULL_RESTORE = 2;
    private static final int MODE_PW_BACKUP = 3;
    private static final int MODE_PW_RESTORE = 4;

    private SharedPreferences prefs;
    private boolean darkMode;
    private int cBg, cSurface, cSurface2, cText, cMuted, cAccent, cAccentSoft, cLine;
    private int cOnAccent, cOnAccentSoft, cAccent2;
    /** প্রোফাইলের নাম, খালি হলে "অতিথি" */
    private String name;
    private LinearLayout list;
    private ImageView avatar;
    private TextView nameView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        RefreshRate.apply(this);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        Lang.init(prefs);
        darkMode = themeIsDark();
        pickColors();

        if (Build.VERSION.SDK_INT >= 21) {
            Window w = getWindow();
            w.setStatusBarColor(cBg);
            w.setNavigationBarColor(cBg);
            int flags = 0;
            if (Build.VERSION.SDK_INT >= 23 && !darkMode) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            if (Build.VERSION.SDK_INT >= 26 && !darkMode) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            w.getDecorView().setSystemUiVisibility(flags);
        }
        getWindow().setBackgroundDrawable(new ColorDrawable(cBg));

        String n = prefs.getString(KEY_NAME, null);
        name = (n == null || n.isEmpty()) ? "অতিথি" : n;

        build();
    }

    private void pickColors() {
        Theme t = new Theme(this, darkMode);
        cBg = t.bg;
        cSurface = t.surface;
        cSurface2 = t.surface2;
        cText = t.text;
        cMuted = t.muted;
        cAccent = t.accent;
        cAccentSoft = t.accentSoft;
        cLine = t.line;
        cOnAccent = t.onAccent;
        cOnAccentSoft = t.onAccentSoft;
        cAccent2 = t.accent2;
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private int sp(float v) {
        return (int) (v * getResources().getDisplayMetrics().scaledDensity + 0.5f);
    }

    private GradientDrawable rounded(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private void ripple(View v) {
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        if (tv.resourceId != 0) v.setBackgroundResource(tv.resourceId);
    }

    /** সারির আইকন: res/drawable-এর ভেক্টর, পাওনা না গেলে খালি ভিউ */
    private View rowIcon(String key) {
        ImageView v = new ImageView(this);
        int id = getResources().getIdentifier("ic_" + key, "drawable", getPackageName());
        if (id != 0) {
            v.setImageResource(id);
            v.setColorFilter(cAccent);
        }
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return v;
    }

    private void rowBg(View v, boolean pressable) {
        GradientDrawable base = rounded(cSurface, 12);
        if (pressable) {
            int tint = Theme.withAlpha(cAccent, darkMode ? 0x38 : 0x24);
            v.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(tint), base, base));
        } else {
            v.setBackground(base);
        }
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(cBg);
        top.setPadding(dp(6), dp(10), dp(16), dp(10));

        FrameLayout backBox = new FrameLayout(this);
        backBox.setPadding(dp(8), dp(6), dp(8), dp(6));
        ImageView back = new ImageView(this);
        int backId = getResources().getIdentifier("ic_back", "drawable", getPackageName());
        if (backId != 0) {
            back.setImageResource(backId);
            back.setColorFilter(cText);
        }
        back.setScaleType(ImageView.ScaleType.FIT_CENTER);
        backBox.addView(back, new FrameLayout.LayoutParams(dp(24), dp(24)));
        backBox.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        top.addView(backBox);

        TextView title = new TextView(this);
        title.setText(Lang.t("প্রোফাইল"));
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(cText);
        top.addView(title);

        root.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(4), dp(12), dp(28));

        list.addView(profileCard());

        list.addView(section(Lang.t("ব্যাকআপ")));
        list.addView(row("download", Lang.t("সব কিছু ব্যাকআপ নিন"),
                Lang.t("সেটিংস, বুকমার্ক, ইতিহাস, পাসওয়ার্ড"), new Runnable() {
                    public void run() { createBackup(true); }
                }));
        list.addView(row("refresh", Lang.t("ব্যাকআপ ফিরিয়ে আনুন"),
                Lang.t("সব কিছু"), new Runnable() {
                    public void run() {
                        pickFile(REQ_RESTORE, "*/*", new String[]{"application/json",
                                "text/plain", "application/octet-stream"});
                    }
                }));

        list.addView(section(Lang.t("পাসওয়ার্ড")));
        list.addView(row("download", Lang.t("Chrome থেকে পাসওয়ার্ড আনুন"), null,
                new Runnable() {
                    public void run() { pickFile(REQ_IMPORT, "*/*",
                            new String[]{"text/csv", "text/comma-separated-values",
                                    "text/plain", "application/vnd.ms-excel"}); }
                }));
        list.addView(row("key", Lang.t("শুধু পাসওয়ার্ডের ব্যাকআপ"), null,
                new Runnable() {
                    public void run() { createBackup(false); }
                }));
        list.addView(row("refresh", Lang.t("শুধু পাসওয়ার্ড ফিরিয়ে আনুন"), null,
                new Runnable() {
                    public void run() {
                        pickFile(REQ_PW_RESTORE, "*/*", new String[]{"application/json",
                                "text/plain", "application/octet-stream"});
                    }
                }));
        list.addView(row("delete", Lang.t("সব পাসওয়ার্ড মুছুন"), null,
                new Runnable() {
                    public void run() { confirmClear(); }
                }));

        list.addView(section(Lang.t("অ্যাপ")));
        list.addView(row("settings", Lang.t("সেটিংস"), null,
                new Runnable() {
                    public void run() {
                        startActivity(new Intent(ProfileActivity.this, SettingsActivity.class));
                    }
                }));
        list.addView(row("info", Lang.t("সংস্করণ"), Updater.currentVersion(this), null));

        TextView note = new TextView(this);
        note.setText(Lang.t("ব্যাকআপ ফাইলে সেটিংস, বুকমার্ক, ইতিহাস, প্রিয় সাইট আর পাসওয়ার্ড সব থাকে, পাসফ্রেজ দিয়ে এনক্রিপ্ট করা।"));
        note.setTextSize(11);
        note.setTextColor(cMuted);
        LinearLayout noteWrap = new LinearLayout(this);
        noteWrap.setPadding(dp(12), dp(10), dp(12), dp(0));
        noteWrap.addView(note);
        list.addView(noteWrap);

        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        loadAvatar();
    }

    private View profileCard() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wrapLp.setMargins(dp(16), dp(8), dp(16), dp(16));
        wrap.setLayoutParams(wrapLp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackground(rounded(cSurface, 16));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        avatar = new ImageView(this);
        avatar.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        LinearLayout.LayoutParams avatarLp = new LinearLayout.LayoutParams(dp(72), dp(72));
        avatarLp.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(avatar, avatarLp);
        avatar.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickAvatar(); }
        });

        nameView = new TextView(this);
        nameView.setText(displayName());
        nameView.setTextSize(18);
        nameView.setTypeface(Typeface.DEFAULT_BOLD);
        nameView.setTextColor(cText);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLp.topMargin = dp(10);
        nameLp.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(nameView, nameLp);
        nameView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { rename(); }
        });

        TextView saved = new TextView(this);
        saved.setText(Lang.t("শুধু এই ফোনে সংরক্ষিত"));
        saved.setTextSize(11);
        saved.setTextColor(cMuted);
        LinearLayout.LayoutParams savedLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        savedLp.topMargin = dp(4);
        savedLp.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(saved, savedLp);

        wrap.addView(card);
        return wrap;
    }

    private TextView section(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(cMuted);
        t.setPadding(dp(8), dp(18), dp(8), dp(6));
        return t;
    }

    private View row(String icon, String label, String value, final Runnable action) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(14), dp(13), dp(14), dp(13));
        rowBg(box, action != null);

        box.addView(rowIcon(icon), new LinearLayout.LayoutParams(dp(26), dp(24)));

        TextView name = new TextView(this);
        name.setText(label);
        name.setTextSize(15);
        name.setTextColor(cText);
        name.setPadding(dp(14), 0, 0, 0);
        box.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (value != null) {
            TextView val = new TextView(this);
            val.setText(value);
            val.setTextSize(12);
            val.setTextColor(cMuted);
            box.addView(val);
        }

        if (action != null) {
            box.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { action.run(); }
            });
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(2);
        box.setLayoutParams(lp);
        return box;
    }

    // ---------------------------------------------------------------- avatar

    private File avatarFile() {
        return new File(getFilesDir(), "avatar.png");
    }

    private void pickAvatar() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_AVATAR);
    }

    private void loadAvatar() {
        File f = avatarFile();
        Bitmap b = null;
        if (f.exists()) {
            try { b = BitmapFactory.decodeFile(f.getAbsolutePath()); } catch (Exception ignored) { }
        }
        if (b != null) {
            avatar.setImageBitmap(b);
        } else {
            avatar.setImageBitmap(defaultAvatar());
        }
    }

    /** নামের প্রথম অক্ষরসহ.circle badge, 256x256 */
    /** নাম না দিলে ভাষা অনুযায়ী "অতিথি" / "Guest" */
    private String displayName() {
        return "অতিথি".equals(name) ? Lang.t("অতিথি") : name;
    }

    private Bitmap defaultAvatar() {        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(cAccentSoft);
        c.drawCircle(128f, 128f, 128f, p);
        String letter = displayName().substring(0, 1).toUpperCase(Locale.ROOT);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setColor(cOnAccentSoft);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(sp(30));
        t.setTextAlign(Paint.Align.CENTER);
        Paint.FontMetrics fm = t.getFontMetrics();
        float y = 128f - (fm.ascent + fm.descent) / 2f;
        c.drawText(letter, 128f, y, t);
        return b;
    }

    private Bitmap centerCropSquare(Bitmap src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int size = Math.min(w, h);
        return Bitmap.createBitmap(src, (w - size) / 2, (h - size) / 2, size, size);
    }

    /** স্কয়ার ছবিকে 256x256 গোলাকার ছবিতে রূপান্তর করে */
    private Bitmap circleBitmap(Bitmap src) {
        Bitmap out = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        BitmapShader shader = new BitmapShader(src, BitmapShader.TileMode.CLAMP, BitmapShader.TileMode.CLAMP);
        float scale = 256f / Math.min(src.getWidth(), src.getHeight());
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate((256f - src.getWidth() * scale) / 2f, (256f - src.getHeight() * scale) / 2f);
        shader.setLocalMatrix(m);
        paint.setShader(shader);
        canvas.drawCircle(128f, 128f, 128f, paint);
        return out;
    }

    private void saveAvatar(final Bitmap b) {
        final File f = avatarFile();
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(f);
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Exception ignored) { }
        finally {
            if (out != null) try { out.close(); } catch (Exception ignored) { }
        }
        runOnUiThread(new Runnable() {
            public void run() { if (!isFinishing()) avatar.setImageBitmap(b); }
        });
    }

    private void loadPickedAvatar(final Uri uri) {
        new Thread() {
            public void run() {
                InputStream in = null;
                Bitmap result = null;
                try {
                    in = getContentResolver().openInputStream(uri);
                    byte[] data = readFully(in);
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
                    int sample = 1;
                    while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) > 512) {
                        sample *= 2;
                    }
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = sample;
                    Bitmap src = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                    if (src != null) {
                        Bitmap square = centerCropSquare(src);
                        result = circleBitmap(square);
                        src.recycle();
                        square.recycle();
                    }
                } catch (Throwable ignored) { result = null; }
                finally {
                    if (in != null) try { in.close(); } catch (Exception ignored) { }
                }
                if (result != null) {
                    saveAvatar(result);
                } else {
                    runOnUiThread(new Runnable() {
                        public void run() { if (!isFinishing()) toast(Lang.t("ফাইলটা খোলা যায়নি")); }
                    });
                }
            }
        }.start();
    }

    private static byte[] readFully(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[8192];
        int n;
        while ((n = in.read(tmp)) != -1) buf.write(tmp, 0, n);
        return buf.toByteArray();
    }

    // ---------------------------------------------------------------- rename

    private void rename() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine();
        input.setMaxLines(1);
        input.setFilters(new InputFilter[] { new InputFilter.LengthFilter(40) });
        input.setHint(Lang.t("আপনার নাম"));
        input.setText(name);
        new AlertDialog.Builder(this)
                .setTitle(Lang.t("নাম বদলান"))
                .setView(input)
                .setPositiveButton(Lang.t("সেভ"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String n = input.getText().toString().trim();
                        if (n.isEmpty()) return;
                        name = n;
                        prefs.edit().putString(KEY_NAME, n).apply();
                        nameView.setText(n);
                        loadAvatar();
                    }
                })
                .setNegativeButton(Lang.t("বাতিল"), null)
                .show();
    }

    // ---------------------------------------------------------------- picker

    private void pickFile(final int req, String type, String[] mimeTypes) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(type);
        if (mimeTypes != null) i.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes);
        startActivityForResult(i, req);
    }

    private void createBackup(boolean full) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, full ? fullBackupName() : "cryndal-passwords-backup.json");
        startActivityForResult(i, full ? REQ_BACKUP : REQ_PW_BACKUP);
    }

    /** cryndal-backup-2026-12-04.json */
    private String fullBackupName() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        return String.format(Locale.US, "cryndal-backup-%04d-%02d-%02d.json",
                cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1,
                cal.get(java.util.Calendar.DAY_OF_MONTH));
    }

    // ---------------------------------------------------------------- passphrase

    private void askPassphrase(final Uri uri, final int mode) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint(Lang.t("পাসফ্রেজ (কমপক্ষে ৪ অক্ষর)"));
        input.setSingleLine();
        new AlertDialog.Builder(this)
                .setTitle(Lang.t("পাসফ্রেজ"))
                .setView(input)
                .setPositiveButton(Lang.t("ঠিক আছে"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String pass = input.getText().toString();
                        if (pass.length() < 4) {
                            toast(Lang.t("কমপক্ষে ৪ অক্ষর লিখুন"));
                            return;
                        }
                        if (mode == MODE_FULL_BACKUP || mode == MODE_PW_BACKUP) {
                            runBackup(uri, pass, mode == MODE_FULL_BACKUP);
                        } else {
                            runRestore(uri, pass, mode == MODE_FULL_RESTORE);
                        }
                    }
                })
                .setNegativeButton(Lang.t("বাতিল"), null)
                .show();
    }

    // ---------------------------------------------------------------- backup / restore / import

    private void runBackup(final Uri uri, final String pass, final boolean full) {
        new Thread() {
            public void run() {
                OutputStream out = null;
                try {
                    out = getContentResolver().openOutputStream(uri);
                    if (full) Backup.save(ProfileActivity.this, out, pass);
                    else Creds.backup(ProfileActivity.this, out, pass);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (!isFinishing()) toast(Lang.t("ব্যাকআপ সেভ হয়েছে"));
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (!isFinishing()) toast(Lang.t("ব্যাকআপ করা যায়নি"));
                        }
                    });
                } finally {
                    if (out != null) try { out.close(); } catch (Exception ignored) { }
                }
            }
        }.start();
    }

    private void runRestore(final Uri uri, final String pass, final boolean full) {
        new Thread() {
            public void run() {
                InputStream in = null;
                try {
                    in = getContentResolver().openInputStream(uri);
                    if (full) {
                        final int[] n = Backup.restore(ProfileActivity.this, in, pass);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (!isFinishing()) afterFullRestore(n);
                            }
                        });
                    } else {
                        final int n = Creds.restore(ProfileActivity.this, in, pass);
                        runOnUiThread(new Runnable() {
                            public void run() {
                                if (!isFinishing()) toast(Lang.t("পাসওয়ার্ড ফিরে এসেছে") + ": " + n);
                            }
                        });
                    }
                } catch (Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (!isFinishing()) toast(Lang.t("পাসফ্রেজ ভুল বা ফাইলটি পড়া যায়নি"));
                        }
                    });
                } finally {
                    if (in != null) try { in.close(); } catch (Exception ignored) { }
                }
            }
        }.start();
    }

    /** পুরো ব্যাকআপ ফিরলে অ্যাপ নতুন করে খোলে, নইলে পুরনো সেটিংস পর্দায় থেকে যায় */
    private void afterFullRestore(int[] n) {
        String msg = Lang.t("ফিরে এসেছে — পাসওয়ার্ড ") + n[0]
                + Lang.t(", বুকমার্ক ") + n[1] + Lang.t(", ইতিহাস ") + n[2];
        toast(msg);
        new AlertDialog.Builder(this)
                .setTitle(Lang.t("ব্যাকআপ ফিরিয়ে আনা হয়েছে"))
                .setMessage(Lang.t("অ্যাপটা এখন নতুন করে খুলবে।"))
                .setPositiveButton(Lang.t("ঠিক আছে"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { relaunch(); }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    public void onCancel(DialogInterface d) { relaunch(); }
                })
                .show();
    }

    private void relaunch() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    private void runImport(final Uri uri) {
        new Thread() {
            public void run() {
                InputStream in = null;
                try {
                    in = getContentResolver().openInputStream(uri);
                    final int n = Creds.importChromeCsv(ProfileActivity.this, in);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (!isFinishing()) toast(Lang.t("পাসওয়ার্ড আনা হয়েছে") + ": " + n);
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (!isFinishing()) toast(Lang.t("ফাইলটি পড়া যায়নি"));
                        }
                    });
                } finally {
                    if (in != null) try { in.close(); } catch (Exception ignored) { }
                }
            }
        }.start();
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle(Lang.t("সব পাসওয়ার্ড মুছুন"))
                .setMessage(Lang.t("এটা ফিরিয়ে আনা যাবে না।"))
                .setPositiveButton(Lang.t("মুছুন"), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        Creds.clear(ProfileActivity.this);
                        toast(Lang.t("মুছে ফেলা হয়েছে"));
                        build();
                    }
                })
                .setNegativeButton(Lang.t("না"), null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        Uri uri = data == null ? null : data.getData();
        if (requestCode == REQ_AVATAR) {
            if (resultCode == RESULT_OK && uri != null) loadPickedAvatar(uri);
            return;
        }
        if (requestCode == REQ_BACKUP || requestCode == REQ_RESTORE || requestCode == REQ_IMPORT
                || requestCode == REQ_PW_BACKUP || requestCode == REQ_PW_RESTORE) {
            if (resultCode == RESULT_OK && uri != null) {
                if (requestCode == REQ_BACKUP) askPassphrase(uri, MODE_FULL_BACKUP);
                else if (requestCode == REQ_RESTORE) askPassphrase(uri, MODE_FULL_RESTORE);
                else if (requestCode == REQ_PW_BACKUP) askPassphrase(uri, MODE_PW_BACKUP);
                else if (requestCode == REQ_PW_RESTORE) askPassphrase(uri, MODE_PW_RESTORE);
                else runImport(uri);
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    private boolean themeIsDark() {
        String t = prefs.getString("theme", null);
        if (t == null) {
            t = prefs.getBoolean("forcedark", false) ? "force"
                    : (prefs.getBoolean("dark", false) ? "dark" : "system");
            prefs.edit().putString("theme", t).apply();
        }
        if ("force".equals(t) || "dark".equals(t)) return true;
        if ("light".equals(t)) return false;
        return (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private void toast(final String s) {
        runOnUiThread(new Runnable() {
            public void run() {
                if (!isFinishing()) Toast.makeText(ProfileActivity.this, s, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
