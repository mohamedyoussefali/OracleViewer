package com.micropos.qviewer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One item row as the viewer displays it: code/barcode, name, supplier,
 * selling price and the quantity available right now.
 */
public class Item {

    public final String code;
    public final String name;
    public final String supplier;
    public final double price;
    public final double qty;

    public Item(String code, String name, String supplier, double price, double qty) {
        this.code = code;
        this.name = name;
        this.supplier = supplier;
        this.price = price;
        this.qty = qty;
    }

    public static String money(double value) {
        return String.format(Locale.US, "%.2f", value);
    }

    public static String quantity(double value) {
        if (Math.abs(value - Math.rint(value)) < 0.0001) {
            return String.valueOf((long) Math.rint(value));
        }
        return String.format(Locale.US, "%.2f", value);
    }

    /**
     * Demo rows only. They are replaced by the Oracle query once the
     * connection details are available: the whole app reads through
     * {@link #search(String)}.
     */
    private static List<Item> sample() {
        List<Item> rows = new ArrayList<Item>();
        rows.add(new Item("6221031234567", "شاي العروسة 250 جم", "شركة العروسة", 42.50, 120));
        rows.add(new Item("6223001931245", "زيت عافية 1 لتر", "عافية مصر", 78.00, 64));
        rows.add(new Item("6223001654321", "سكر السويس 1 كجم", "شركة السكر المصرية", 29.75, 240));
        rows.add(new Item("6221009876543", "أرز دله مزة 1 كجم", "مضارب دله", 34.00, 18));
        rows.add(new Item("6221032345678", "مكرونة الملكة 400 جم", "الملكة للطعام", 12.00, 0));
        rows.add(new Item("6221055512349", "لبن جهينة 1 لتر", "جهينة", 36.50, 55));
        rows.add(new Item("6221066612348", "جبنة دومتي 170 جم", "دومتي", 22.25, 87));
        rows.add(new Item("6221077712347", "مياه نستلة 1.5 لتر", "نستلة مصر", 7.00, 300));
        rows.add(new Item("6221088812346", "نسكافيه 100 جم", "نستله", 95.00, 12));
        rows.add(new Item("6221099912345", "شيبسي دوريتوس 150 جم", "دوريتوس", 20.00, 44));
        rows.add(new Item("6221100012344", "صابون سافانا 4 قطع", "سافانا", 18.50, 70));
        rows.add(new Item("4006381333931", "كرتونة تمر فاخر 1 كجم", "الوادي للتمور", 145.00, 9));
        return rows;
    }

    /**
     * Search across the same five columns that are displayed: code/barcode,
     * name, supplier, price and quantity. An empty term returns everything.
     */
    public static List<Item> search(String term) {
        String t = term == null ? "" : term.trim().toLowerCase(Locale.US);
        List<Item> result = new ArrayList<Item>();
        for (Item item : sample()) {
            if (t.length() == 0
                    || item.code.toLowerCase(Locale.US).contains(t)
                    || item.name.toLowerCase(Locale.US).contains(t)
                    || item.supplier.toLowerCase(Locale.US).contains(t)
                    || money(item.price).contains(t)
                    || quantity(item.qty).contains(t)) {
                result.add(item);
            }
        }
        return result;
    }

    /** Used by the scanner: exact match on the barcode first, then contains. */
    public static Item byCode(String code) {
        if (code == null) {
            return null;
        }
        String wanted = code.trim();
        List<Item> items = sample();
        for (Item item : items) {
            if (item.code.equals(wanted)) {
                return item;
            }
        }
        return null;
    }
}
