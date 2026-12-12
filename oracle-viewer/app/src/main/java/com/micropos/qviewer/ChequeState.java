package com.micropos.qviewer;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The state the shop tracks for a cheque: under collection, collected,
 * returned or transferred.
 *
 * The cashier schema has no column for it, so the state is kept on this phone,
 * keyed by the cheque's own document key (TRANS_WSID + TRANS_TYPE + TRANS_NO),
 * which is the primary key of the TRANSACTIONS row. Nothing is written to
 * Oracle for the state, so the books never change because of it: the cheque
 * itself is the TRANSACTIONS row, and its money is in the account as usual.
 *
 * A cheque with no stored state reads as {@link #UNSET}, which the screens show
 * as "غير محددة" — the app never guesses a state for an old row.
 */
final class ChequeState {

    /** No state was saved for this cheque yet. */
    static final int UNSET = -1;
    /** The cheque is still with the bank or in the drawer. */
    static final int PENDING = 0;
    /** The money arrived (incoming) or left the account (outgoing). */
    static final int COLLECTED = 1;
    /** The bank refused the cheque. */
    static final int RETURNED = 2;
    /** The cheque was handed to a third party. */
    static final int TRANSFERRED = 3;

    /** Every state the app stores, in the order the screens show them. */
    static final int[] STATES = {PENDING, COLLECTED, RETURNED, TRANSFERRED};

    static final String[] LABELS = {"تحت التحصيل", "محصل", "مرتد", "محول"};

    /** The label of a state, or "غير محددة" when nothing is saved. */
    static String label(int state) {
        if (state < 0 || state >= LABELS.length) {
            return "غير محددة";
        }
        return LABELS[state];
    }

    private static final String STORE = "cheque_state";

    private ChequeState() {
    }

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
    }

    /** One shared preferences file for the whole app, read through the app context. */
    private static SharedPreferences store() {
        Context context = QViewerApp.context();
        return context == null ? null : store(context);
    }

    private static String key(int wsid, int type, int documentNo) {
        return wsid + ":" + type + ":" + documentNo;
    }

    /** The saved state, or {@link #UNSET}. */
    static int of(int wsid, int type, int documentNo) {
        SharedPreferences store = store();
        if (store == null || documentNo <= 0) {
            return UNSET;
        }
        return store.getInt(key(wsid, type, documentNo), UNSET);
    }

    /** Saves the state; {@link #UNSET} removes the entry again. */
    static void set(int wsid, int type, int documentNo, int state) {
        SharedPreferences store = store();
        if (store == null || documentNo <= 0) {
            return;
        }
        String key = key(wsid, type, documentNo);
        if (state < 0 || state >= LABELS.length) {
            store.edit().remove(key).apply();
            return;
        }
        store.edit().putInt(key, state).apply();
    }

    /** Forgets the state of a cheque that was deleted. */
    static void clear(int wsid, int type, int documentNo) {
        SharedPreferences store = store();
        if (store == null || documentNo <= 0) {
            return;
        }
        store.edit().remove(key(wsid, type, documentNo)).apply();
    }
}
