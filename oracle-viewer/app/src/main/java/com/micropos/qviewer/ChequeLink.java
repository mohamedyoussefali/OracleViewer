package com.micropos.qviewer;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Keeps the two rows a cheque transfer writes together: the cheque itself and
 * the movement the app wrote on the other party's account.
 *
 * The cashier schema has no column to point one row at another, so the pair is
 * kept on this phone, keyed by each row's own document key (TRANS_WSID +
 * TRANS_TYPE + TRANS_NO). The link remembers which row is the cheque ("O") and
 * which one the app created ("S"), so cancelling always removes the created
 * movement and never the customer's or supplier's own cheque.
 *
 * The money is never affected by this file: both rows are real TRANSACTIONS
 * movements and the accounts hold them either way. Losing the link only means
 * the two rows are no longer shown as a pair.
 */
final class ChequeLink {

    private static final String STORE = "cheque_link";
    private static final String ORIGINAL = "O:";
    private static final String SHADOW = "S:";

    private ChequeLink() {
    }

    private static SharedPreferences store() {
        Context context = QViewerApp.context();
        return context == null ? null : context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    private static String key(int wsid, int type, int documentNo) {
        return wsid + ":" + type + ":" + documentNo;
    }

    /** Points the cheque at the movement the app wrote, and that movement back. */
    static void pair(int wsid, int type, int documentNo,
                     int otherWsid, int otherType, int otherDocument) {
        SharedPreferences store = store();
        if (store == null) {
            return;
        }
        store.edit()
                .putString(key(wsid, type, documentNo),
                        ORIGINAL + otherWsid + ":" + otherType + ":" + otherDocument)
                .putString(key(otherWsid, otherType, otherDocument),
                        SHADOW + wsid + ":" + type + ":" + documentNo)
                .apply();
    }

    /** True when this row was written by a transfer, not entered by the shop. */
    static boolean isShadow(int wsid, int type, int documentNo) {
        SharedPreferences store = store();
        if (store == null) {
            return false;
        }
        String value = store.getString(key(wsid, type, documentNo), null);
        return value != null && value.startsWith(SHADOW);
    }

    /** The other row as {wsid, type, documentNo}, or null when there is none. */
    static int[] of(int wsid, int type, int documentNo) {
        SharedPreferences store = store();
        if (store == null) {
            return null;
        }
        String value = store.getString(key(wsid, type, documentNo), null);
        if (value == null || value.length() < 3) {
            return null;
        }
        String[] parts = value.substring(2).split(":");
        if (parts.length != 3) {
            return null;
        }
        try {
            return new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2])};
        } catch (NumberFormatException error) {
            return null;
        }
    }

    /** Forgets a row's link; call it when either side is removed. */
    static void clear(int wsid, int type, int documentNo) {
        SharedPreferences store = store();
        if (store == null) {
            return;
        }
        store.edit().remove(key(wsid, type, documentNo)).apply();
    }
}
