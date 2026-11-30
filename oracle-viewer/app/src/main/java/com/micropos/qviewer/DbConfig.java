package com.micropos.qviewer;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/** Oracle connection settings, stored on the device (SharedPreferences). */
public class DbConfig {

    private static final String PREFS = "oracle_connection";

    public String host = "";
    public String port = "1521";
    public String service = "XE";
    public String schema = "S2026";
    public String user = "";
    public String password = "";

    public static DbConfig load(Context context) {
        SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        DbConfig cfg = new DbConfig();
        cfg.host = p.getString("host", "").trim();
        cfg.port = p.getString("port", "1521").trim();
        cfg.service = p.getString("service", "XE").trim();
        cfg.schema = p.getString("schema", "S2026").trim();
        cfg.user = p.getString("user", "").trim();
        cfg.password = p.getString("password", "");
        return cfg;
    }

    public void save(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("host", host.trim())
                .putString("port", port.trim())
                .putString("service", service.trim())
                .putString("schema", schema.trim())
                .putString("user", user.trim())
                .putString("password", password)
                .apply();
    }

    /** True when there is enough information to attempt a connection. */
    public boolean isComplete() {
        return host.trim().length() > 0
                && user.trim().length() > 0
                && port.trim().length() > 0
                && service.trim().length() > 0;
    }

    public String url() {
        return "jdbc:oracle:thin:@//" + host.trim() + ":" + port.trim()
                + "/" + service.trim();
    }

    /** "user@host:port/service" for status lines. */
    public String describe() {
        return user.trim() + "@" + host.trim() + ":" + port.trim() + "/" + service.trim();
    }

    /** Schema/owner used in the query, validated as a plain Oracle identifier. */
    public String owner() {
        String value = schema.trim().toUpperCase(Locale.US);
        if (value.length() == 0 || !value.matches("[A-Z0-9_$#]+")) {
            throw new IllegalArgumentException("اسم المخطط غير صالح: " + schema);
        }
        return value;
    }

    public DbConfig copy() {
        DbConfig other = new DbConfig();
        other.host = host;
        other.port = port;
        other.service = service;
        other.schema = schema;
        other.user = user;
        other.password = password;
        return other;
    }

    @Override
    public String toString() {
        return describe() + "/" + schema;
    }
}
