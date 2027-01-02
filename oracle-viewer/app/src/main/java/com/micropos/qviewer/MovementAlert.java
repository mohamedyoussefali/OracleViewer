package com.micropos.qviewer;

import android.app.AlarmManager;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Movement alerts: watches TRANSACTIONS for every movement type the POS or
 * the app writes and posts one notification per change:
 *   - a new movement ("حركة جديدة"),
 *   - an edit of a recent movement ("تعديل حركة"),
 *   - a delete of a recent movement ("حذف حركة").
 *
 * New movements use SEQFLAG, the schema-wide sequence the POS trigger fills on
 * every new TRANSACTIONS row. The first successful look at a connection and
 * fiscal year only remembers the current highest SEQFLAG, so old movements
 * never flood the phone; after that every higher value is one new movement
 * and is reported exactly once.
 *
 * Edits and deletes are found by keeping a snapshot (key + values +
 * fingerprint of header fields and item lines) of the most recent
 * {@link #SNAPSHOT_SIZE} movements per connection + year. Each look compares
 * the live rows with that snapshot: a missing row is a delete, a changed
 * fingerprint is an edit. Rows that only left the window are dropped quietly.
 * The snapshot is created silently on the first look, so nothing old is
 * reported.
 *
 * When it runs:
 *   - while a screen is visible: every 15 seconds and at once when a screen
 *     opens or the internet comes back;
 *   - with the app in the background or closed: a persisted JobScheduler job
 *     that needs the internet, so a movement made while the phone was offline
 *     is reported as soon as the phone is online again.
 *
 * Tapping a notification opens {@link MovementDetailsActivity} for that
 * movement (type + document number + box); for a deleted movement the screen
 * shows the last values known before the delete.
 */
public final class MovementAlert {

    private static final String TAG = "MovementAlert";

    private static final String PREFS = "movement_alerts";
    private static final String CHANNEL_ID = "movement_alerts";
    private static final String PREFIX_LAST = "last:";
    private static final String PREFIX_KEYS = "seen:";
    private static final String PREFIX_SNAP = "snap:";
    private static final String KEY_NOTIF_NEXT = "notif_next";
    /** Pending alerts (encoded), kept until the user taps each one. */
    private static final String KEY_PENDING = "pending";
    /** Ids of the pending alerts that are currently posted in the shade. */
    private static final String KEY_SHOWN = "shown";

    static final String EXTRA_OWNER = "mv_owner";
    static final String EXTRA_TYPE = "mv_type";
    static final String EXTRA_DOC = "mv_doc";
    static final String EXTRA_WSID = "mv_wsid";
    static final String EXTRA_EVENT = "mv_event";
    static final String EXTRA_NAME = "mv_name";
    static final String EXTRA_DATE = "mv_date";
    static final String EXTRA_AMOUNT = "mv_amount";
    static final String EXTRA_NOTES = "mv_notes";
    static final String EXTRA_NOTIF_ID = "mv_notif_id";

    static final String EVENT_NEW = "new";
    static final String EVENT_EDIT = "edit";
    static final String EVENT_DELETE = "delete";

    private static final int JOB_ID = 8803;
    /** Wait before the closed-app job connects to Oracle again. */
    private static final long RECHECK_MS = 60L * 1000L;
    /** Wake-up while the app is closed, even if the system delays the job. */
    private static final long ALARM_INTERVAL_MS = 2L * 60L * 1000L;
    private static final long FOREGROUND_POLL_MS = 15000L;
    private static final long NETWORK_DEBOUNCE_MS = 20000L;
    private static final int NOTIFY_BASE = 20000;
    /** Summary notification shown when more than MAX_VISIBLE alerts wait. */
    private static final int NOTIFY_SUMMARY = NOTIFY_BASE - 1;
    /** Android keeps at most 50 alerts per app; stay below it. */
    private static final int MAX_VISIBLE = 40;
    /** Oldest pending alerts are dropped beyond this many. */
    private static final int MAX_PENDING = 500;
    private static final int PAGE = 200;
    private static final int MAX_SEEN = 600;
    /** How many of the newest movements are watched for edits and deletes. */
    private static final int SNAPSHOT_SIZE = 300;
    /** Printable separator: XML (SharedPreferences) rejects control characters. */
    private static final char SEP = '\u241E';
    private static final char LIST_SEP = '\u241F';
    private static final int SNAP_FIELDS = 20;
    static final String ACTION_DISMISS = "com.micropos.qviewer.ACTION_MOVEMENT_DISMISS";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Object LOCK = new Object();

    private static Context appContext;
    private static boolean checking;
    private static boolean attached;
    private static int startedActivities;
    private static long lastNetworkCheck = 0L;

    private MovementAlert() { }

    /** One new movement read from TRANSACTIONS, only what the alert needs. */
    private static final class NewMovement {
        long seq;
        int documentNo;
        int type;
        int wsid;
        String owner;
        String typeName;
        String notes;
        String party;
        Date date;
        double amount;
    }

    /**
     * One movement as the snapshot remembers it: display values for the
     * notification plus a fingerprint of every watched field for change
     * detection.
     */
    private static final class Snapshot {
        long seq;
        int type;
        int documentNo;
        int wsid;
        String typeName = "";
        long dateMillis;
        long amountCents;
        String notes = "";
        long cashCents;
        long visaCents;
        boolean posted;
        String partyCode = "";
        long empId;
        long linesCount;
        long linesTotalCents;
        long linesUpCents;
        long linesQtyMilli;
        long linesDiscCents;
        long linesNetCents;
        String headerFingerprint = "";
        String fingerprint = "";

        String key() {
            return type + ":" + documentNo + ":" + wsid;
        }

        double amount() {
            return amountCents / 100.0;
        }

        String encode() {
            StringBuilder b = new StringBuilder();
            b.append(seq).append(SEP)
                    .append(type).append(SEP)
                    .append(documentNo).append(SEP)
                    .append(wsid).append(SEP)
                    .append(clean(typeName)).append(SEP)
                    .append(dateMillis).append(SEP)
                    .append(amountCents).append(SEP)
                    .append(clean(notes)).append(SEP)
                    .append(cashCents).append(SEP)
                    .append(visaCents).append(SEP)
                    .append(posted ? 1 : 0).append(SEP)
                    .append(clean(partyCode)).append(SEP)
                    .append(empId).append(SEP)
                    .append(linesCount).append(SEP)
                    .append(linesTotalCents).append(SEP)
                    .append(linesUpCents).append(SEP)
                    .append(linesQtyMilli).append(SEP)
                    .append(linesDiscCents).append(SEP)
                    .append(linesNetCents).append(SEP)
                    .append(clean(fingerprint));
            return b.toString();
        }

        static Snapshot decode(String raw) {
            if (raw == null) return null;
            String[] p = raw.split(String.valueOf(SEP), -1);
            if (p.length < SNAP_FIELDS) return null;
            try {
                Snapshot s = new Snapshot();
                s.seq = Long.parseLong(p[0]);
                s.type = Integer.parseInt(p[1]);
                s.documentNo = Integer.parseInt(p[2]);
                s.wsid = Integer.parseInt(p[3]);
                s.typeName = p[4];
                s.dateMillis = Long.parseLong(p[5]);
                s.amountCents = Long.parseLong(p[6]);
                s.notes = p[7];
                s.cashCents = Long.parseLong(p[8]);
                s.visaCents = Long.parseLong(p[9]);
                s.posted = "1".equals(p[10]);
                s.partyCode = p[11];
                s.empId = Long.parseLong(p[12]);
                s.linesCount = Long.parseLong(p[13]);
                s.linesTotalCents = Long.parseLong(p[14]);
                s.linesUpCents = Long.parseLong(p[15]);
                s.linesQtyMilli = Long.parseLong(p[16]);
                s.linesDiscCents = Long.parseLong(p[17]);
                s.linesNetCents = Long.parseLong(p[18]);
                s.fingerprint = p[19];
                return s;
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    /**
     * One alert that stays pending in the notification bar until the user taps
     * it. It is stored in SharedPreferences, so it survives the app closing,
     * the phone losing internet, and a reboot.
     */
    private static final class PendingEvent {
        int id;
        String kind = "";
        String owner = "";
        int type;
        int documentNo;
        int wsid;
        String typeName = "";
        long dateMillis;
        long amountCents;
        String notes = "";
        String party = "";
        long createdAt;
        List<String> changes = new ArrayList<String>();

        String encode() {
            StringBuilder b = new StringBuilder();
            b.append(id).append(SEP)
                    .append(clean(kind)).append(SEP)
                    .append(clean(owner)).append(SEP)
                    .append(type).append(SEP)
                    .append(documentNo).append(SEP)
                    .append(wsid).append(SEP)
                    .append(clean(typeName)).append(SEP)
                    .append(dateMillis).append(SEP)
                    .append(amountCents).append(SEP)
                    .append(clean(notes)).append(SEP)
                    .append(clean(party)).append(SEP)
                    .append(createdAt).append(SEP)
                    .append(changesText());
            return b.toString();
        }

        String changesText() {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < changes.size(); i++) {
                if (i > 0) b.append(LIST_SEP);
                b.append(clean(changes.get(i)));
            }
            return b.toString();
        }

        static PendingEvent decode(String raw) {
            if (raw == null) return null;
            String[] p = raw.split(String.valueOf(SEP), -1);
            if (p.length < 13) return null;
            try {
                PendingEvent e = new PendingEvent();
                e.id = Integer.parseInt(p[0]);
                e.kind = p[1];
                e.owner = p[2];
                e.type = Integer.parseInt(p[3]);
                e.documentNo = Integer.parseInt(p[4]);
                e.wsid = Integer.parseInt(p[5]);
                e.typeName = p[6];
                e.dateMillis = Long.parseLong(p[7]);
                e.amountCents = Long.parseLong(p[8]);
                e.notes = p[9];
                e.party = p[10];
                e.createdAt = Long.parseLong(p[11]);
                if (p[12].length() > 0) {
                    for (String c : p[12].split(String.valueOf(LIST_SEP), -1)) {
                        if (c.length() > 0) e.changes.add(c);
                    }
                }
                return e;
            } catch (NumberFormatException ex) {
                return null;
            }
        }
    }

    private static final Comparator<PendingEvent> BY_ID = new Comparator<PendingEvent>() {
        @Override public int compare(PendingEvent a, PendingEvent b) {
            return a.id < b.id ? -1 : (a.id > b.id ? 1 : 0);
        }
    };

    /** Called once from QViewerApp.onCreate. */
    public static void attach(final Application app) {
        appContext = app.getApplicationContext();
        synchronized (LOCK) {
            if (attached) {
                return;
            }
            attached = true;
        }
        scheduleNow(app);
        scheduleAlarm(app);
        watchNetwork(app);
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(android.app.Activity a, Bundle state) { }
            @Override public void onActivityStarted(android.app.Activity a) {
                startedActivities++;
                if (startedActivities == 1) {
                    MAIN.removeCallbacks(POLL);
                    MAIN.post(POLL);
                }
            }
            @Override public void onActivityResumed(android.app.Activity a) { }
            @Override public void onActivityPaused(android.app.Activity a) { }
            @Override public void onActivityStopped(android.app.Activity a) {
                startedActivities--;
                if (startedActivities <= 0) {
                    startedActivities = 0;
                    MAIN.removeCallbacks(POLL);
                }
            }
            @Override public void onActivitySaveInstanceState(android.app.Activity a, Bundle state) { }
            @Override public void onActivityDestroyed(android.app.Activity a) { }
        });
    }

    private static final Runnable POLL = new Runnable() {
        @Override public void run() {
            checkAsync();
            MAIN.postDelayed(this, FOREGROUND_POLL_MS);
        }
    };

    /**
     * While the app process is alive: when the phone gets internet again, look
     * at once, so changes made while offline are reported right away.
     */
    private static void watchNetwork(Context app) {
        try {
            final ConnectivityManager cm = (ConnectivityManager)
                    app.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            NetworkRequest request = new NetworkRequest.Builder()
                    .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build();
            cm.registerNetworkCallback(request, new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) {
                    long now = System.currentTimeMillis();
                    if (now - lastNetworkCheck < NETWORK_DEBOUNCE_MS) return;
                    lastNetworkCheck = now;
                    checkAsync();
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "network watcher failed: " + t);
        }
    }

    /** Starts one look at the database in a background thread (skips overlaps). */
    public static void checkAsync() {
        final Context ctx = appContext;
        if (ctx == null) return;
        synchronized (LOCK) {
            if (checking) return;
            checking = true;
        }
        EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                try {
                    runCheck(ctx);
                } finally {
                    synchronized (LOCK) {
                        checking = false;
                    }
                }
            }
        });
    }

    /** The closed-app job asks the system to run a check when internet is there. */
    public static void scheduleNow(Context ctx) {
        scheduleJob(ctx, 0L);
    }

    /** Periodic wake-up that keeps the closed-app check running on time. */
    public static void scheduleAlarm(Context ctx) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent intent = new Intent(ctx, MovementAlarmReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(ctx, 0, intent, flags);
            long trigger = System.currentTimeMillis() + ALARM_INTERVAL_MS;
            if (Build.VERSION.SDK_INT >= 23) {
                try {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
                } catch (Throwable t) {
                    am.set(AlarmManager.RTC_WAKEUP, trigger, pi);
                }
            } else {
                am.set(AlarmManager.RTC_WAKEUP, trigger, pi);
            }
        } catch (Throwable t) {
            Log.w(TAG, "alarm failed: " + t);
        }
    }

    /** Next background check, at least RECHECK_MS from now, once internet is there. */
    public static void scheduleRecheck(Context ctx) {
        scheduleJob(ctx, RECHECK_MS);
    }

    private static void scheduleJob(Context ctx, long minLatencyMs) {
        JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        try {
            JobInfo.Builder builder = new JobInfo.Builder(JOB_ID,
                    new ComponentName(ctx, MovementJobService.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true);
            if (minLatencyMs > 0L) {
                builder.setMinimumLatency(minLatencyMs);
            }
            int result = js.schedule(builder.build());
            if (result != JobScheduler.RESULT_SUCCESS) {
                Log.w(TAG, "job not scheduled: " + result);
            }
        } catch (Throwable t) {
            Log.w(TAG, "job failed: " + t);
        }
    }

    /** True when the phone has a network the app may use. */
    private static boolean hasNetwork(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * One look at TRANSACTIONS: baseline on the first run, then a notification
     * for every new movement (higher SEQFLAG), every edited movement and every
     * deleted movement among the watched recent rows.
     */
    public static void runCheck(Context ctx) {
        synchronized (LOCK) {
            if (!hasNetwork(ctx)) {
                return;
            }
            Connection connection = null;
            try {
                DbConfig.init(ctx);
                String owner = DbConfig.owner(DbConfig.active());
                String scope = scopeKey(ctx, owner);
                SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                String lastKey = PREFIX_LAST + scope;
                String seenKey = PREFIX_KEYS + scope;
                String snapKey = PREFIX_SNAP + scope;

                connection = connect();
                long maxSeq = readMaxSeq(connection, owner);
                List<Snapshot> current = readSnapshot(connection, owner);
                attachLines(connection, owner, current);

                if (!prefs.contains(lastKey)) {
                    // First look at this connection and year: remember, do not notify.
                    prefs.edit()
                            .putLong(lastKey, maxSeq)
                            .putStringSet(snapKey, encodeSnapshot(current))
                            .apply();
                    return;
                }

                long last = prefs.getLong(lastKey, 0L);
                boolean hadSnapshot = prefs.contains(snapKey);
                Map<String, Snapshot> before = hadSnapshot
                        ? decodeSnapshot(prefs.getStringSet(snapKey, new HashSet<String>()))
                        : new HashMap<String, Snapshot>();
                Map<String, Snapshot> after = new HashMap<String, Snapshot>();
                for (Snapshot s : current) {
                    after.put(s.key(), s);
                }

                NotificationManager nm = (NotificationManager)
                        ctx.getSystemService(Context.NOTIFICATION_SERVICE);

                Set<String> seen = new HashSet<String>(
                        prefs.getStringSet(seenKey, new HashSet<String>()));
                long newLast = last;
                Set<String> fresh = new HashSet<String>();
                boolean seenChanged = false;
                List<PendingEvent> created = new ArrayList<PendingEvent>();
                int nextCounter = prefs.getInt(KEY_NOTIF_NEXT, 0);

                // 1) New movements: SEQFLAG above the watermark.
                if (maxSeq > last) {
                    List<NewMovement> rows = readNew(connection, owner, last);
                    if (rows.isEmpty()) {
                        newLast = maxSeq;
                    } else {
                        for (NewMovement m : rows) {
                            if (m.seq > newLast) {
                                newLast = m.seq;
                            }
                            String key = m.type + ":" + m.documentNo + ":" + m.wsid + ":" + m.seq;
                            fresh.add(key);
                            if (seen.contains(key)) {
                                continue;
                            }
                            // A known movement that got a new SEQFLAG is an edit, not a new one.
                            Snapshot known = before.get(m.type + ":" + m.documentNo + ":" + m.wsid);
                            if (known != null && known.seq != m.seq) {
                                continue;
                            }
                            seen.add(key);
                            seenChanged = true;
                            int notifId = NOTIFY_BASE + (nextCounter % 1000000);
                            nextCounter++;
                            created.add(newEvent(notifId, EVENT_NEW, owner, m.type,
                                    m.documentNo, m.wsid, m.typeName,
                                    m.date == null ? 0L : m.date.getTime(),
                                    m.amount, m.notes, m.party, null));
                        }
                    }
                }
                if (seen.size() > MAX_SEEN) {
                    seen = fresh;
                    seenChanged = true;
                }

                // 2) Edits and deletes: only after a snapshot already exists.
                if (hadSnapshot) {
                    long minSeq = Long.MAX_VALUE;
                    for (Snapshot s : current) {
                        if (s.seq < minSeq) {
                            minSeq = s.seq;
                        }
                    }
                    for (Snapshot old : before.values()) {
                        if (after.containsKey(old.key())) {
                            continue;
                        }
                        if (current.isEmpty() || old.seq < minSeq) {
                            // Fell out of the watched window, not deleted.
                            continue;
                        }
                        int notifId = NOTIFY_BASE + (nextCounter % 1000000);
                        nextCounter++;
                        created.add(newEvent(notifId, EVENT_DELETE, owner, old.type,
                                old.documentNo, old.wsid, old.typeName, old.dateMillis,
                                old.amount(), old.notes, "", null));
                    }
                    for (Snapshot cur : current) {
                        Snapshot old = before.get(cur.key());
                        if (old == null) {
                            continue;
                        }
                        if (cur.fingerprint.equals(old.fingerprint)) {
                            continue;
                        }
                        List<String> changes = diffLabels(old, cur);
                        int notifId = NOTIFY_BASE + (nextCounter % 1000000);
                        nextCounter++;
                        created.add(newEvent(notifId, EVENT_EDIT, owner, cur.type,
                                cur.documentNo, cur.wsid, cur.typeName, cur.dateMillis,
                                cur.amount(), cur.notes, "", changes));
                    }
                }

                SharedPreferences.Editor editor = prefs.edit();
                if (newLast != last) {
                    editor.putLong(lastKey, newLast);
                }
                if (seenChanged) {
                    editor.putStringSet(seenKey, seen);
                }
                if (!hadSnapshot || !current.isEmpty()) {
                    editor.putStringSet(snapKey, encodeSnapshot(current));
                }
                if (!created.isEmpty()) {
                    Set<String> pendingSet = new HashSet<String>(
                            prefs.getStringSet(KEY_PENDING, new HashSet<String>()));
                    for (PendingEvent ev : created) {
                        pendingSet.add(ev.encode());
                    }
                    if (pendingSet.size() > MAX_PENDING) {
                        pendingSet = trimPending(nm, pendingSet);
                    }
                    editor.putStringSet(KEY_PENDING, pendingSet);
                    editor.putInt(KEY_NOTIF_NEXT, nextCounter % 1000000);
                }
                editor.apply();
                dispatchPending(ctx, nm, prefs);
            } catch (Throwable t) {
                Log.w(TAG, "check failed: " + t);
            } finally {
                if (connection != null) {
                    try {
                        connection.close();
                    } catch (Throwable ignored) { }
                }
            }
        }
    }

    /** Connections and years keep separate watermarks. */
    private static String scopeKey(Context ctx, String owner) {
        String raw = DbConfig.activeId(ctx) + "|" + owner + "|" + DbConfig.host()
                + ":" + DbConfig.port() + ":" + DbConfig.sid();
        StringBuilder safe = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            boolean ok = (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9') || ch == '_' || ch == '-' || ch == '.';
            safe.append(ok ? ch : '_');
        }
        return safe.toString();
    }

    private static long readMaxSeq(Connection connection, String owner) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(
                "SELECT NVL(MAX(t.SEQFLAG), 0) FROM " + owner + ".TRANSACTIONS t");
        try {
            ResultSet rs = statement.executeQuery();
            try {
                return rs.next() ? rs.getLong(1) : 0L;
            } finally {
                rs.close();
            }
        } finally {
            statement.close();
        }
    }

    private static List<NewMovement> readNew(Connection connection, String owner, long last)
            throws SQLException {
        PreparedStatement statement = connection.prepareStatement(
                "SELECT * FROM ("
                        + " SELECT t.SEQFLAG AS SEQ, t.TRANS_NO, t.TRANS_TYPE, t.TRANS_WSID,"
                        + " t.TRANS_NAME, t.TRANS_DATE, t.TRANS_NOTES,"
                        + " NVL(t.FINAL_NET, 0) AS FINAL_NET,"
                        + " NVL(t.TRANS_NET_ITEMS, 0) AS NET_ITEMS,"
                        + " NVL(t.TRANS_TOT_ITEMS, 0) AS TOT_ITEMS,"
                        + " NVL((SELECT MAX(cv.CV_NAME) FROM " + owner + ".CUSTOMERS_VENDORS cv"
                        + " WHERE cv.CV_ID = t.CV_ID AND cv.CV_TYPE = t.CV_TYPE), ' ') AS CV_NAME"
                        + " FROM " + owner + ".TRANSACTIONS t"
                        + " WHERE t.SEQFLAG IS NOT NULL AND t.SEQFLAG > ?"
                        + " ORDER BY t.SEQFLAG ASC"
                        + ") WHERE ROWNUM <= " + PAGE);
        try {
            statement.setLong(1, last);
            ResultSet rs = statement.executeQuery();
            List<NewMovement> rows = new ArrayList<NewMovement>();
            try {
                while (rs.next()) {
                    NewMovement m = new NewMovement();
                    m.seq = rs.getLong("SEQ");
                    m.documentNo = rs.getInt("TRANS_NO");
                    m.type = rs.getInt("TRANS_TYPE");
                    m.wsid = rs.getInt("TRANS_WSID");
                    m.owner = owner;
                    m.typeName = MovementDetails.typeLabel(m.type, rs.getString("TRANS_NAME"));
                    m.date = rs.getTimestamp("TRANS_DATE");
                    m.notes = trim(rs.getString("TRANS_NOTES"));
                    m.party = trim(rs.getString("CV_NAME"));
                    double finalNet = rs.getDouble("FINAL_NET");
                    double netItems = rs.getDouble("NET_ITEMS");
                    double total = rs.getDouble("TOT_ITEMS");
                    double net = Math.abs(finalNet) > 0.005 ? finalNet
                            : (Math.abs(netItems) > 0.005 ? netItems : total);
                    m.amount = Math.abs(net);
                    rows.add(m);
                }
            } finally {
                rs.close();
            }
            return rows;
        } finally {
            statement.close();
        }
    }

    /** The newest SNAPSHOT_SIZE movements by SEQFLAG, header fields only. */
    private static List<Snapshot> readSnapshot(Connection connection, String owner)
            throws SQLException {
        PreparedStatement statement = connection.prepareStatement(
                "SELECT * FROM ("
                        + " SELECT t.SEQFLAG AS SEQ, t.TRANS_NO, t.TRANS_TYPE, t.TRANS_WSID,"
                        + " t.TRANS_NAME, t.TRANS_DATE, t.TRANS_NOTES,"
                        + " NVL(t.FINAL_NET, 0) AS FINAL_NET,"
                        + " NVL(t.TRANS_NET_ITEMS, 0) AS NET_ITEMS,"
                        + " NVL(t.TRANS_TOT_ITEMS, 0) AS TOT_ITEMS,"
                        + " NVL(t.TRANS_DISC_VAL, 0) AS DISC_VAL,"
                        + " NVL(t.CASH_PAYMENT, 0) AS CASH_PAYMENT,"
                        + " NVL(t.VISA_PAYMENT, 0) AS VISA_PAYMENT,"
                        + " NVL(t.POSTED, ' ') AS POSTED,"
                        + " NVL(t.CV_ID, 0) AS CV_ID, NVL(t.CV_TYPE, 0) AS CV_TYPE,"
                        + " NVL(t.EMP_ID, 0) AS EMP_ID,"
                        + " NVL(t.WAR_ID, 0) AS WAR_ID, NVL(t.WAR_ID_TO, 0) AS WAR_ID_TO,"
                        + " NVL(t.SALES_TYPE, 0) AS SALES_TYPE, t.CHQNO, t.CHQDATE"
                        + " FROM " + owner + ".TRANSACTIONS t"
                        + " WHERE t.SEQFLAG IS NOT NULL"
                        + " ORDER BY t.SEQFLAG DESC"
                        + ") WHERE ROWNUM <= " + SNAPSHOT_SIZE);
        try {
            ResultSet rs = statement.executeQuery();
            List<Snapshot> rows = new ArrayList<Snapshot>();
            try {
                while (rs.next()) {
                    Snapshot s = new Snapshot();
                    s.seq = rs.getLong("SEQ");
                    s.documentNo = rs.getInt("TRANS_NO");
                    s.type = rs.getInt("TRANS_TYPE");
                    s.wsid = rs.getInt("TRANS_WSID");
                    String rawName = trim(rs.getString("TRANS_NAME"));
                    s.typeName = MovementDetails.typeLabel(s.type, rawName);
                    Date date = rs.getTimestamp("TRANS_DATE");
                    s.dateMillis = date == null ? 0L : date.getTime();
                    s.notes = trim(rs.getString("TRANS_NOTES"));
                    double finalNet = rs.getDouble("FINAL_NET");
                    double netItems = rs.getDouble("NET_ITEMS");
                    double total = rs.getDouble("TOT_ITEMS");
                    double net = Math.abs(finalNet) > 0.005 ? finalNet
                            : (Math.abs(netItems) > 0.005 ? netItems : total);
                    s.amountCents = cents(Math.abs(net));
                    s.cashCents = cents(rs.getDouble("CASH_PAYMENT"));
                    s.visaCents = cents(rs.getDouble("VISA_PAYMENT"));
                    s.posted = "T".equalsIgnoreCase(trim(rs.getString("POSTED")));
                    int cvId = rs.getInt("CV_ID");
                    int cvType = rs.getInt("CV_TYPE");
                    s.partyCode = cvType + ":" + cvId;
                    s.empId = rs.getLong("EMP_ID");
                    long chqDate = rs.getTimestamp("CHQDATE") == null ? 0L
                            : rs.getTimestamp("CHQDATE").getTime();
                    String chqNo = trim(rs.getString("CHQNO"));
                    s.headerFingerprint = clean(rawName) + "|" + s.dateMillis + "|"
                            + clean(s.notes) + "|" + cents(finalNet) + "|" + cents(netItems)
                            + "|" + cents(total) + "|" + cents(rs.getDouble("DISC_VAL"))
                            + "|" + s.cashCents + "|" + s.visaCents + "|" + (s.posted ? "T" : "F")
                            + "|" + s.partyCode + "|" + s.empId + "|" + rs.getLong("WAR_ID")
                            + "|" + rs.getLong("WAR_ID_TO") + "|" + rs.getLong("SALES_TYPE")
                            + "|" + clean(chqNo) + "|" + chqDate;
                    rows.add(s);
                }
            } finally {
                rs.close();
            }
            return rows;
        } finally {
            statement.close();
        }
    }

    /**
     * Adds the item-line totals of the snapshot movements and completes each
     * fingerprint, so an edit of the lines alone is seen even if the header
     * totals were not touched.
     */
    private static void attachLines(Connection connection, String owner, List<Snapshot> rows)
            throws SQLException {
        if (rows.isEmpty()) {
            return;
        }
        Map<String, Snapshot> byKey = new HashMap<String, Snapshot>();
        Set<Integer> docNumbers = new HashSet<Integer>();
        for (Snapshot s : rows) {
            byKey.put(s.key(), s);
            docNumbers.add(s.documentNo);
        }
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT TRANS_TYPE, TRANS_NO, TRA_DET_WSID, COUNT(*) AS CNT,")
                .append(" SUM(NVL(TRA_DET_TOTALITEM, 0)) AS TOT,")
                .append(" SUM(NVL(TRA_DET_UNIT_PRICE, 0)) AS UP,")
                .append(" SUM(NVL(QTYIN_PUR, 0) + NVL(QTYOUT_SAL, 0) + NVL(QTYIN_RSAL, 0)")
                .append(" + NVL(QTYOUT_RPUR, 0) + NVL(QTYIN, 0) + NVL(QTYOUT, 0)) AS QTY,")
                .append(" SUM(NVL(TRA_DET_DISC_VAL, 0)) AS DISC,")
                .append(" SUM(NVL(TRA_DET_NET_PRICE, 0)) AS NETP")
                .append(" FROM ").append(owner).append(".TRANSACTION_DETAILS")
                .append(" WHERE TRANS_NO IN (");
        for (int i = 0; i < docNumbers.size(); i++) {
            if (i > 0) sql.append(',');
            sql.append('?');
        }
        sql.append(") GROUP BY TRANS_TYPE, TRANS_NO, TRA_DET_WSID");

        PreparedStatement statement = connection.prepareStatement(sql.toString());
        try {
            int index = 1;
            for (Integer no : docNumbers) {
                statement.setInt(index++, no.intValue());
            }
            ResultSet rs = statement.executeQuery();
            try {
                while (rs.next()) {
                    String key = rs.getInt("TRANS_TYPE") + ":" + rs.getInt("TRANS_NO")
                            + ":" + rs.getInt("TRA_DET_WSID");
                    Snapshot s = byKey.get(key);
                    if (s == null) {
                        continue;
                    }
                    s.linesCount = rs.getLong("CNT");
                    s.linesTotalCents = cents(rs.getDouble("TOT"));
                    s.linesUpCents = cents(rs.getDouble("UP"));
                    s.linesQtyMilli = Math.round(rs.getDouble("QTY") * 1000.0);
                    s.linesDiscCents = cents(rs.getDouble("DISC"));
                    s.linesNetCents = cents(rs.getDouble("NETP"));
                }
            } finally {
                rs.close();
            }
            for (Snapshot s : rows) {
                s.fingerprint = s.headerFingerprint + "|L|" + s.linesCount + "|"
                        + s.linesTotalCents + "|" + s.linesUpCents + "|" + s.linesQtyMilli
                        + "|" + s.linesDiscCents + "|" + s.linesNetCents;
            }
        } finally {
            statement.close();
        }
    }

    private static Set<String> encodeSnapshot(List<Snapshot> rows) {
        Set<String> out = new HashSet<String>();
        for (Snapshot s : rows) {
            out.add(s.encode());
        }
        return out;
    }

    private static Map<String, Snapshot> decodeSnapshot(Set<String> raw) {
        Map<String, Snapshot> out = new HashMap<String, Snapshot>();
        if (raw == null) {
            return out;
        }
        for (String line : raw) {
            Snapshot s = Snapshot.decode(line);
            if (s != null) {
                out.put(s.key(), s);
            }
        }
        return out;
    }

    /** Human labels for what changed between two snapshots of one movement. */
    private static List<String> diffLabels(Snapshot old, Snapshot cur) {
        List<String> out = new ArrayList<String>();
        if (!old.typeName.equals(cur.typeName)) {
            out.add("النوع: من " + old.typeName + " إلى " + cur.typeName);
        }
        if (old.dateMillis != cur.dateMillis) {
            out.add("التاريخ: من " + dateText(old.dateMillis) + " إلى " + dateText(cur.dateMillis));
        }
        if (old.amountCents != cur.amountCents) {
            out.add("المبلغ: من " + moneyCents(old.amountCents) + " إلى " + moneyCents(cur.amountCents));
        }
        if (old.cashCents != cur.cashCents) {
            out.add("نقدي: من " + moneyCents(old.cashCents) + " إلى " + moneyCents(cur.cashCents));
        }
        if (old.visaCents != cur.visaCents) {
            out.add("فيزا: من " + moneyCents(old.visaCents) + " إلى " + moneyCents(cur.visaCents));
        }
        if (!old.notes.equals(cur.notes)) {
            out.add("الملاحظات: من " + notesText(old.notes) + " إلى " + notesText(cur.notes));
        }
        if (old.posted != cur.posted) {
            out.add("الحالة: " + (cur.posted ? "مرحّلة" : "غير مرحّلة"));
        }
        if (!old.partyCode.equals(cur.partyCode)) {
            out.add("الطرف (العميل / المورد)");
        }
        if (old.empId != cur.empId) {
            out.add("الموظف");
        }
        if (old.linesCount != cur.linesCount || old.linesTotalCents != cur.linesTotalCents
                || old.linesUpCents != cur.linesUpCents || old.linesQtyMilli != cur.linesQtyMilli
                || old.linesDiscCents != cur.linesDiscCents || old.linesNetCents != cur.linesNetCents) {
            out.add("الأصناف (عدد الأصناف من " + old.linesCount + " إلى " + cur.linesCount
                    + "، إجمالي الأصناف من " + moneyCents(old.linesTotalCents) + " إلى "
                    + moneyCents(cur.linesTotalCents) + ")");
        }
        if (out.isEmpty() && !old.fingerprint.equals(cur.fingerprint)) {
            out.add("بيانات الحركة");
        }
        return out;
    }

    private static PendingEvent newEvent(int id, String kind, String owner, int type,
                                         int documentNo, int wsid, String typeName,
                                         long dateMillis, double amount, String notes,
                                         String party, List<String> changes) {
        PendingEvent e = new PendingEvent();
        e.id = id;
        e.kind = kind == null ? "" : kind;
        e.owner = owner == null ? "" : owner;
        e.type = type;
        e.documentNo = documentNo;
        e.wsid = wsid;
        e.typeName = typeName == null ? "" : typeName;
        e.dateMillis = dateMillis;
        e.amountCents = cents(amount);
        e.notes = notes == null ? "" : notes;
        e.party = party == null ? "" : party;
        e.createdAt = System.currentTimeMillis();
        if (changes != null) {
            e.changes.addAll(changes);
        }
        return e;
    }

    /** Keeps the newest MAX_PENDING alerts and removes the oldest ones. */
    private static Set<String> trimPending(NotificationManager nm, Set<String> raw) {
        List<PendingEvent> all = new ArrayList<PendingEvent>();
        for (String line : raw) {
            PendingEvent e = PendingEvent.decode(line);
            if (e != null) all.add(e);
        }
        Collections.sort(all, BY_ID);
        Set<String> out = new HashSet<String>();
        int drop = all.size() - MAX_PENDING;
        for (int i = 0; i < all.size(); i++) {
            if (i < drop) {
                if (nm != null) {
                    try {
                        nm.cancel(all.get(i).id);
                    } catch (Throwable ignored) { }
                }
                continue;
            }
            out.add(all.get(i).encode());
        }
        return out;
    }

    /** Shows every pending alert that fits (at most MAX_VISIBLE) plus an overflow summary. */
    private static void dispatchPending(Context ctx, NotificationManager nm,
                                        SharedPreferences prefs) {
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 24 && !nm.areNotificationsEnabled()) return;
        Set<String> pendingRaw = new HashSet<String>(
                prefs.getStringSet(KEY_PENDING, new HashSet<String>()));
        if (pendingRaw.isEmpty()) {
            try {
                nm.cancel(NOTIFY_SUMMARY);
            } catch (Throwable ignored) { }
            return;
        }
        List<PendingEvent> pending = new ArrayList<PendingEvent>();
        for (String raw : pendingRaw) {
            PendingEvent e = PendingEvent.decode(raw);
            if (e != null) pending.add(e);
        }
        if (pending.isEmpty()) {
            return;
        }
        Collections.sort(pending, BY_ID);

        Set<Integer> active = null;
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                active = new HashSet<Integer>();
                for (StatusBarNotification sbn : nm.getActiveNotifications()) {
                    active.add(sbn.getId());
                }
            } catch (Throwable t) {
                active = null;
            }
        }

        Set<String> shown = new HashSet<String>(
                prefs.getStringSet(KEY_SHOWN, new HashSet<String>()));
        Set<String> pendingIds = new HashSet<String>();
        for (PendingEvent e : pending) {
            pendingIds.add(String.valueOf(e.id));
        }
        shown.retainAll(pendingIds);

        Set<String> newShown = new HashSet<String>(shown);
        int visible = 0;
        if (active != null) {
            for (Integer id : active) {
                if (id >= NOTIFY_BASE && id < NOTIFY_BASE + 1000000) visible++;
            }
        } else {
            for (PendingEvent e : pending) {
                if (shown.contains(String.valueOf(e.id))) visible++;
            }
        }

        List<PendingEvent> overflow = new ArrayList<PendingEvent>();
        for (PendingEvent e : pending) {
            String key = String.valueOf(e.id);
            if (shown.contains(key) && (active == null || active.contains(e.id))) {
                continue;
            }
            if (visible < MAX_VISIBLE) {
                notifyEvent(ctx, nm, e);
                newShown.add(key);
                visible++;
            } else {
                overflow.add(e);
            }
        }

        if (!newShown.equals(shown)) {
            prefs.edit().putStringSet(KEY_SHOWN, newShown).apply();
        }
        if (overflow.isEmpty()) {
            try {
                nm.cancel(NOTIFY_SUMMARY);
            } catch (Throwable ignored) { }
        } else {
            notifySummary(ctx, nm, overflow, pending.size());
        }
    }

    /** The alert was tapped: remove it from the pending list so it never comes back. */
    public static void markOpened(Context ctx, int notifId) {
        forget(ctx, notifId);
    }

    /** The alert was swiped away: also remove it from the pending list. */
    static void markDismissed(Context ctx, int notifId) {
        forget(ctx, notifId);
    }

    private static void forget(Context ctx, int notifId) {
        if (ctx == null || notifId < NOTIFY_BASE || notifId >= NOTIFY_BASE + 1000000) {
            return;
        }
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            Set<String> pendingRaw = new HashSet<String>(
                    prefs.getStringSet(KEY_PENDING, new HashSet<String>()));
            Set<String> kept = new HashSet<String>();
            boolean removed = false;
            for (String raw : pendingRaw) {
                PendingEvent e = PendingEvent.decode(raw);
                if (e != null && e.id == notifId) {
                    removed = true;
                    continue;
                }
                kept.add(raw);
            }
            Set<String> shown = new HashSet<String>(
                    prefs.getStringSet(KEY_SHOWN, new HashSet<String>()));
            boolean shownRemoved = shown.remove(String.valueOf(notifId));
            if (removed || shownRemoved) {
                SharedPreferences.Editor editor = prefs.edit();
                if (removed) editor.putStringSet(KEY_PENDING, kept);
                if (shownRemoved) editor.putStringSet(KEY_SHOWN, shown);
                editor.apply();
            }
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(notifId);
                dispatchPending(ctx, nm, prefs);
            }
        } catch (Throwable t) {
            Log.w(TAG, "forget failed: " + t);
        }
    }

    private static String eventTitle(PendingEvent e) {
        if (EVENT_NEW.equals(e.kind)) return "حركة جديدة: " + e.typeName;
        if (EVENT_EDIT.equals(e.kind)) return "تعديل حركة: " + e.typeName;
        return "حذف حركة: " + e.typeName;
    }

    private static PendingIntent dismissIntent(Context ctx, int id) {
        Intent dismiss = new Intent(ctx, MovementDismissReceiver.class);
        dismiss.setAction(ACTION_DISMISS);
        dismiss.putExtra(EXTRA_NOTIF_ID, id);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getBroadcast(ctx, id, dismiss, flags);
    }

    /** One more alert than the shade can show: a summary with the waiting ones. */
    private static void notifySummary(Context ctx, NotificationManager nm,
                                      List<PendingEvent> overflow, int totalPending) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "تنبيه الحركات", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("تنبيه عند عمل حركة جديدة أو تعديل أو حذف حركة");
            channel.enableVibration(true);
            nm.createNotificationChannel(channel);
        }
        PendingEvent next = overflow.get(0);
        Intent open = buildOpenIntent(ctx, next);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pending = PendingIntent.getActivity(ctx, NOTIFY_SUMMARY, open, flags);

        StringBuilder big = new StringBuilder();
        int lines = Math.min(8, overflow.size());
        for (int i = 0; i < lines; i++) {
            PendingEvent e = overflow.get(i);
            big.append("• ").append(eventTitle(e))
                    .append("  •  مستند ").append(e.documentNo).append("\n");
        }
        if (overflow.size() > lines) {
            big.append("و ").append(overflow.size() - lines).append(" تنبيه أخرى\n");
        }
        big.append("اضغط لعرض أحدث تنبيه معلق");

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, CHANNEL_ID)
                : new Notification.Builder(ctx);
        builder.setContentTitle("تنبيهات حركات معلقة (" + totalPending + ")")
                .setContentText("يوجد " + overflow.size() + " تنبيه إضافي")
                .setStyle(new Notification.BigTextStyle().bigText(big.toString()))
                .setColor(Palette.BLUE)
                .setCategory(Notification.CATEGORY_EVENT)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(pending);
        applyIcon(ctx, builder);
        if (Build.VERSION.SDK_INT >= 26) {
            builder.setChannelId(CHANNEL_ID);
        } else {
            builder.setPriority(Notification.PRIORITY_DEFAULT);
        }
        try {
            nm.notify(NOTIFY_SUMMARY, builder.build());
        } catch (Throwable t) {
            Log.w(TAG, "summary notify failed: " + t);
        }
    }

    private static Intent buildOpenIntent(Context ctx, PendingEvent e) {
        Intent open = new Intent(ctx, MovementDetailsActivity.class);
        open.putExtra(EXTRA_OWNER, e.owner);
        open.putExtra(EXTRA_TYPE, e.type);
        open.putExtra(EXTRA_DOC, e.documentNo);
        open.putExtra(EXTRA_WSID, e.wsid);
        open.putExtra(EXTRA_EVENT, e.kind);
        open.putExtra(EXTRA_NAME, e.typeName);
        open.putExtra(EXTRA_DATE, e.dateMillis);
        open.putExtra(EXTRA_AMOUNT, e.amountCents / 100.0);
        open.putExtra(EXTRA_NOTES, e.notes);
        open.putExtra(EXTRA_NOTIF_ID, e.id);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return open;
    }

    private static void applyIcon(Context ctx, Notification.Builder builder) {
        int appIcon = ctx.getApplicationInfo().icon;
        if (appIcon == 0) {
            builder.setSmallIcon(android.R.drawable.stat_sys_warning);
        } else {
            builder.setSmallIcon(appIcon);
            if (Build.VERSION.SDK_INT >= 23) {
                builder.setLargeIcon(Icon.createWithResource(ctx, appIcon));
            } else {
                builder.setLargeIcon(BitmapFactory.decodeResource(ctx.getResources(), appIcon));
            }
        }
    }

    /**
     * Posts one pending alert; it keeps its own id, so it stays in the shade
     * until the user taps or swipes it.
     */
    private static void notifyEvent(Context ctx, NotificationManager nm, PendingEvent e) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "تنبيه الحركات", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("تنبيه عند عمل حركة جديدة أو تعديل أو حذف حركة");
            channel.enableVibration(true);
            nm.createNotificationChannel(channel);
        }

        PendingIntent pending = PendingIntent.getActivity(ctx, e.id,
                buildOpenIntent(ctx, e), pendingFlags());

        String typeName = e.typeName;
        double amount = e.amountCents / 100.0;
        String notes = e.notes;
        String party = e.party;
        long dateMillis = e.dateMillis;
        String kind = e.kind;
        String title;
        StringBuilder text = new StringBuilder();
        text.append("مستند رقم ").append(e.documentNo);
        if (amount > 0.005) {
            text.append("  •  ").append(Item.amount(amount)).append(" ج.م");
        }
        if (EVENT_NEW.equals(kind)) {
            title = "حركة جديدة: " + typeName;
            if (party.length() > 0) {
                text.append("  •  ").append(party);
            }
        } else if (EVENT_EDIT.equals(kind)) {
            title = "تعديل حركة: " + typeName;
            text.append("  •  تم تعديل: ").append(shortChanges(e.changes));
        } else {
            title = "حذف حركة: " + typeName;
            text.append("  •  تم حذفها من الكاشير");
        }

        StringBuilder big = new StringBuilder();
        if (EVENT_EDIT.equals(kind)) {
            big.append("تم تعديل الحركة");
            for (String c : e.changes) {
                big.append("\n• ").append(c);
            }
            big.append("\n\n");
        } else if (EVENT_DELETE.equals(kind)) {
            big.append("تم حذف الحركة من الكاشير\n\n");
        }
        big.append("النوع: ").append(typeName)
                .append("\nرقم المستند: ").append(e.documentNo);
        if (dateMillis > 0L) {
            big.append("\nالتاريخ: ").append(dateText(dateMillis));
        }
        if (amount > 0.005) {
            big.append("\nالمبلغ: ").append(Item.amount(amount)).append(" ج.م");
        }
        if (EVENT_NEW.equals(kind) && party.length() > 0) {
            big.append("\nالطرف: ").append(party);
        }
        if (notes.length() > 0) {
            big.append("\nملاحظات: ").append(notes);
        }
        big.append("\n").append(EVENT_DELETE.equals(kind)
                ? "اضغط لعرض آخر بيانات معروفة"
                : "اضغط لعرض بيانات الحركة");

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, CHANNEL_ID)
                : new Notification.Builder(ctx);
        builder.setContentTitle(title)
                .setContentText(text.toString())
                .setStyle(new Notification.BigTextStyle().bigText(big.toString()))
                .setColor(Palette.BLUE)
                .setCategory(Notification.CATEGORY_EVENT)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setWhen(e.createdAt > 0L ? e.createdAt : System.currentTimeMillis())
                .setContentIntent(pending)
                .setDeleteIntent(dismissIntent(ctx, e.id));

        applyIcon(ctx, builder);

        if (Build.VERSION.SDK_INT >= 26) {
            builder.setChannelId(CHANNEL_ID);
        } else {
            builder.setPriority(Notification.PRIORITY_HIGH)
                    .setDefaults(Notification.DEFAULT_ALL);
        }

        try {
            nm.notify(e.id, builder.build());
        } catch (Throwable t) {
            Log.w(TAG, "notify failed: " + t);
        }
    }

    private static int pendingFlags() {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return flags;
    }

    /** "المبلغ، الملاحظات" for the collapsed line, at most two changes. */
    private static String shortChanges(List<String> changes) {
        if (changes == null || changes.isEmpty()) {
            return "بيانات الحركة";
        }
        StringBuilder b = new StringBuilder();
        int max = Math.min(2, changes.size());
        for (int i = 0; i < max; i++) {
            if (i > 0) b.append("، ");
            String label = changes.get(i);
            int cut = label.indexOf(':');
            if (cut < 0) cut = label.indexOf('(');
            b.append(cut > 0 ? label.substring(0, cut).trim() : clip(label, 24));
        }
        if (changes.size() > max) {
            b.append(" وغيرها");
        }
        return b.toString();
    }

    private static long cents(double value) {
        return Math.round(value * 100.0);
    }

    private static String moneyCents(long cents) {
        return Item.amount(cents / 100.0) + " ج.م";
    }

    private static String dateText(long millis) {
        if (millis <= 0L) return "—";
        return new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(new Date(millis));
    }

    private static String notesText(String notes) {
        if (notes == null || notes.length() == 0) return "فارغة";
        return "«" + clip(notes, 30) + "»";
    }

    private static String clip(String value, int max) {
        if (value == null) return "";
        if (value.length() <= max) return value;
        return value.substring(0, max) + "…";
    }

    private static String clean(String value) {
        return value == null ? "" : value.replace(SEP, ' ').replace(LIST_SEP, ' ');
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static Connection connect() throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");

        Properties props = new Properties();
        props.setProperty("user", DbConfig.user());
        props.setProperty("password", DbConfig.password());
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "MovementAlert");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }
}
