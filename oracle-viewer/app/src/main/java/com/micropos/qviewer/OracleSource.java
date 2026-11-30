package com.micropos.qviewer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Read-only reader for the shop Oracle schemas.
 *
 *   ITEMS (ITEM_ID, ITEM_NAME, ITEM_BARCODE, QTY, CV_ID, CV_TYPE)
 *   ITEMS_SIZES (ITEM_ID, IS_SALES1 = selling price)
 *   STOCKING (ITEM_ID, ONHAND = stock on hand)
 *   CUSTOMERS_VENDORS (CV_ID, CV_TYPE, CV_NAME)
 *
 * CV_ID alone is not unique (customers use type 0, suppliers type 1), and
 * ITEMS_SIZES/STOCKING hold one row per size/colour/warehouse, so every
 * lookup value is a scalar subquery — that keeps exactly one row per item and
 * avoids duplicated supplier names or inflated quantities.
 *
 * Quantity: sum of STOCKING.ONHAND when the item has stock rows, otherwise the
 * cached ITEMS.QTY. Price: the highest positive IS_SALES1 of the item.
 */
public final class OracleSource {

    public static final int DEFAULT_LIMIT = 5000;

    private OracleSource() {
    }

    public static String sql(String schema, int limit) {
        String owner = DbConfig.owner(schema);
        return "SELECT * FROM ("
                + " SELECT i.ITEM_ID AS CODE,"
                + " i.ITEM_BARCODE AS BARCODE,"
                + " i.ITEM_NAME AS NAME,"
                + " NVL((SELECT MAX(cv.CV_NAME)"
                + "        FROM " + owner + ".CUSTOMERS_VENDORS cv"
                + "       WHERE cv.CV_ID = i.CV_ID AND cv.CV_TYPE = i.CV_TYPE), ' ') AS SUPPLIER,"
                + " NVL((SELECT MAX(z.IS_SALES1)"
                + "        FROM " + owner + ".ITEMS_SIZES z"
                + "       WHERE z.ITEM_ID = i.ITEM_ID AND NVL(z.IS_SALES1, 0) > 0), 0) AS PRICE,"
                + " NVL((SELECT SUM(st.ONHAND)"
                + "        FROM " + owner + ".STOCKING st"
                + "       WHERE st.ITEM_ID = i.ITEM_ID), NVL(i.QTY, 0)) AS QTY"
                + " FROM " + owner + ".ITEMS i"
                + " ORDER BY i.ITEM_NAME"
                + ") WHERE ROWNUM <= " + limit;
    }

    /** Loads every item row from the first schema that has any. */
    public static List<Item> load() throws Exception {
        return load(DEFAULT_LIMIT);
    }

    public static List<Item> load(int limit) throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");

        Exception failure = null;
        for (String schema : DbConfig.OWNERS) {
            try {
                List<Item> rows = loadSchema(schema, limit);
                if (!rows.isEmpty()) {
                    return rows;
                }
            } catch (Exception error) {
                failure = error;
            }
        }
        if (failure != null) {
            throw failure;
        }
        return new ArrayList<Item>();
    }

    private static List<Item> loadSchema(String schema, int limit) throws Exception {
        String query = sql(schema, limit);

        Properties props = new Properties();
        props.setProperty("user", DbConfig.USER);
        props.setProperty("password", DbConfig.PASSWORD);
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "ItemLookup");

        DriverManager.setLoginTimeout(15);
        Connection connection = DriverManager.getConnection(DbConfig.url(), props);
        try {
            PreparedStatement statement = connection.prepareStatement(query);
            statement.setFetchSize(200);
            ResultSet rs = statement.executeQuery();
            List<Item> rows = new ArrayList<Item>();
            try {
                while (rs.next()) {
                    rows.add(new Item(
                            rs.getString("CODE"),
                            rs.getString("BARCODE"),
                            rs.getString("NAME"),
                            rs.getString("SUPPLIER"),
                            rs.getDouble("PRICE"),
                            rs.getDouble("QTY")));
                }
            } finally {
                rs.close();
                statement.close();
            }
            return rows;
        } finally {
            connection.close();
        }
    }

    /** Human-friendly message for the status line. */
    public static String describeError(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().length() == 0) {
            message = error.getClass().getSimpleName();
        }
        message = message.replace('\n', ' ').trim();
        if (message.length() > 160) {
            message = message.substring(0, 160) + "…";
        }
        return message;
    }
}
