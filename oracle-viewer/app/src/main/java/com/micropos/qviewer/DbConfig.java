package com.micropos.qviewer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Oracle connection used by every query in the app.
 *
 * The values below are defaults only. A customer imports his own connection
 * file once ({@link ConnectionActivity}); the values are then stored in this
 * app's private preferences and every query reads them through
 * {@link #host()} / {@link #url()}. Android keeps that private storage across
 * app updates as long as the package name and signing key stay the same, so an
 * imported connection survives every update pushed by the built-in updater.
 *
 * One server holds one schema per fiscal year (S2026, W2026, S2027, …). The
 * schema chosen on the year screen is stored separately and is the only one
 * every query reads, so switching the year switches the whole app. The account
 * is a DBA reader, so the app can list the schemas without a password per year.
 */
public final class DbConfig {

    /** Used until a connection file is imported on this device. */
    private static final String DEFAULT_HOST = "192.168.100.57";
    private static final String DEFAULT_PORT = "1521";
    private static final String DEFAULT_SID = "xe";
    private static final String DEFAULT_USER = "s2026";
    private static final String DEFAULT_PASSWORD = "s";

    /** The schema the packaged offline snapshot (assets/items.tsv) was exported from. */
    public static final String SNAPSHOT_OWNER = "S2026";
    /** Used until the user has chosen a year once. */
    public static final String DEFAULT_OWNER = "S2026";

    private static final String PREFS = "qviewer";
    private static final String KEY_OWNER = "active_owner";

    /** Per-installation connection, written only by {@link #apply} / {@link #reset}. */
    private static final String KEY_HOST = "conn_host";
    private static final String KEY_PORT = "conn_port";
    private static final String KEY_SID = "conn_sid";
    private static final String KEY_USER = "conn_user";
    private static final String KEY_PASSWORD = "conn_password";
    private static final String KEY_SOURCE = "conn_source";
    private static final String KEY_NAME = "conn_name";
    private static final String KEY_AT = "conn_at";

    /** Values returned by {@link #source(Context)}. */
    public static final String SOURCE_DEFAULT = "default";
    public static final String SOURCE_FILE = "file";

    private static String active = DEFAULT_OWNER;
    private static String host = DEFAULT_HOST;
    private static String port = DEFAULT_PORT;
    private static String sid = DEFAULT_SID;
    private static String user = DEFAULT_USER;
    private static String password = DEFAULT_PASSWORD;

    private DbConfig() {
    }

    /** Restores the saved connection and year; call once from every entry screen. */
    public static void init(Context context) {
        SharedPreferences prefs = prefs(context);
        host = text(prefs, KEY_HOST, DEFAULT_HOST);
        port = text(prefs, KEY_PORT, DEFAULT_PORT);
        sid = text(prefs, KEY_SID, DEFAULT_SID);
        user = text(prefs, KEY_USER, DEFAULT_USER);
        password = text(prefs, KEY_PASSWORD, DEFAULT_PASSWORD);

        String stored = prefs.getString(KEY_OWNER, DEFAULT_OWNER);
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

    /** Server address of this installation. */
    public static String host() {
        return host;
    }

    public static String port() {
        return port;
    }

    public static String sid() {
        return sid;
    }

    public static String user() {
        return user;
    }

    public static String password() {
        return password;
    }

    public static String url() {
        return "jdbc:oracle:thin:@" + host + ":" + port + ":" + sid;
    }

    /** "s2026@192.168.100.57:1521:xe • S2026" for status lines. */
    public static String describe() {
        return user + "@" + host + ":" + port + ":" + sid + "  \u2022  " + active;
    }

    /** "host:port:sid", the part a customer recognises. */
    public static String address() {
        return host + ":" + port + ":" + sid;
    }

    /**
     * Stores the connection imported from a customer file and applies it now.
     * {@code source} is {@link #SOURCE_FILE} for imported files; {@code name}
     * is the customer name written in the file.
     */
    public static void apply(Context context, String newHost, String newPort, String newSid,
                             String newUser, String newPassword, String source, String name) {
        host = clean(newHost, DEFAULT_HOST);
        port = clean(newPort, DEFAULT_PORT);
        sid = clean(newSid, DEFAULT_SID);
        user = clean(newUser, DEFAULT_USER);
        password = newPassword == null || newPassword.length() == 0
                ? DEFAULT_PASSWORD : newPassword;

        prefs(context).edit()
                .putString(KEY_HOST, host)
                .putString(KEY_PORT, port)
                .putString(KEY_SID, sid)
                .putString(KEY_USER, user)
                .putString(KEY_PASSWORD, password)
                .putString(KEY_SOURCE, source == null ? SOURCE_FILE : source)
                .putString(KEY_NAME, name == null ? "" : name)
                .putString(KEY_AT, String.valueOf(System.currentTimeMillis()))
                .apply();
    }

    /** Drops the imported connection and goes back to the values built into the APK. */
    public static void reset(Context context) {
        host = DEFAULT_HOST;
        port = DEFAULT_PORT;
        sid = DEFAULT_SID;
        user = DEFAULT_USER;
        password = DEFAULT_PASSWORD;

        prefs(context).edit()
                .remove(KEY_HOST)
                .remove(KEY_PORT)
                .remove(KEY_SID)
                .remove(KEY_USER)
                .remove(KEY_PASSWORD)
                .remove(KEY_NAME)
                .remove(KEY_AT)
                .putString(KEY_SOURCE, SOURCE_DEFAULT)
                .apply();
    }

    /** {@link #SOURCE_FILE} once a customer file was imported, else {@link #SOURCE_DEFAULT}. */
    public static String source(Context context) {
        return prefs(context).getString(KEY_SOURCE, SOURCE_DEFAULT);
    }

    /** True when this device uses an imported connection file. */
    public static boolean hasCustom(Context context) {
        return SOURCE_FILE.equals(source(context));
    }

    /** Customer name written inside the imported file; empty when none. */
    public static String sourceName(Context context) {
        return prefs(context).getString(KEY_NAME, "");
    }

    /** Import time in milliseconds; 0 when no file was imported. */
    public static long sourceAt(Context context) {
        try {
            return Long.parseLong(prefs(context).getString(KEY_AT, "0"));
        } catch (NumberFormatException error) {
            return 0L;
        }
    }

    /** Schema/owner used in the query, validated as a plain Oracle identifier. */
    public static String owner(String schema) {
        String value = schema.trim().toUpperCase(Locale.US);
        if (!value.matches("[A-Z0-9_$#]+")) {
            throw new IllegalArgumentException("اسم المخطط غير صالح: " + schema);
        }
        return value;
    }

    private static String text(SharedPreferences prefs, String key, String fallback) {
        String value = prefs.getString(key, null);
        return value == null || value.trim().length() == 0 ? fallback : value;
    }

    private static String clean(String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String trimmed = value.trim();
        return trimmed.length() == 0 ? fallback : trimmed;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
