package com.openforwaste.arenaai;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Single place for every persisted setting of the Arena AI shell.
 * Change {@link #DEFAULT_HOME_URL} here to rebrand the start page.
 */
public final class Prefs {

    private static final String NAME = "arena_ai_prefs";

    private static final String KEY_HOME_URL = "home_url";
    private static final String KEY_DESKTOP_MODE = "desktop_mode";
    private static final String KEY_SHOW_TOOLBAR = "show_toolbar";
    private static final String KEY_JAVASCRIPT = "javascript_enabled";

    public static final String DEFAULT_HOME_URL = "https://arena.ai";

    public static final String DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    private Prefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static String homeUrl(Context context) {
        String value = prefs(context).getString(KEY_HOME_URL, DEFAULT_HOME_URL);
        if (value == null || value.trim().isEmpty()) {
            return DEFAULT_HOME_URL;
        }
        return value.trim();
    }

    public static void setHomeUrl(Context context, String url) {
        prefs(context).edit().putString(KEY_HOME_URL, url).apply();
    }

    public static boolean desktopMode(Context context) {
        return prefs(context).getBoolean(KEY_DESKTOP_MODE, false);
    }

    public static void setDesktopMode(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_DESKTOP_MODE, enabled).apply();
    }

    public static boolean showToolbar(Context context) {
        return prefs(context).getBoolean(KEY_SHOW_TOOLBAR, true);
    }

    public static void setShowToolbar(Context context, boolean shown) {
        prefs(context).edit().putBoolean(KEY_SHOW_TOOLBAR, shown).apply();
    }

    public static boolean javaScriptEnabled(Context context) {
        return prefs(context).getBoolean(KEY_JAVASCRIPT, true);
    }

    public static void setJavaScriptEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_JAVASCRIPT, enabled).apply();
    }

    /** Back to the defaults shipped with the APK. */
    public static void resetAll(Context context) {
        prefs(context).edit().clear().apply();
    }
}
