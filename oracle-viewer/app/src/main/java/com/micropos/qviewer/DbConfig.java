package com.micropos.qviewer;

import java.util.Locale;

/**
 * Fixed Oracle connection, built into the app:
 *
 *   jdbc:oracle:thin:@192.168.100.57:1521:xe
 *   user / schema : s2026
 *   password      : s
 *
 * The app is read-only, so the credentials are only used for SELECTs.
 */
public final class DbConfig {

    public static final String HOST = "192.168.100.57";
    public static final String PORT = "1521";
    public static final String SID = "xe";
    public static final String SCHEMA = "S2026";
    public static final String USER = "s2026";
    public static final String PASSWORD = "s";

    private DbConfig() {
    }

    public static String url() {
        return "jdbc:oracle:thin:@" + HOST + ":" + PORT + ":" + SID;
    }

    /** "s2026@192.168.100.57:1521:xe" for status lines. */
    public static String describe() {
        return USER + "@" + HOST + ":" + PORT + ":" + SID;
    }

    /** Schema/owner used in the query, validated as a plain Oracle identifier. */
    public static String owner() {
        String value = SCHEMA.trim().toUpperCase(Locale.US);
        if (!value.matches("[A-Z0-9_$#]+")) {
            throw new IllegalArgumentException("اسم المخطط غير صالح: " + SCHEMA);
        }
        return value;
    }
}
