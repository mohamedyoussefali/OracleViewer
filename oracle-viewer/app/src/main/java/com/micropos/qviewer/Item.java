package com.micropos.qviewer;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One item row as the viewer displays it: code/barcode, name, supplier,
 * selling price and the quantity available right now.
 *
 * Rows come either from the live Oracle schema (see {@link OracleSource}) or,
 * before a connection is configured, from the offline snapshot that
 * tools/make_snapshot.py builds out of S2026.sql.
 */
public class Item {

    public final String code;
    public final String barcode;
    public final String name;
    public final String supplier;
    public final double price;
    public final double qty;
    public final Movement purchased;
    public final Movement sold;
    public final Movement purchaseReturn;
    public final Movement salesReturn;

    /** Quantity and value of one kind of movement (purchase, sale, return). */
    public static final class Movement {
        public final double qty;
        public final double value;

        public Movement(double qty, double value) {
            this.qty = qty;
            this.value = value;
        }

        public boolean isEmpty() {
            return Math.abs(qty) < 0.0001 && Math.abs(value) < 0.005;
        }
    }

    private static final Movement NONE = new Movement(0d, 0d);

    public Item(String code, String barcode, String name, String supplier,
                double price, double qty) {
        this(code, barcode, name, supplier, price, qty, null, null, null, null);
    }

    public Item(String code, String barcode, String name, String supplier,
                double price, double qty, Movement purchased, Movement sold,
                Movement purchaseReturn, Movement salesReturn) {
        this.code = code == null ? "" : code;
        this.barcode = barcode == null ? "" : barcode;
        this.name = name == null ? "" : name;
        this.supplier = supplier == null ? "" : supplier;
        this.price = price;
        this.qty = qty;
        this.purchased = purchased == null ? NONE : purchased;
        this.sold = sold == null ? NONE : sold;
        this.purchaseReturn = purchaseReturn == null ? NONE : purchaseReturn;
        this.salesReturn = salesReturn == null ? NONE : salesReturn;
    }

    public static String money(double value) {
        return String.format(Locale.US, "%.2f", value);
    }

    /** Money for display: thousands separated, two decimals (229600 -> 229,600.00). */
    public static String amount(double value) {
        return String.format(Locale.US, "%,.2f", value);
    }

    public static String quantity(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.0001) {
            return String.valueOf((long) Math.rint(value));
        }
        return String.format(Locale.US, "%.2f", value);
    }

    /** True when the scanned/searched code is this row's item code or barcode. */
    public boolean matchesCode(String wanted) {
        if (code.equals(wanted) || (barcode.length() > 0 && barcode.equals(wanted))) {
            return true;
        }
        String scanned = numeric(wanted);
        if (scanned == null) {
            return false;
        }
        return matchesDigits(scanned, numeric(code))
                || (barcode.length() > 0 && matchesDigits(scanned, numeric(barcode)));
    }

    /**
     * Compares two digit strings the way a till does: the same number written
     * with or without the EAN leading zero matches, and a long barcode also
     * matches its shop code when only a GS1 prefix/check digit differs
     * (the shop stores 221025022431, the pack prints 6221025022431).
     */
    private static boolean matchesDigits(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.equals(b)) {
            return true;
        }
        if (a.length() < 8 || b.length() < 8) {
            return false;
        }
        String longer = a.length() >= b.length() ? a : b;
        String shorter = a.length() >= b.length() ? b : a;
        if (longer.length() - shorter.length() > 2) {
            return false;
        }
        return longer.endsWith(shorter) || longer.startsWith(shorter);
    }

    /** The value as digits without leading zeros, or null when it is not numeric. */
    private static String numeric(String value) {
        if (value == null || value.length() == 0) {
            return null;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return null;
            }
        }
        int start = 0;
        while (start < value.length() - 1 && value.charAt(start) == '0') {
            start++;
        }
        return value.substring(start);
    }

    /**
     * Search across the same five columns that are displayed: code/barcode,
     * name, supplier, price and quantity. An empty term returns everything.
     */
    public static List<Item> search(List<Item> rows, String term) {
        String t = term == null ? "" : term.trim().toLowerCase(Locale.US);
        List<Item> result = new ArrayList<Item>();
        if (rows == null) {
            return result;
        }
        for (Item item : rows) {
            if (t.length() == 0
                    || item.matchesCode(t)
                    || item.code.toLowerCase(Locale.US).contains(t)
                    || item.barcode.toLowerCase(Locale.US).contains(t)
                    || item.name.toLowerCase(Locale.US).contains(t)
                    || item.supplier.toLowerCase(Locale.US).contains(t)
                    || money(item.price).contains(t)
                    || quantity(item.qty).contains(t)) {
                result.add(item);
            }
        }
        return result;
    }

    /** Used by the scanner: exact match on the code, then on the barcode. */
    public static Item byCode(List<Item> rows, String code) {
        if (rows == null || code == null) {
            return null;
        }
        String wanted = code.trim();
        for (Item item : rows) {
            if (item.matchesCode(wanted)) {
                return item;
            }
        }
        return null;
    }

    /** Offline rows exported from S2026.sql (assets/items.tsv). */
    public static List<Item> fromSnapshot(Context context) {
        List<Item> rows = new ArrayList<Item>();
        AssetManager assets = context.getAssets();
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(
                    assets.open("items.tsv"), "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().length() == 0) {
                    continue;
                }
                String[] parts = line.split("\t", -1);
                if (parts.length < 6) {
                    continue;
                }
                rows.add(new Item(parts[0], parts[1], parts[2], parts[3],
                        parseDouble(parts[4]), parseDouble(parts[5])));
            }
        } catch (Exception ignored) {
            // No snapshot packaged: the app just starts empty until Oracle is set up.
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Exception ignored) {
                    // closing an asset stream cannot fail in a useful way
                }
            }
        }
        return rows;
    }

    private static double parseDouble(String value) {
        try {
            return Double.parseDouble(value.trim());
        } catch (Exception e) {
            return 0d;
        }
    }
}
