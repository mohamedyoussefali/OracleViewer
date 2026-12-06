package com.micropos.qviewer.update;

import android.app.Activity;
import android.app.AlertDialog;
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
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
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
    private static final String KEY_LAST_CHECK = "last_check";

    private static final long CHECK_INTERVAL_MS = 0L;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static long pendingDownloadId = -1L;
    private static File pendingApkFile = null;
    private static boolean receiverRegistered = false;

    private UpdateManager() { }

    private static final class Release {
        String tag;
        String apkUrl;
        String notes;
    }

    public static void checkForUpdate(final Activity activity, final boolean manual) {
        final Context ctx = activity.getApplicationContext();
        final SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        if (!manual) {
            long last = prefs.getLong(KEY_LAST_CHECK, 0L);
            if (System.currentTimeMillis() - last < CHECK_INTERVAL_MS) return;
        }

        EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                try {
                    Release rel = fetchLatestRelease();
                    prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply();
                    if (rel == null) return;

                    final String remote = stripPrefix(rel.tag);
                    String current = currentVersionName(ctx);

                    if (!isNewer(remote, current)) return;

                    showUpdateDialog(activity, rel, remote);
                } catch (Throwable t) {
                    Log.w(TAG, "update check failed: " + t);
                }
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

                String msg = "الإصدار الجديد: " + remoteVersion
                        + "\n\n" + (rel.notes == null ? "" : rel.notes.trim());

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
        ctx.registerReceiver(DOWNLOAD_RECEIVER, filter);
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
