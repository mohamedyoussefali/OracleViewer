package com.micropos.qviewer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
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
 * A device may hold several saved connections (one per branch of the same
 * customer), each with its own fiscal year; exactly one of them is active and
 * every query reads that one. Switching is instant, and the year list is read
 * from whichever server is active.
 *
 * One server holds one schema per fiscal year (S2026, W2026, S2027, …). The
 * schema chosen on the year screen is stored per connection, so two branches
 * keep their own year. The account is a DBA reader, so the app can list the
 * schemas without a password per year.
 */
public final class DbConfig {

    /** Used until a connection file is imported on this device. */
    private static final String DEFAULT_HOST = "localhost";
    private static final String DEFAULT_PORT = "1521";
    private static final String DEFAULT_SID = "xe";
    private static final String DEFAULT_USER = "test";
    private static final String DEFAULT_PASSWORD = "test";

    /** The schema the packaged offline snapshot (assets/items.tsv) was exported from. */
    public static final String SNAPSHOT_OWNER = "S2026";
    /** Used until the user has chosen a year once. */
    public static final String DEFAULT_OWNER = "S2026";

    private static final String PREFS = "qviewer";

    /** Saved connections, JSON array; see {@link Profile}. */
    private static final String KEY_PROFILES = "conn_profiles";
    /** Id of the connection every query uses. */
    private static final String KEY_ACTIVE_PROFILE = "active_profile";
    /** Chosen fiscal year per connection: "owner:&lt;id&gt;". */
    private static final String KEY_OWNER_PREFIX = "owner:";
    /** Chosen year while no connection is saved (built-in defaults). */
    private static final String OWNER_DEFAULT_KEY = KEY_OWNER_PREFIX + "default";

    /** Single-connection keys written by 2.23 and earlier; migrated on first run. */
    private static final String KEY_OLD_OWNER = "active_owner";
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

    /** One saved connection: a customer, a branch of that customer, or both. */
    public static final class Profile {
        public final String id;
        public final String customer;
        /** Branch name; empty for a customer with a single store. */
        public final String branch;
        public final String host;
        public final String port;
        public final String sid;
        public final String user;
        public final String password;
        /** {@link DbConfig#SOURCE_FILE} for imported files. */
        public final String source;
        /** Import time in milliseconds; 0 when unknown. */
        public final long importedAt;

        Profile(String id, String customer, String branch, String host, String port, String sid,
                String user, String password, String source, long importedAt) {
            this.id = id;
            this.customer = customer == null ? "" : customer;
            this.branch = branch == null ? "" : branch;
            this.host = host;
            this.port = port;
            this.sid = sid;
            this.user = user;
            this.password = password;
            this.source = source == null ? SOURCE_FILE : source;
            this.importedAt = importedAt;
        }

        /** "host:port:sid", the part a customer recognises. */
        public String address() {
            return host + ":" + port + ":" + sid;
        }

        /** Customer name, with the branch appended when the file names one. */
        public String title() {
            if (customer.length() == 0) {
                return branch.length() == 0 ? host : branch;
            }
            return branch.length() == 0 ? customer : customer + "  \u2022  " + branch;
        }

        JSONObject toJson() {
            JSONObject json = new JSONObject();
            try {
                json.put("id", id);
                json.put("customer", customer);
                json.put("branch", branch);
                json.put("host", host);
                json.put("port", port);
                json.put("sid", sid);
                json.put("user", user);
                json.put("password", password);
                json.put("source", source);
                json.put("at", importedAt);
            } catch (Exception ignored) {
                // put() only throws for NaN/Infinity, never for these strings
            }
            return json;
        }

        static Profile fromJson(JSONObject json) {
            String id = json.optString("id", "").trim();
            String host = json.optString("host", "").trim();
            if (id.length() == 0 || host.length() == 0) {
                return null;
            }
            return new Profile(id,
                    json.optString("customer", "").trim(),
                    json.optString("branch", "").trim(),
                    host,
                    clean(json.optString("port", ""), DEFAULT_PORT),
                    clean(json.optString("sid", ""), DEFAULT_SID),
                    clean(json.optString("user", ""), DEFAULT_USER),
                    json.optString("password", DEFAULT_PASSWORD),
                    clean(json.optString("source", ""), SOURCE_FILE),
                    json.optLong("at", 0L));
        }
    }

    private static String activeId = "";
    private static String active = DEFAULT_OWNER;
    private static String host = DEFAULT_HOST;
    private static String port = DEFAULT_PORT;
    private static String sid = DEFAULT_SID;
    private static String user = DEFAULT_USER;
    private static String password = DEFAULT_PASSWORD;

    private DbConfig() {
    }

    /** Restores the active connection and its year; call once from every entry screen. */
    public static void init(Context context) {
        SharedPreferences prefs = prefs(context);
        migrate(prefs);

        List<Profile> list = readProfiles(prefs);
        Profile profile = find(list, prefs.getString(KEY_ACTIVE_PROFILE, ""));
        if (profile == null && !list.isEmpty()) {
            profile = list.get(0);
            prefs.edit().putString(KEY_ACTIVE_PROFILE, profile.id).apply();
        }

        activeId = profile == null ? "" : profile.id;
        if (profile == null) {
            host = DEFAULT_HOST;
            port = DEFAULT_PORT;
            sid = DEFAULT_SID;
            user = DEFAULT_USER;
            password = DEFAULT_PASSWORD;
        } else {
            host = profile.host;
            port = profile.port;
            sid = profile.sid;
            user = profile.user;
            password = profile.password;
        }
        active = storedOwner(prefs, activeId);
    }

    /** Every connection saved on this device, in import order. */
    public static List<Profile> profiles(Context context) {
        SharedPreferences prefs = prefs(context);
        migrate(prefs);
        return readProfiles(prefs);
    }

    /** The connection every query uses; null while the built-in defaults are active. */
    public static Profile activeProfile(Context context) {
        SharedPreferences prefs = prefs(context);
        migrate(prefs);
        List<Profile> list = readProfiles(prefs);
        Profile profile = find(list, prefs.getString(KEY_ACTIVE_PROFILE, ""));
        return profile == null && !list.isEmpty() ? list.get(0) : profile;
    }

    /** Id of the active connection; empty while the defaults are active. */
    public static String activeId(Context context) {
        Profile profile = activeProfile(context);
        return profile == null ? "" : profile.id;
    }

    /** Makes a saved connection the one every query uses. */
    public static boolean activate(Context context, String id) {
        SharedPreferences prefs = prefs(context);
        migrate(prefs);
        Profile profile = find(readProfiles(prefs), id);
        if (profile == null) {
            return false;
        }
        prefs.edit().putString(KEY_ACTIVE_PROFILE, profile.id).apply();
        init(context);
        return true;
    }

    /**
     * Saves a connection imported from a customer file and makes it active.
     * A file for a server that is already saved replaces that entry (keeping
     * its fiscal year) instead of adding a duplicate. Returns the profile id.
     */
    public static String add(Context context, String customer, String branch, String newHost,
                             String newPort, String newSid, String newUser, String newPassword,
                             String source, String year) {
        SharedPreferences prefs = prefs(context);
        migrate(prefs);

        List<Profile> list = readProfiles(prefs);
        String cleanHost = clean(newHost, DEFAULT_HOST);
        String cleanPort = clean(newPort, DEFAULT_PORT);
        String cleanSid = clean(newSid, DEFAULT_SID);
        String cleanUser = clean(newUser, DEFAULT_USER);
        String cleanPassword = newPassword == null || newPassword.length() == 0
                ? DEFAULT_PASSWORD : newPassword;

        Profile existing = null;
        for (Profile candidate : list) {
            if (candidate.host.equalsIgnoreCase(cleanHost)
                    && candidate.port.equals(cleanPort)
                    && candidate.sid.equalsIgnoreCase(cleanSid)
                    && candidate.user.equalsIgnoreCase(cleanUser)) {
                existing = candidate;
                break;
            }
        }

        String id = existing == null ? newId(prefs, list) : existing.id;
        Profile profile = new Profile(id,
                trimTo(customer, 80), trimTo(branch, 80),
                cleanHost, cleanPort, cleanSid, cleanUser, cleanPassword,
                source == null ? SOURCE_FILE : source,
                System.currentTimeMillis());
        if (existing == null) {
            list.add(profile);
        } else {
            list.set(list.indexOf(existing), profile);
        }

        writeProfiles(prefs, list);
        prefs.edit().putString(KEY_ACTIVE_PROFILE, id).apply();

        activeId = id;
        host = profile.host;
        port = profile.port;
        sid = profile.sid;
        user = profile.user;
        password = profile.password;
        active = storedOwner(prefs, id);

        // The year in the file is only a hint for a connection with no year yet.
        String hint = year == null ? "" : year.trim();
        if (hint.length() > 0 && !prefs.contains(ownerKey(id))) {
            try {
                setActive(context, hint);
            } catch (IllegalArgumentException ignored) {
                // an unusable year hint keeps the default
            }
        }
        return id;
    }

    /** Removes one saved connection; the defaults take over when none is left. */
    public static void remove(Context context, String id) {
        SharedPreferences prefs = prefs(context);
        migrate(prefs);

        List<Profile> list = readProfiles(prefs);
        Profile profile = find(list, id);
        if (profile == null) {
            return;
        }
        list.remove(profile);
        writeProfiles(prefs, list);

        SharedPreferences.Editor editor = prefs.edit().remove(ownerKey(id));
        if (id.equals(prefs.getString(KEY_ACTIVE_PROFILE, ""))) {
            if (list.isEmpty()) {
                editor.remove(KEY_ACTIVE_PROFILE);
            } else {
                editor.putString(KEY_ACTIVE_PROFILE, list.get(0).id);
            }
        }
        editor.apply();
        init(context);
    }

    /**
     * Drops every saved connection and goes back to the values built into the
     * APK (localhost / test). Android keeps nothing else behind.
     */
    public static void reset(Context context) {
        SharedPreferences prefs = prefs(context);
        List<Profile> list = readProfiles(prefs);

        SharedPreferences.Editor editor = prefs.edit()
                .remove(KEY_PROFILES)
                .remove(KEY_ACTIVE_PROFILE)
                .remove(OWNER_DEFAULT_KEY)
                .remove(KEY_OLD_OWNER)
                .remove(KEY_HOST)
                .remove(KEY_PORT)
                .remove(KEY_SID)
                .remove(KEY_USER)
                .remove(KEY_PASSWORD)
                .remove(KEY_SOURCE)
                .remove(KEY_NAME)
                .remove(KEY_AT);
        for (Profile profile : list) {
            editor.remove(ownerKey(profile.id));
        }
        editor.apply();

        activeId = "";
        host = DEFAULT_HOST;
        port = DEFAULT_PORT;
        sid = DEFAULT_SID;
        user = DEFAULT_USER;
        password = DEFAULT_PASSWORD;
        active = DEFAULT_OWNER;
    }

    /** The saved connection list as JSON, for undoing a failed import. */
    public static String snapshot(Context context) {
        return prefs(context).getString(KEY_PROFILES, "");
    }

    /** Puts back a list captured by {@link #snapshot} and re-reads it. */
    public static void restore(Context context, String profilesJson, String id) {
        SharedPreferences prefs = prefs(context);
        SharedPreferences.Editor editor = prefs.edit();
        if (profilesJson == null || profilesJson.length() == 0) {
            editor.remove(KEY_PROFILES);
        } else {
            editor.putString(KEY_PROFILES, profilesJson);
        }
        if (id == null || id.length() == 0) {
            editor.remove(KEY_ACTIVE_PROFILE);
        } else {
            editor.putString(KEY_ACTIVE_PROFILE, id);
        }
        editor.apply();
        init(context);
    }

    /** The fiscal-year schema every query reads. */
    public static String active() {
        return active;
    }

    /** True once the user has actually picked a year for this connection. */
    public static boolean hasChosen(Context context) {
        return prefs(context).contains(ownerKey(activeId));
    }

    /** Remembers the chosen year for the active connection and applies it now. */
    public static void setActive(Context context, String schema) {
        active = owner(schema);
        prefs(context).edit().putString(ownerKey(activeId), active).apply();
    }

    /** The packaged snapshot only holds S2026 rows, so other years never show it. */
    public static boolean supportsSnapshot() {
        return SNAPSHOT_OWNER.equals(active);
    }

    /** Server address of the active connection. */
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

    /** Active customer name, with its branch; empty while the defaults are active. */
    public static String label(Context context) {
        Profile profile = activeProfile(context);
        return profile == null ? "" : profile.title();
    }

    /** Branch name of the active connection; empty when the file names none. */
    public static String branch(Context context) {
        Profile profile = activeProfile(context);
        return profile == null ? "" : profile.branch;
    }

    /** {@link #SOURCE_FILE} once a customer file was imported, else {@link #SOURCE_DEFAULT}. */
    public static String source(Context context) {
        Profile profile = activeProfile(context);
        return profile == null ? SOURCE_DEFAULT : profile.source;
    }

    /** True when the active connection came from an imported file. */
    public static boolean hasCustom(Context context) {
        return SOURCE_FILE.equals(source(context));
    }

    /** Customer name written inside the active file; empty when none. */
    public static String sourceName(Context context) {
        Profile profile = activeProfile(context);
        return profile == null ? "" : profile.customer;
    }

    /** Import time of the active connection in milliseconds; 0 when none. */
    public static long sourceAt(Context context) {
        Profile profile = activeProfile(context);
        return profile == null ? 0L : profile.importedAt;
    }

    /** Schema/owner used in the query, validated as a plain Oracle identifier. */
    public static String owner(String schema) {
        String value = schema.trim().toUpperCase(Locale.US);
        if (!value.matches("[A-Z0-9_$#]+")) {
            throw new IllegalArgumentException("اسم المخطط غير صالح: " + schema);
        }
        return value;
    }

    /** Turns the 2.23 single connection into the first list entry, once. */
    private static void migrate(SharedPreferences prefs) {
        if (prefs.contains(KEY_PROFILES)) {
            return;
        }
        String legacyHost = prefs.getString(KEY_HOST, null);
        if (legacyHost == null || legacyHost.trim().length() == 0) {
            return;
        }

        long at;
        try {
            at = Long.parseLong(prefs.getString(KEY_AT, "0"));
        } catch (NumberFormatException error) {
            at = 0L;
        }

        Profile profile = new Profile("p1",
                trimTo(prefs.getString(KEY_NAME, ""), 80), "",
                clean(legacyHost, DEFAULT_HOST),
                clean(prefs.getString(KEY_PORT, DEFAULT_PORT), DEFAULT_PORT),
                clean(prefs.getString(KEY_SID, DEFAULT_SID), DEFAULT_SID),
                clean(prefs.getString(KEY_USER, DEFAULT_USER), DEFAULT_USER),
                clean(prefs.getString(KEY_PASSWORD, DEFAULT_PASSWORD), DEFAULT_PASSWORD),
                clean(prefs.getString(KEY_SOURCE, SOURCE_FILE), SOURCE_FILE),
                at);

        List<Profile> list = new ArrayList<Profile>();
        list.add(profile);
        writeProfiles(prefs, list);

        String owner = prefs.getString(KEY_OLD_OWNER, DEFAULT_OWNER);
        prefs.edit()
                .putString(KEY_ACTIVE_PROFILE, profile.id)
                .putString(ownerKey(profile.id), owner)
                .remove(KEY_OLD_OWNER)
                .remove(KEY_HOST)
                .remove(KEY_PORT)
                .remove(KEY_SID)
                .remove(KEY_USER)
                .remove(KEY_PASSWORD)
                .remove(KEY_SOURCE)
                .remove(KEY_NAME)
                .remove(KEY_AT)
                .apply();
    }

    private static String storedOwner(SharedPreferences prefs, String id) {
        String stored = prefs.getString(ownerKey(id), DEFAULT_OWNER);
        try {
            return owner(stored);
        } catch (IllegalArgumentException error) {
            return DEFAULT_OWNER;
        }
    }

    private static String ownerKey(String id) {
        return id == null || id.length() == 0 ? OWNER_DEFAULT_KEY : KEY_OWNER_PREFIX + id;
    }

    private static List<Profile> readProfiles(SharedPreferences prefs) {
        List<Profile> list = new ArrayList<Profile>();
        String raw = prefs.getString(KEY_PROFILES, "");
        if (raw == null || raw.length() == 0) {
            return list;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int index = 0; index < array.length(); index++) {
                JSONObject json = array.optJSONObject(index);
                if (json == null) {
                    continue;
                }
                Profile profile = Profile.fromJson(json);
                if (profile != null) {
                    list.add(profile);
                }
            }
        } catch (Exception ignored) {
            // a damaged list falls back to the built-in defaults
        }
        return list;
    }

    private static void writeProfiles(SharedPreferences prefs, List<Profile> list) {
        JSONArray array = new JSONArray();
        for (Profile profile : list) {
            array.put(profile.toJson());
        }
        prefs.edit().putString(KEY_PROFILES, array.toString()).apply();
    }

    private static Profile find(List<Profile> list, String id) {
        if (id == null || id.length() == 0) {
            return null;
        }
        for (Profile profile : list) {
            if (profile.id.equals(id)) {
                return profile;
            }
        }
        return null;
    }

    private static String newId(SharedPreferences prefs, List<Profile> list) {
        String base = "p" + System.currentTimeMillis();
        String id = base;
        int suffix = 1;
        while (find(list, id) != null) {
            id = base + "-" + suffix++;
        }
        return id;
    }

    private static String trimTo(String value, int limit) {
        String trimmed = value == null ? "" : value.trim();
        return trimmed.length() > limit ? trimmed.substring(0, limit) : trimmed;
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
