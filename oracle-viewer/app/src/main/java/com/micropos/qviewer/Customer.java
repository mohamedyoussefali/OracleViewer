package com.micropos.qviewer;

import java.util.Locale;

/**
 * One customer row as the payment screen needs it: the code the shop uses for
 * the account (CUSTOMERS_VENDORS.CV_ID) and its name.
 *
 * CV_ID alone is not unique in the schema — customers are CV_TYPE 0 and
   * suppliers CV_TYPE 1 — so a customer is identified by both, and this class
 * only ever holds rows read with CV_TYPE = 0.
 */
public class Customer {

    public final int code;
    public final String name;

    public Customer(int code, String name) {
        this.code = code;
        this.name = name == null ? "" : name.trim();
    }

    /** True when the typed term is the code, or part of the name (any letter case). */
    public boolean matches(String term) {
        String wanted = term == null ? "" : term.trim().toLowerCase(Locale.US);
        if (wanted.length() == 0) {
            return true;
        }
        if (String.valueOf(code).equals(wanted)) {
            return true;
        }
        return name.toLowerCase(Locale.US).contains(wanted)
                || String.valueOf(code).contains(wanted);
    }
}
