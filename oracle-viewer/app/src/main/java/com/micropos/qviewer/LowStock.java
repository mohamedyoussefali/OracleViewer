package com.micropos.qviewer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.os.Build;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Low-stock rule and the "كميات أقل من 10" notification that announces it.
 *
 * The alert is posted every time the home screen opens and replaced (same id)
 * with the newest count, so the shade always holds one up-to-date alert; when
 * nothing is low the previous alert is removed. Tapping it opens
 * {@link LowStockActivity} with the full list.
 */
final class LowStock {

    /** Any quantity below this many pieces is low stock. */
    static final double THRESHOLD = 10;

    private static final String CHANNEL_ID = "low_stock";
    private static final int NOTIFICATION_ID = 4001;
    private static final int PREVIEW_NAMES = 5;

    private LowStock() {
    }

    /** The rows below the threshold, the emptiest first. */
    static List<Item> rows(List<Item> items) {
        List<Item> result = new ArrayList<Item>();
        if (items == null) {
            return result;
        }
        for (Item item : items) {
            if (item.qty < THRESHOLD) {
                result.add(item);
            }
        }
        Collections.sort(result, new Comparator<Item>() {
            public int compare(Item a, Item b) {
                return Double.compare(a.qty, b.qty);
            }
        });
        return result;
    }

    /** Posts / refreshes the alert, or clears it when no item is low. */
    static void notify(Context context, List<Item> lowRows) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        if (lowRows == null || lowRows.isEmpty()) {
            manager.cancel(NOTIFICATION_ID);
            return;
        }

        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "كميات أقل من 10", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("تنبيه بأصناف كميتها في المخزون أقل من 10");
            channel.enableVibration(true);
            manager.createNotificationChannel(channel);
        }

        Intent open = new Intent(context, LowStockActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pending = PendingIntent.getActivity(context, 0, open, flags);

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL_ID)
                : new Notification.Builder(context);
        builder.setContentTitle("كميات أقل من 10")
                .setContentText(summary(lowRows.size()))
                .setStyle(new Notification.BigTextStyle().bigText(details(lowRows)))
                .setNumber(lowRows.size())
                .setColor(Palette.MAGENTA)
                .setCategory(Notification.CATEGORY_STATUS)
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis())
                .setContentIntent(pending);

        // The alert wears the app's own launcher mark: the small icon in the
        // status bar and the large icon inside the shaded notification.
        int appIcon = context.getApplicationInfo().icon;
        if (appIcon == 0) {
            builder.setSmallIcon(android.R.drawable.stat_sys_warning);
        } else {
            builder.setSmallIcon(appIcon);
            if (Build.VERSION.SDK_INT >= 23) {
                builder.setLargeIcon(Icon.createWithResource(context, appIcon));
            } else {
                builder.setLargeIcon(BitmapFactory.decodeResource(context.getResources(), appIcon));
            }
        }

        if (Build.VERSION.SDK_INT >= 26) {
            builder.setChannelId(CHANNEL_ID);
        } else {
            builder.setPriority(Notification.PRIORITY_HIGH)
                    .setDefaults(Notification.DEFAULT_ALL);
        }

        manager.notify(NOTIFICATION_ID, builder.build());
    }

    /** "3 أصناف كميتها أقل من 10" with the Arabic number forms handled. */
    static String summary(int count) {
        if (count == 1) {
            return "صنف واحد كميته أقل من 10";
        }
        if (count == 2) {
            return "صنفان كميتهما أقل من 10";
        }
        if (count <= 10) {
            return count + " أصناف كميتها أقل من 10";
        }
        return count + " صنفًا كميتها أقل من 10";
    }

    /** Summary plus the first few names and quantities, for the expanded alert. */
    private static String details(List<Item> rows) {
        StringBuilder text = new StringBuilder(summary(rows.size()));
        int shown = Math.min(rows.size(), PREVIEW_NAMES);
        for (int i = 0; i < shown; i++) {
            Item item = rows.get(i);
            text.append('\n').append("• ").append(item.name)
                    .append(" — ").append(Item.quantity(item.qty)).append(" قطعة");
        }
        if (rows.size() > shown) {
            text.append('\n').append("و").append(rows.size() - shown).append(" غيرها …");
        }
        return text.toString();
    }
}
