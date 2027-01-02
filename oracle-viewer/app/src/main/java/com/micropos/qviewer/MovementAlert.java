package com.micropos.qviewer;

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
import android.util.Log;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Movement alerts: watches TRANSACTIONS for new rows (sales, sale returns,
 * purchases, purchase returns, cash receipts / payments, نثريات — every type
 * the POS or the app writes) and posts one notification per new movement.
 *
 * Detection uses SEQFLAG, the schema-wide sequence the POS trigger fills on
 * every new TRANSACTIONS row. The first successful look at a connection and
 * fiscal year only remembers the current highest SEQFLAG, so old movements
 * never flood the phone; after that every higher value is one new movement
 * and is reported exactly once (the watermark and the seen keys are stored in
 * private preferences, per connection + year).
 *
 * When it runs:
 *   - while a screen is visible: every 15 seconds and at once when a screen
 *     opens or the internet comes back;
 *   - with the app in the background or closed: a persisted JobScheduler job
 *     that needs the internet, so a movement made while the phone was offline
 *     is reported as soon as the phone is online again.
 *
 * Tapping a notification opens {@link MovementDetailsActivity} for that
 * movement (type + document number + box).
 */
public final class MovementAlert {

    private static final String TAG = "MovementAlert";

    private static final String PREFS = "movement_alerts";
    private static final String CHANNEL_ID = "movement_alerts";
    private static final String PREFIX_LAST = "last:";
    private static final String PREFIX_KEYS = "seen:";

    static final String EXTRA_OWNER = "mv_owner";
    static final String EXTRA_TYPE = "mv_type";
    static final String EXTRA_DOC = "mv_doc";
    static final String EXTRA_WSID = "mv_wsid";

    private static final int JOB_ID = 8803;
    /** Wait before the closed-app job connects to Oracle again. */
    private static final long RECHECK_MS = 5L * 60L * 1000L;
    private static final long FOREGROUND_POLL_MS = 15000L;
    private static final long NETWORK_DEBOUNCE_MS = 20000L;
    private static final int NOTIFY_BASE = 20000;
    private static final int PAGE = 30;
    private static final int MAX_SEEN = 300;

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
     * at once, so movements made while offline are reported right away.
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
     * One look at TRANSACTIONS: baseline on the first run, then one
     * notification for every row newer than the stored SEQFLAG watermark.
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

                connection = connect();
                long maxSeq = readMaxSeq(connection, owner);
                if (!prefs.contains(lastKey)) {
                    prefs.edit().putLong(lastKey, maxSeq).apply();
                    return;
                }
                long last = prefs.getLong(lastKey, 0L);
                if (maxSeq <= last) {
                    return;
                }

                List<NewMovement> rows = readNew(connection, owner, last);
                if (rows.isEmpty()) {
                    prefs.edit().putLong(lastKey, maxSeq).apply();
                    return;
                }

                NotificationManager nm = (NotificationManager)
                        ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                boolean canNotify = nm != null
                        && (Build.VERSION.SDK_INT < 24 || nm.areNotificationsEnabled());

                Set<String> seen = new HashSet<String>(
                        prefs.getStringSet(PREFIX_KEYS + scope, new HashSet<String>()));
                long newLast = last;
                Set<String> fresh = new HashSet<String>();
                for (NewMovement m : rows) {
                    if (m.seq > newLast) {
                        newLast = m.seq;
                    }
                    String key = m.type + ":" + m.documentNo + ":" + m.wsid + ":" + m.seq;
                    fresh.add(key);
                    if (seen.contains(key)) {
                        continue;
                    }
                    seen.add(key);
                    if (canNotify) {
                        postNotification(ctx, nm, m);
                    }
                }
                if (seen.size() > MAX_SEEN) {
                    seen = fresh;
                }
                prefs.edit()
                        .putLong(lastKey, newLast)
                        .putStringSet(PREFIX_KEYS + scope, seen)
                        .apply();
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

    /** Posts one notification for one movement; a new movement gets a new one. */
    private static void postNotification(Context ctx, NotificationManager nm, NewMovement m) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "تنبيه الحركات", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("تنبيه عند عمل حركة جديدة: بيع، شراء، مرتجع، نقدية، نثريات");
            channel.enableVibration(true);
            nm.createNotificationChannel(channel);
        }

        int id = NOTIFY_BASE + (int) (Math.abs(m.seq) % 1000000L);

        Intent open = new Intent(ctx, MovementDetailsActivity.class);
        open.putExtra(EXTRA_OWNER, m.owner);
        open.putExtra(EXTRA_TYPE, m.type);
        open.putExtra(EXTRA_DOC, m.documentNo);
        open.putExtra(EXTRA_WSID, m.wsid);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pending = PendingIntent.getActivity(ctx, id, open, flags);

        StringBuilder text = new StringBuilder();
        text.append("مستند رقم ").append(m.documentNo);
        if (m.amount > 0.005) {
            text.append("  •  ").append(Item.amount(m.amount)).append(" ج.م");
        }
        if (m.party.length() > 0) {
            text.append("  •  ").append(m.party);
        }

        StringBuilder big = new StringBuilder();
        big.append("النوع: ").append(m.typeName)
                .append("\nرقم المستند: ").append(m.documentNo);
        if (m.date != null) {
            big.append("\nالتاريخ: ").append(new SimpleDateFormat("dd/MM/yyyy", Locale.US)
                    .format(m.date));
        }
        if (m.amount > 0.005) {
            big.append("\nالمبلغ: ").append(Item.amount(m.amount)).append(" ج.م");
        }
        if (m.party.length() > 0) {
            big.append("\nالطرف: ").append(m.party);
        }
        if (m.notes.length() > 0) {
            big.append("\nملاحظات: ").append(m.notes);
        }
        big.append("\nاضغط لعرض بيانات الحركة");

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, CHANNEL_ID)
                : new Notification.Builder(ctx);
        builder.setContentTitle("حركة جديدة: " + m.typeName)
                .setContentText(text.toString())
                .setStyle(new Notification.BigTextStyle().bigText(big.toString()))
                .setColor(Palette.BLUE)
                .setCategory(Notification.CATEGORY_EVENT)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis())
                .setContentIntent(pending);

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

        if (Build.VERSION.SDK_INT >= 26) {
            builder.setChannelId(CHANNEL_ID);
        } else {
            builder.setPriority(Notification.PRIORITY_HIGH)
                    .setDefaults(Notification.DEFAULT_ALL);
        }

        try {
            nm.notify(id, builder.build());
        } catch (Throwable t) {
            Log.w(TAG, "notify failed: " + t);
        }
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
