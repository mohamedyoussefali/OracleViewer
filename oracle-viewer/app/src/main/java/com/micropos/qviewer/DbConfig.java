package com.micropos.qviewer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Fixed Oracle connection, built into the app:
 *
 *   jdbc:oracle:thin:@192.168.100.57:1521:xe
 *   user / password : s2026 / s
 *
 * One server holds one schema per fiscal year (S2026, W2026, S2027, …). The
 * schema chosen on the year screen is stored in preferences and is the only
 * one every query reads, so switching the year switches the whole app.
 * The account is a DBA reader, so the app can list the schemas without a
 * password per year.
 */
public final class DbConfig {

    public static final String HOST = "192.168.100.57";
    public static final String PORT = "1521";
    public static final String SID = "xe";
    public static final String USER = "s2026";
    public static final String PASSWORD = "s";

    /** The schema the packaged offline snapshot (assets/items.tsv) was exported from. */
    public static final String SNAPSHOT_OWNER = "S2026";
    /** Used until the user has chosen a year once. */
    public static final String DEFAULT_OWNER = "S2026";

    private static final String PREFS = "qviewer";
    private static final String KEY_OWNER = "active_owner";

    private static String active = DEFAULT_OWNER;

    private DbConfig() {
    }

    /** Restores the chosen year; call once from every entry screen. */
    public static void init(Context context) {
        String stored = prefs(context).getString(KEY_OWNER, DEFAULT_OWNER);
        try {
            active = owner(stored);
        } catch (IllegalArgumentException error) {
            active = DEFAULT_OWNER;
        }
    }

    /** The fiscal-year schema every query reads. */
    public static String active() {
        return active;
    }

    /** True once the user has actually picked a year (not just the default). */
    public static boolean hasChosen(Context context) {
        return prefs(context).contains(KEY_OWNER);
    }

    /** Remembers the chosen year for the next launch and applies it now. */
    public static void setActive(Context context, String schema) {
        active = owner(schema);
        prefs(context).edit().putString(KEY_OWNER, active).apply();
    }

    /** The packaged snapshot only holds S2026 rows, so other years never show it. */
    public static boolean supportsSnapshot() {
        return SNAPSHOT_OWNER.equals(active);
    }

    public static String url() {
        return "jdbc:oracle:thin:@" + HOST + ":" + PORT + ":" + SID;
    }

    /** "s2026@192.168.100.57:1521:xe • S2026" for status lines. */
    public static String describe() {
        return USER + "@" + HOST + ":" + PORT + ":" + SID + "  \u2022  " + active;
    }

    /** Schema/owner used in the query, validated as a plain Oracle identifier. */
    public static String owner(String schema) {
        String value = schema.trim().toUpperCase(Locale.US);
        if (!value.matches("[A-Z0-9_$#]+")) {
            throw new IllegalArgumentException("اسم المخطط غير صالح: " + schema);
        }
        return value;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
