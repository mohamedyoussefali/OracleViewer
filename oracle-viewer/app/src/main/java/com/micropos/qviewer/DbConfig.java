package com.micropos.qviewer;

import java.util.Locale;

/**
 * Fixed Oracle connection, built into the app:
 *
 *   jdbc:oracle:thin:@192.168.100.57:1521:xe
 *   user / password : s2026 / s
 *
 * The same server holds two item schemas, so the reader tries them in order:
 *   POS    — the schema that carries the live stock and selling prices
 *   S2026  — used only when POS has no items
 * The app is read-only, so the credentials are only used for SELECTs.
 */
public final class DbConfig {

    public static final String HOST = "192.168.100.57";
    public static final String PORT = "1521";
    public static final String SID = "xe";
    public static final String USER = "s2026";
    public static final String PASSWORD = "s";

    /** Schemas to read, in order; the first one returning rows wins. */
    public static final String[] OWNERS = {"POS", "S2026"};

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
    public static String owner(String schema) {
        String value = schema.trim().toUpperCase(Locale.US);
        if (!value.matches("[A-Z0-9_$#]+")) {
            throw new IllegalArgumentException("اسم المخطط غير صالح: " + schema);
        }
        return value;
    }
}
