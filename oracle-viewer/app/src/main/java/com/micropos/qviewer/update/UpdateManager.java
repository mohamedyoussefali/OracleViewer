package com.micropos.qviewer.update;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.app.DownloadManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import com.micropos.qviewer.IntroActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class UpdateManager {

    private static final String TAG = "AppUpdater";

    private static final String OWNER = "mohamedyoussefali";
    private static final String REPO = "OracleViewer";
    private static final String API_URL =
            "https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases/latest";

    private static final String PREFS = "updater_prefs";
    private static final String APK_NAME = "items-lookup.apk";
    private static final String LATEST_URL =
            "https://github.com/" + OWNER + "/" + REPO + "/releases/latest";

    /** A foreground check runs at most this often; the first one always runs. */
    private static final long FOREGROUND_INTERVAL_MS = 5L * 60L * 1000L;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static Context appContext;
    private static WeakReference<Activity> currentActivity = new WeakReference<Activity>(null);
    /** A newer release found while the intro was showing; shown on the next screen. */
    private static Release pendingRelease;
    private static long lastForegroundCheck;
    private static long lastNetworkAvailable;
    private static boolean checking;

    private static long pendingDownloadId = -1L;
    private static File pendingApkFile = null;
    private static boolean receiverRegistered = false;

    private UpdateManager() { }

    private static final class Release {
        String tag;
        String apkUrl;
        String notes;
    }

    /**
     * Watches every screen of the app: each time the app comes to the
     * foreground it checks GitHub for a newer release, and shows the update
     * dialog on the screen that is in front when the answer arrives.
     */
    public static void attach(final Application app) {
        appContext = app.getApplicationContext();
        UpdateScheduler.scheduleNetworkCheck(app);
        watchNetwork(app);
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity activity, Bundle state) { }
            @Override public void onActivityStarted(Activity activity) { }

            @Override public void onActivityResumed(Activity activity) {
                currentActivity = new WeakReference<Activity>(activity);
                if (pendingRelease != null && !(activity instanceof IntroActivity)) {
                    Release rel = pendingRelease;
                    pendingRelease = null;
                    showUpdateDialog(activity, rel, stripPrefix(rel.tag));
                }
                long now = System.currentTimeMillis();
                if (now - lastForegroundCheck >= FOREGROUND_INTERVAL_MS) {
                    lastForegroundCheck = now;
                    startCheck(false);
                }
            }

            @Override public void onActivityPaused(Activity activity) {
                Activity current = currentActivity.get();
                if (current == activity) {
                    currentActivity = new WeakReference<Activity>(null);
                }
            }

            @Override public void onActivityStopped(Activity activity) { }
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
            @Override public void onActivityDestroyed(Activity activity) { }
        });
    }

    /**
     * When internet comes back while the app is running, check at once:
     * a dialog if a screen is in front, a notification if it is not.
     */
    private static void watchNetwork(final Application app) {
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
                    if (now - lastNetworkAvailable < 30000L) return;
                    lastNetworkAvailable = now;
                    if (currentActivity.get() != null) {
                        startCheck(false);
                    } else {
                        EXECUTOR.execute(new Runnable() {
                            @Override public void run() {
                                checkInBackground(app);
                            }
                        });
                    }
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "network watcher failed: " + t);
        }
    }

    /** A check asked for from a screen; it always reports the result. */
    public static void checkForUpdate(final Activity activity, final boolean manual) {
        if (manual) {
            Toast.makeText(activity, "جارٍ فحص التحديث…", Toast.LENGTH_SHORT).show();
        }
        startCheck(manual);
    }

    private static void startCheck(final boolean manual) {
        if (checking) return;
        final Context ctx = appContext;
        if (ctx == null) return;
        checking = true;
        EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                Release found = null;
                boolean reachable = false;
                try {
                    Release rel = fetchLatestRelease();
                    if (rel != null) {
                        reachable = true;
                        String remote = stripPrefix(rel.tag);
                        String local = currentVersionName(ctx);
                        if (isNewer(remote, local)) {
                            found = rel;
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "update check failed: " + t);
                } finally {
                    checking = false;
                }
                final Release newer = found;
                final boolean ok = reachable;
                final String current = currentVersionName(ctx);
                MAIN.post(new Runnable() {
                    @Override public void run() {
                        Activity activity = currentActivity.get();
                        boolean alive = activity != null && !activity.isFinishing()
                                && (Build.VERSION.SDK_INT < 17 || !activity.isDestroyed());
                        if (newer != null) {
                            if (alive && !(activity instanceof IntroActivity)) {
                                showUpdateDialog(activity, newer, stripPrefix(newer.tag));
                            } else {
                                pendingRelease = newer;
                            }
                            return;
                        }
                        if (manual && alive) {
                            Toast.makeText(activity,
                                    ok ? "أنت على أحدث إصدار (" + current + ")"
                                       : "تعذر فحص التحديث — تحقق من الإنترنت",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        });
    }

    public static void checkInBackground(final Context ctx) {
        try {
            Release rel = fetchLatestRelease();
            if (rel == null) return;

            final String remote = stripPrefix(rel.tag);
            String current = currentVersionName(ctx);
            if (!isNewer(remote, current)) return;

            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String lastNotified = prefs.getString("last_notified", "");
            if (remote.equals(lastNotified)) return;
            prefs.edit().putString("last_notified", remote).apply();

            showNotification(ctx, remote, rel.notes);
        } catch (Throwable t) {
            Log.w(TAG, "background check failed: " + t);
        }
    }

    private static void showNotification(Context ctx, String version, String notes) {
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (!nm.areNotificationsEnabled()) return;

        String channelId = "app_updates";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    channelId, "App updates", NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(ch);
        }

        Intent i = new Intent(ctx, com.micropos.qviewer.FiscalYearActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, i, flags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(ctx, channelId);
        } else {
            b = new Notification.Builder(ctx);
        }
        int appIcon = ctx.getApplicationInfo().icon;
        try {
            android.graphics.drawable.Drawable d =
                    ctx.getPackageManager().getApplicationIcon(ctx.getPackageName());
            android.graphics.Bitmap bmp = null;
            if (d instanceof android.graphics.drawable.BitmapDrawable) {
                bmp = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
            } else if (d != null && d.getIntrinsicWidth() > 0 && d.getIntrinsicHeight() > 0) {
                bmp = android.graphics.Bitmap.createBitmap(
                        d.getIntrinsicWidth(), d.getIntrinsicHeight(),
                        android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas c = new android.graphics.Canvas(bmp);
                d.setBounds(0, 0, c.getWidth(), c.getHeight());
                d.draw(c);
            }
            if (bmp != null) b.setLargeIcon(bmp);
        } catch (Throwable ignored) { }
        b.setContentTitle("فيه تحديث جديد")
         .setContentText("الإصدار " + version)
         .setSmallIcon(appIcon != 0 ? appIcon : android.R.drawable.stat_sys_download)
         .setContentIntent(pi)
         .setAutoCancel(true);
        if (Build.VERSION.SDK_INT >= 16) {
            b.setStyle(new Notification.BigTextStyle()
                    .bigText(notes == null ? "" : notes.trim()));
        }
        nm.notify(1002, b.build());
    }

    private static String stripPrefix(String tag) {
        if (tag == null) return "";
        String t = tag.trim();
        if (t.startsWith("v") || t.startsWith("V")) t = t.substring(1);
        return t;
    }

    private static String currentVersionName(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager()
                    .getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName == null ? "0" : pi.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "0";
        }
    }

    static boolean isNewer(String remote, String local) {
        int[] r = parseVersion(remote);
        int[] l = parseVersion(local);
        if (r == null || l == null) return false;
        int n = Math.max(r.length, l.length);
        for (int i = 0; i < n; i++) {
            int a = i < r.length ? r[i] : 0;
            int b = i < l.length ? l[i] : 0;
            if (a > b) return true;
            if (a < b) return false;
        }
        return false;
    }

    private static int[] parseVersion(String v) {
        if (v == null || v.trim().isEmpty()) return null;
        String[] parts = v.trim().split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String digits = parts[i].replaceAll("[^0-9].*$", "");
            if (digits.isEmpty()) return null;
            try {
                out[i] = Integer.parseInt(digits);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return out;
    }

    private static Release fetchLatestRelease() {
        Release rel = fetchFromApi();
        if (rel != null) return rel;
        return fetchFromRedirect();
    }

    /**
     * Reads the latest release without the API, so the 60 calls per hour
     * limit that GitHub puts on one network address never hides an update.
     */
    private static Release fetchFromRedirect() {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(LATEST_URL).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("User-Agent", "AndroidApp-Updater");

            int code = conn.getResponseCode();
            if (code < 300 || code >= 400) return null;
            String location = conn.getHeaderField("Location");
            if (location == null) return null;
            int tagAt = location.lastIndexOf("/tag/");
            if (tagAt < 0) return null;
            String tag = location.substring(tagAt + 5);
            int cut = tag.indexOf('?');
            if (cut >= 0) tag = tag.substring(0, cut);
            cut = tag.indexOf('#');
            if (cut >= 0) tag = tag.substring(0, cut);
            tag = tag.trim();
            if (tag.isEmpty()) return null;

            Release rel = new Release();
            rel.tag = tag;
            rel.notes = "";
            rel.apkUrl = "https://github.com/" + OWNER + "/" + REPO
                    + "/releases/download/" + tag + "/" + APK_NAME;
            return rel;
        } catch (Throwable t) {
            Log.w(TAG, "redirect lookup failed: " + t);
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static Release fetchFromApi() {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(API_URL).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "AndroidApp-Updater");

            int code = conn.getResponseCode();
            if (code != 200) {
                Log.w(TAG, "GitHub API returned HTTP " + code);
                return null;
            }

            StringBuilder sb = new StringBuilder();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
            reader.close();

            JSONObject json = new JSONObject(sb.toString());
            Release rel = new Release();
            rel.tag = json.optString("tag_name", "");
            rel.notes = json.optString("body", "");

            JSONArray assets = json.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    String name = a.optString("name", "");
                    if (name.toLowerCase().endsWith(".apk")) {
                        rel.apkUrl = a.optString("browser_download_url", "");
                        break;
                    }
                }
            }

            if (rel.tag.isEmpty() || rel.apkUrl == null || rel.apkUrl.isEmpty()) {
                Log.w(TAG, "release has no tag or no apk asset");
                return null;
            }
            return rel;
        } catch (Throwable t) {
            Log.w(TAG, "network error: " + t);
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void showUpdateDialog(final Activity activity,
                                         final Release rel,
                                         final String remoteVersion) {
        MAIN.post(new Runnable() {
            @Override public void run() {
                if (activity.isFinishing()) return;
                if (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed()) return;

                String notes = rel.notes == null ? "" : rel.notes.trim();
                if (notes.isEmpty()) {
                    notes = "اضغط «تحديث الآن» لتنزيل النسخة الجديدة وتثبيتها.";
                }
                String msg = "الإصدار الجديد: " + remoteVersion + "\n\n" + notes;

                new AlertDialog.Builder(activity)
                        .setTitle("فيه تحديث جديد")
                        .setMessage(msg)
                        .setCancelable(false)
                        .setPositiveButton("تحديث الآن", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                startDownload(activity, rel, remoteVersion);
                            }
                        })
                        .show();
            }
        });
    }

    private static void startDownload(final Activity activity,
                                      final Release rel,
                                      final String remoteVersion) {
        final Context ctx = activity.getApplicationContext();

        if (Build.VERSION.SDK_INT >= 26 && !ctx.getPackageManager().canRequestPackageInstalls()) {
            MAIN.post(new Runnable() {
                @Override public void run() {
                    new AlertDialog.Builder(activity)
                            .setTitle("صلاحية مطلوبة")
                            .setMessage("فعّل \"السماح من هذا المصدر\" مرة واحدة، وبعدها اضغط تحديث تاني.")
                            .setCancelable(false)
                            .setPositiveButton("فتح الإعدادات", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) {
                                    try {
                                        Intent i = new Intent(
                                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                                Uri.parse("package:" + ctx.getPackageName()));
                                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                        ctx.startActivity(i);
                                    } catch (Throwable t) {
                                        Toast.makeText(ctx, "افتح الإعدادات واسمح بالتثبيت للتطبيق ده",
                                                Toast.LENGTH_LONG).show();
                                    }
                                }
                            })
                            .show();
                }
            });
            return;
        }

        try {
            String fileName = "update-" + remoteVersion + ".apk";
            File dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) return;
            if (!dir.exists()) dir.mkdirs();

            File target = new File(dir, fileName);
            if (target.exists()) target.delete();

            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(rel.apkUrl));
            req.setTitle("تحديث التطبيق");
            req.setDescription("الإصدار " + remoteVersion);
            req.setMimeType("application/vnd.android.package-archive");
            req.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, fileName);

            DownloadManager dm = (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
            pendingApkFile = target;
            pendingDownloadId = dm.enqueue(req);

            registerReceiverOnce(ctx);

            Toast.makeText(ctx, "بننزّل التحديث... هيفتح شاشة التثبيت لما يخلص",
                    Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Log.w(TAG, "download failed to start: " + t);
        }
    }

    private static void registerReceiverOnce(Context ctx) {
        if (receiverRegistered) return;
        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) {
            ctx.registerReceiver(DOWNLOAD_RECEIVER, filter, Context.RECEIVER_EXPORTED);
        } else {
            ctx.registerReceiver(DOWNLOAD_RECEIVER, filter);
        }
        receiverRegistered = true;
    }

    private static final BroadcastReceiver DOWNLOAD_RECEIVER = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null || !DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) {
                return;
            }
            long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
            if (id != pendingDownloadId) return;

            DownloadManager dm = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
            Cursor c = dm.query(new DownloadManager.Query().setFilterById(id));
            if (c == null) return;
            try {
                if (!c.moveToFirst()) return;
                int status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                if (status != DownloadManager.STATUS_SUCCESSFUL) {
                    Log.w(TAG, "download status = " + status);
                    return;
                }
                File apk = pendingApkFile;
                if (apk == null) {
                    int idx = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI);
                    if (idx >= 0) {
                        String uriStr = c.getString(idx);
                        if (uriStr != null) apk = new File(Uri.parse(uriStr).getPath());
                    }
                }
                installApk(context, apk);
            } catch (Throwable t) {
                Log.w(TAG, "download complete handling failed: " + t);
            } finally {
                c.close();
            }
        }
    };

    private static void installApk(Context ctx, File apk) {
        if (apk == null || !apk.exists() || apk.length() == 0L) {
            Log.w(TAG, "apk file missing or empty");
            return;
        }
        if (!sameSignature(ctx, apk)) {
            Log.e(TAG, "signature mismatch, install refused");
            Toast.makeText(ctx, "الملف المنزّل مش موقّع بنفس المفتاح، التثبيت اتوقف",
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            String authority = ctx.getPackageName() + ".fileprovider";
            Uri uri = UpdateFileProvider.getUriForFile(ctx, authority, apk);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(i);
        } catch (Throwable t) {
            Log.w(TAG, "cannot open installer: " + t);
        }
    }

    private static boolean sameSignature(Context ctx, File apk) {
        try {
            PackageManager pm = ctx.getPackageManager();
            PackageInfo self = pm.getPackageInfo(ctx.getPackageName(), PackageManager.GET_SIGNATURES);
            PackageInfo other = pm.getPackageArchiveInfo(apk.getAbsolutePath(),
                    PackageManager.GET_SIGNATURES);
            if (self == null || other == null) return false;
            if (!ctx.getPackageName().equals(other.packageName)) return false;
            if (self.signatures == null || other.signatures == null) return false;
            if (self.signatures.length != other.signatures.length) return false;
            for (int i = 0; i < self.signatures.length; i++) {
                if (!self.signatures[i].equals(other.signatures[i])) return false;
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
