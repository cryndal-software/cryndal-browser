package com.cryndal.browser;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;
import java.util.Locale;
/** ফোনে রাখা পাসওয়ার্ডের তালিকা, সম্পূর্ণ অফলাইন। */
public class PasswordsActivity extends Activity {
    private static final String PREFS = "cryndal_browser";
    private static final int REQ_IMPORT = 4501;
    private SharedPreferences prefs;
    private boolean darkMode;
    private int cBg, cSurface, cText, cMuted, cAccent;
    private LinearLayout list;
    private TextView title;
    /** ফোনের লক খুলেছে কি না */
    private boolean unlocked;
    /** লক চাওয়া বাকি আছে কি না */
    private boolean lockPending;
    /** কখন অ্যাপ ছেড়েছিলেন (ফিরে এসে আবার লক চাওয়ার জন্য) */
    private long leftAt;

    @Override
    protected void onPause() {
        super.onPause();
        if (unlocked) leftAt = System.currentTimeMillis();
    }
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        Lang.init(prefs);
        darkMode = themeIsDark();
        pickColors();
        if (Build.VERSION.SDK_INT >= 21) {
            android.view.Window w = getWindow();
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
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(cBg));
        RefreshRate.apply(this);
        // পাসওয়ার্ড দেখার আগে ফোনের লক — লক না খুলে কিছুই দেখানো হয় না
        if (!Lock.hasLock(this) || (savedInstanceState != null
                && savedInstanceState.getBoolean("unlocked", false))) {
            build();
            return;
        }
        setContentView(gateView());
        lockPending = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // এক মিনিটের বেশি অন্য অ্যাপে থাকলে ফিরে এসে আবার লক চাই
        if (unlocked && leftAt > 0 && System.currentTimeMillis() - leftAt > 60000) {
            unlocked = false;
            setContentView(gateView());
            lockPending = true;
        }
        leftAt = 0;
        // যাচাই উইন্ডো খোলার সবচেয়ে নিরাপদ সময় onResume
        if (!lockPending) return;
        lockPending = false;
        Lock.run(this, new Runnable() {
            public void run() {
                unlocked = true;
                build();
            }
        }, new Runnable() {
            public void run() { finish(); }
        });
    }

    /** লক যাচাই চলার সময় দেখানোর মতো ফাঁকা পর্দা */
    private View gateView() {
        TextView t = new TextView(this);
        t.setText(Lang.t("ফোনের লক দিয়ে যাচাই করা হচ্ছে"));
        t.setTextColor(cMuted);
        t.setTextSize(14);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("unlocked", unlocked);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == Lock.REQ_CONFIRM) {
            Lock.onResult(requestCode, resultCode, this, new Runnable() {
                public void run() {
                    unlocked = true;
                    build();
                }
            }, new Runnable() {
                public void run() { finish(); }
            });
            return;
        }
        handleResult(requestCode, resultCode, data);
    }
    private void pickColors() {
        Theme t = new Theme(this, darkMode);
        cBg = t.bg;
        cSurface = t.surface;
        cText = t.text;
        cMuted = t.muted;
        cAccent = t.accent;
    }
    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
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
    private void rowBg(View v) {
        GradientDrawable base = rounded(cSurface, 12);
        int tint = Theme.withAlpha(cAccent, darkMode ? 0x38 : 0x24);
        v.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(tint), base, base));
    }
    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(cBg);
        top.setPadding(dp(6), dp(10), dp(10), dp(10));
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
        backBox.setOnClickListener(v -> finish());
        top.addView(backBox);
        title = new TextView(this);
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(cText);
        top.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView add = new TextView(this);
        add.setText("+");
        add.setTextSize(22);
        add.setTextColor(cAccent);
        add.setGravity(Gravity.CENTER);
        add.setPadding(dp(4), dp(4), dp(4), dp(4));
        ripple(add);
        add.setOnClickListener(v -> manualAdd());
        top.addView(add, new LinearLayout.LayoutParams(dp(28), dp(40)));
        root.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView note = new TextView(this);
        note.setText(Lang.t("এই ফোনে সংরক্ষিত। কোনো সার্ভারে যায় না।"));
        note.setTextSize(12);
        note.setTextColor(cMuted);
        note.setPadding(dp(16), dp(2), dp(16), dp(8));
        root.addView(note);
        LinearLayout importRow = new LinearLayout(this);
        importRow.setOrientation(LinearLayout.HORIZONTAL);
        importRow.setGravity(Gravity.CENTER_VERTICAL);
        importRow.setPadding(dp(14), dp(13), dp(14), dp(13));
        rowBg(importRow);
        TextView importLabel = new TextView(this);
        importLabel.setText(Lang.t("Chrome থেকে পাসওয়ার্ড আনুন"));
        importLabel.setTextSize(14);
        importLabel.setTextColor(cText);
        importRow.addView(importLabel);
        importRow.setOnClickListener(v -> pickImportFile());
        LinearLayout.LayoutParams irl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        irl.leftMargin = dp(12);
        irl.rightMargin = dp(12);
        importRow.setLayoutParams(irl);
        root.addView(importRow);
        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(8), dp(12), dp(28));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        rebuildList();
    }
    /** তালিকা নতুন করে আঁকে, মুছে বা যোগ করার পর ডাকা হয়। */
    private void rebuildList() {
        list.removeAllViews();
        List<Creds.Entry> entries = Creds.list(this);
        title.setText(Lang.t("পাসওয়ার্ড") + " (" + entries.size() + ")");
        if (entries.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(Lang.t("এখনো কোনো পাসওয়ার্ড নেই।\nকোনো সাইটে লগইন করলে ব্রাউজার জিজ্ঞাসা করবে।"));
            empty.setTextSize(14);
            empty.setTextColor(cMuted);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(40), dp(16), dp(16));
            list.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(160)));
            return;
        }
        for (Creds.Entry e : entries) list.addView(card(e));
    }
    private View card(final Creds.Entry e) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(14), dp(14), dp(14));
        rowBg(box);
        TextView host = new TextView(this);
        host.setText(e.host);
        host.setTextSize(15);
        host.setTypeface(Typeface.DEFAULT_BOLD);
        host.setTextColor(cText);
        host.setSingleLine(true);
        host.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(host);
        TextView user = new TextView(this);
        user.setText(e.user);
        user.setTextSize(13);
        user.setTextColor(cMuted);
        user.setSingleLine(true);
        user.setEllipsize(android.text.TextUtils.TruncateAt.END);
        user.setPadding(0, dp(3), 0, 0);
        box.addView(user);
        TextView mask = new TextView(this);
        mask.setText("••••••••");
        mask.setTextSize(13);
        mask.setTextColor(cMuted);
        mask.setPadding(0, dp(3), 0, 0);
        box.addView(mask);
        box.setOnClickListener(v -> showEntry(e));
        box.setOnLongClickListener(v -> { confirmDelete(e); return true; });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        box.setLayoutParams(lp);
        return box;
    }
    private void showEntry(final Creds.Entry e) {
        String msg = Lang.t("ইউজারনেম") + ": " + e.user + "\n"
                + Lang.t("পাসওয়ার্ড") + ": " + e.pass;
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(e.host)
                .setMessage(msg)
                .setPositiveButton(Lang.t("কপি"), (d, w) -> {
                    try {
                        ClipboardManager cm = (ClipboardManager) getSystemService(
                                Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(ClipData.newPlainText("password", e.pass));
                        toast(Lang.t("কপি হয়েছে"));
                    } catch (Exception ignored) {
                        toast(Lang.t("কপি করা যায়নি"));
                    }
                })
                .setNeutralButton(Lang.t("মুছুন"), (d, w) -> confirmDelete(e))
                .setNegativeButton(Lang.t("বন্ধ"), null)
                .show();
    }
    private void confirmDelete(final Creds.Entry e) {
        new AlertDialog.Builder(this, dialogTheme())
                .setTitle(Lang.t("মুছুন"))
                .setMessage(Lang.t("এটা ফিরিয়ে আনা যাবে না।"))
                .setPositiveButton(Lang.t("মুছুন"), (d, w) -> {
                    Creds.remove(this, e.id);
                    rebuildList();
                    toast(Lang.t("মুছে ফেলা হয়েছে"));
                })
                .setNegativeButton(Lang.t("না"), null)
                .show();
    }
    /** ডকুমেন্ট থেকে CSV বেছে পাসওয়ার্ড আনে, কাজটা আলাদা থ্রেডে হয়। */
    private void pickImportFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/csv",
                "text/comma-separated-values", "text/plain", "application/vnd.ms-excel"});
        try {
            startActivityForResult(i, REQ_IMPORT);
        } catch (Exception ignored) {
            toast(Lang.t("ফাইলটা পাওয়া যায়নি"));
        }
    }
    private void handleResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_IMPORT) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                final Uri uri = data.getData();
                new Thread(() -> {
                    int n = 0;
                    boolean ok = true;
                    java.io.InputStream in = null;
                    try {
                        in = getContentResolver().openInputStream(uri);
                        n = Creds.importChromeCsv(PasswordsActivity.this, in);
                    } catch (Exception e) {
                        ok = false;
                    } finally {
                        if (in != null) {
                            try { in.close(); } catch (Exception ignored) { }
                        }
                    }
                    final int count = n;
                    final boolean good = ok;
                    runOnUiThread(() -> {
                        if (isFinishing()) return;
                        toast(good ? Lang.t("পাসওয়ার্ড আনা হয়েছে") + ": " + count
                                : Lang.t("ফাইলটি পড়া যায়নি"));
                        rebuildList();
                    });
                }).start();
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }
    /** হাতে করে হোস্ট, ইউজারনেম আর পাসওয়ার্ড লিখে যোগ করা। */
    private void manualAdd() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(4));
        EditText hostField = field(Lang.t("সাইট"), false);
        EditText userField = field(Lang.t("ইউজারনেম"), false);
        EditText passField = field(Lang.t("পাসওয়ার্ড"), true);
        box.addView(hostField);
        box.addView(userField);
        box.addView(passField);
        new AlertDialog.Builder(this, dialogTheme())
                .setView(box)
                .setPositiveButton(Lang.t("সেভ"), (d, w) -> {
                    String host = hostField.getText().toString().trim();
                    String user = userField.getText().toString().trim();
                    String pass = passField.getText().toString();
                    if (host.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                        toast(Lang.t("সব ঘর পূরণ করুন"));
                        return;
                    }
                    String h = Creds.hostOf(host);
                    if (h == null) h = host.toLowerCase(Locale.ROOT);
                    Creds.save(this, h, user, pass);
                    rebuildList();
                    toast(Lang.t("সেভ হয়েছে"));
                })
                .setNegativeButton(Lang.t("বাতিল"), null)
                .show();
    }
    private EditText field(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        if (password) {
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        return e;
    }
    /** সেটিংসের মতোই ডায়ালগ থিম, নাম দিয়ে খোঁজা হয় যাতে R-এর দরকার না পড়ে। */
    private int dialogTheme() {
        boolean dyn = Theme.enabled(this);
        String name = dyn ? (darkMode ? "CryndalDialogDynamicDark" : "CryndalDialogDynamic")
                : (darkMode ? "CryndalDialogDark" : "CryndalDialog");
        return getResources().getIdentifier(name, "style", getPackageName());
    }
    private boolean themeIsDark() {
        String t = prefs.getString("theme", null);
        if (t == null) {
            t = prefs.getBoolean("forcedark", false) ? "force"
                    : (prefs.getBoolean("dark", false) ? "dark" : "system");
        }
        if ("force".equals(t) || "dark".equals(t)) return true;
        if ("light".equals(t)) return false;
        return (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
