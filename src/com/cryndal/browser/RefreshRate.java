package com.cryndal.browser;

import android.app.Activity;
import android.os.Build;
import android.view.Display;
import android.view.WindowManager;

public final class RefreshRate {
    private RefreshRate() {}

    /** highest refresh rate the display supports, 0 if unknown */
    public static float max(android.app.Activity a) {
        try {
            if (a == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return 0f;
            Display d = a.getWindowManager().getDefaultDisplay();
            Display.Mode[] modes = d.getSupportedModes();
            if (modes == null) return 0f;
            float best = 0f;
            for (Display.Mode m : modes) {
                if (m != null && m.getRefreshRate() > best) best = m.getRefreshRate();
            }
            return best;
        } catch (Throwable t) {
            return 0f;
        }
    }

    /** refresh rate the window is currently using, 0 if unknown */
    public static float current(android.app.Activity a) {
        try {
            if (a == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return 0f;
            Display d = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? a.getDisplay() : a.getWindowManager().getDefaultDisplay();
            Display.Mode mode = d.getMode();
            return mode != null ? mode.getRefreshRate() : 0f;
        } catch (Throwable t) {
            return 0f;
        }
    }

    /**
     * Ask the window to run at the highest refresh rate the display has (e.g. 120Hz).
     * No-op below API 23 or when the display has a single mode.
     */
    public static void apply(android.app.Activity a) {
        try {
            if (a == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
            // সেটিংসে বন্ধ করা থাকলে ফোনের নিজের পছন্দেই চলে
            if (!a.getSharedPreferences("cryndal_browser", android.content.Context.MODE_PRIVATE)
                    .getBoolean("maxrefresh", true)) return;
            Display d = a.getWindowManager().getDefaultDisplay();
            Display.Mode[] modes = d.getSupportedModes();
            if (modes == null || modes.length < 2) return;
            Display.Mode best = null;
            float bestRate = 0f;
            for (Display.Mode m : modes) {
                if (m != null && m.getRefreshRate() > bestRate) {
                    bestRate = m.getRefreshRate();
                    best = m;
                }
            }
            if (best == null) return;
            WindowManager.LayoutParams lp = a.getWindow().getAttributes();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                lp.preferredRefreshRate = bestRate;
            }
            lp.preferredDisplayModeId = best.getModeId();
            a.getWindow().setAttributes(lp);
        } catch (Throwable t) {
            // Some devices throw on display queries.
        }
    }
}
