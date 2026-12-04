package com.cryndal.browser;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;

/**
 * ফোনের লক (পিন / প্যাটার্ন / পাসওয়ার্ড / ফিঙ্গারপ্রিন্ট) দিয়ে যাচাই।
 * সেভ করা পাসওয়ার্ড দেখার আগে এটা দিয়ে গেট বসানো হয় — ফলে ফোন হাতে পেলেও
 * লক না খুলে কেউ পাসওয়ার্ড দেখতে পারে না।
 */
public final class Lock {

    /** createConfirmDeviceCredentialIntent-এর রিকোয়েস্ট কোড */
    public static final int REQ_CONFIRM = 8801;

    private Lock() { }

    /** ফোনে লক সেট আছে কি না */
    public static boolean hasLock(Context c) {
        try {
            KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isDeviceSecure();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * যাচাই সফল হলে onOk চলে (UI থ্রেডে)। ব্যবহারকারী বাতিল করলে onCancel চলে।
     * ফোনে লক না থাকলে সরাসরি onOk চলে।
     */
    public static void run(final Activity act, final Runnable onOk, final Runnable onCancel) {
        if (act == null || act.isFinishing()) return;
        if (!hasLock(act)) {
            onOk.run();
            return;
        }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                prompt(act, onOk, onCancel);
                return;
            } catch (Throwable ignored) { }
        }
        confirm(act, onOk);
    }

    /** activity-র onActivityResult থেকে ডাকতে হবে */
    public static void onResult(int requestCode, int resultCode, Activity act,
                                Runnable onOk, Runnable onCancel) {
        if (requestCode != REQ_CONFIRM) return;
        if (resultCode == Activity.RESULT_OK) {
            onOk.run();
        } else if (onCancel != null) {
            onCancel.run();
        }
    }

    @android.annotation.SuppressLint("NewApi")
    private static void prompt(final Activity act, final Runnable onOk, final Runnable onCancel) {
        BiometricPrompt.Builder b = new BiometricPrompt.Builder(act)
                .setTitle(Lang.t("পাসওয়ার্ড দেখুন"))
                .setSubtitle(Lang.t("ফোনের লক দিয়ে যাচাই করুন"));
        if (Build.VERSION.SDK_INT >= 30) {
            b.setAllowedAuthenticators(
                    android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
                            | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        } else {
            b.setDeviceCredentialAllowed(true);
        }

        final boolean[] done = {false};
        BiometricPrompt.AuthenticationCallback cb =
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                        if (done[0]) return;
                        done[0] = true;
                        act.runOnUiThread(onOk);
                    }

                    @Override
                    public void onAuthenticationError(int code, CharSequence msg) {
                        if (done[0]) return;
                        done[0] = true;
                        // ১১/১২ = ফিঙ্গারপ্রিন্ট নেই, ৭/৯ = লকআউট → পিন দিয়ে সুযোগ দিই
                        if (code == 11 || code == 12 || code == 7 || code == 9) {
                            act.runOnUiThread(new Runnable() {
                                public void run() {
                                    if (!act.isFinishing()) confirm(act, onOk);
                                }
                            });
                            return;
                        }
                        if (onCancel != null) act.runOnUiThread(onCancel);
                    }
                };

        b.build().authenticate(new CancellationSignal(), act.getMainExecutor(), cb);
    }

    @android.annotation.SuppressLint("NewApi")
    private static void confirm(final Activity act, final Runnable onOk) {
        Intent i = null;
        try {
            KeyguardManager km = (KeyguardManager) act.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null) {
                i = km.createConfirmDeviceCredentialIntent(
                        Lang.t("পাসওয়ার্ড দেখুন"),
                        Lang.t("ফোনের লক দিয়ে যাচাই করুন"));
            }
        } catch (Throwable ignored) { }
        if (i == null) {
            onOk.run();
            return;
        }
        try {
            act.startActivityForResult(i, REQ_CONFIRM);
        } catch (Throwable t) {
            onOk.run();
        }
    }
}
