package com.micropos.qviewer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Read-only reader for the shop Oracle schemas.
 *
 *   ITEMS (ITEM_ID, ITEM_NAME, ITEM_BARCODE, QTY, CV_ID, CV_TYPE)
 *   ITEMS_SIZES (ITEM_ID, IS_SALES1 = selling price)
 *   VIEW_INVENTORY (ITEM_ID, ONHAND = live stock, open balance + movements)
 *   STOCKING (ITEM_ID, ONHAND = manual stock rows, may be empty)
 *   CUSTOMERS_VENDORS (CV_ID, CV_TYPE, CV_NAME)
 *   TRANSACTION_DETAILS (ITEM_ID, QTYIN_PUR = purchased, QTYOUT_SAL = sold,
 *                        QTYOUT_RPUR = purchase returns, QTYIN_RSAL = sales
 *                        returns, TRA_DET_TOTALITEM = line value)
 *
 * CV_ID alone is not unique (customers type 0, suppliers type 1) and the stock
 * and price tables hold one row per size/colour/warehouse, so every value is a
 * scalar subquery: exactly one row per item, no duplicated suppliers and no
 * multiplied quantities.
 *
 * Quantity: VIEW_INVENTORY.ONHAND (what the POS itself reports), then
 * STOCKING.ONHAND, then the cached ITEMS.QTY.
 * Price: the highest positive IS_SALES1; 0 means "no price stored".
 *
 * Movement totals come from one GROUP BY over TRANSACTION_DETAILS joined on
 * ITEM_ID: quantities are the sum of the matching QTY column, values are the
 * sum of TRA_DET_TOTALITEM on the same rows (the line value after discount).
 * No TRANS_TYPE filter is used: the columns already say what the movement is,
 * so no type numbering can be misread.
 */
public final class OracleSource {

    public static final int DEFAULT_LIMIT = 5000;
    private static final int ORA_TABLE_OR_VIEW_MISSING = 942;

    private OracleSource() {
    }

    public static String sql(String schema, int limit, boolean withInventoryView) {
        return sql(schema, limit, withInventoryView, true);
    }

    public static String sql(String schema, int limit, boolean withInventoryView, boolean withTotals) {
        String owner = DbConfig.owner(schema);
        String qty = withInventoryView
                ? "NVL((SELECT SUM(v.ONHAND)"
                  + "        FROM " + owner + ".VIEW_INVENTORY v"
                  + "       WHERE v.ITEM_ID = i.ITEM_ID),"
                  + "    NVL((SELECT SUM(st.ONHAND)"
                  + "           FROM " + owner + ".STOCKING st"
                  + "          WHERE st.ITEM_ID = i.ITEM_ID), NVL(i.QTY, 0))) AS QTY"
                : "NVL((SELECT SUM(st.ONHAND)"
                  + "        FROM " + owner + ".STOCKING st"
                  + "       WHERE st.ITEM_ID = i.ITEM_ID), NVL(i.QTY, 0)) AS QTY";

        String totals = withTotals
                ? " LEFT JOIN (SELECT d.ITEM_ID AS DID,"
                  + " SUM(NVL(d.QTYIN_PUR,0)) AS PUR_QTY,"
                  + " SUM(CASE WHEN NVL(d.QTYIN_PUR,0) <> 0 THEN NVL(d.TRA_DET_TOTALITEM,0) ELSE 0 END) AS PUR_VAL,"
                  + " SUM(NVL(d.QTYOUT_SAL,0)) AS SAL_QTY,"
                  + " SUM(CASE WHEN NVL(d.QTYOUT_SAL,0) <> 0 THEN NVL(d.TRA_DET_TOTALITEM,0) ELSE 0 END) AS SAL_VAL,"
                  + " SUM(NVL(d.QTYIN_RSAL,0)) AS RSAL_QTY,"
                  + " SUM(CASE WHEN NVL(d.QTYIN_RSAL,0) <> 0 THEN NVL(d.TRA_DET_TOTALITEM,0) ELSE 0 END) AS RSAL_VAL,"
                  + " SUM(NVL(d.QTYOUT_RPUR,0)) AS RPUR_QTY,"
                  + " SUM(CASE WHEN NVL(d.QTYOUT_RPUR,0) <> 0 THEN NVL(d.TRA_DET_TOTALITEM,0) ELSE 0 END) AS RPUR_VAL"
                  + " FROM " + owner + ".TRANSACTION_DETAILS d"
                  + " GROUP BY d.ITEM_ID) t ON t.DID = i.ITEM_ID"
                : "";
        String totalsCols = withTotals
                ? ", NVL(t.PUR_QTY,0) AS PUR_QTY"
                  + ", NVL(t.PUR_VAL,0) AS PUR_VAL"
                  + ", NVL(t.SAL_QTY,0) AS SAL_QTY"
                  + ", NVL(t.SAL_VAL,0) AS SAL_VAL"
                  + ", NVL(t.RSAL_QTY,0) AS RSAL_QTY"
                  + ", NVL(t.RSAL_VAL,0) AS RSAL_VAL"
                  + ", NVL(t.RPUR_QTY,0) AS RPUR_QTY"
                  + ", NVL(t.RPUR_VAL,0) AS RPUR_VAL"
                : "";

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
                + " " + qty + totalsCols
                + " FROM " + owner + ".ITEMS i"
                + totals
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
        boolean withView = true;
        boolean withTotals = true;
        while (true) {
            try {
                return query(schema, limit, withView, withTotals);
            } catch (SQLException error) {
                if (error.getErrorCode() != ORA_TABLE_OR_VIEW_MISSING) {
                    throw error;
                }
                // A table this schema does not have: keep the lookup working with
                // STOCKING / ITEMS.QTY and, if needed, without movement totals.
                if (withTotals) {
                    withTotals = false;
                } else if (withView) {
                    withView = false;
                } else {
                    throw error;
                }
            }
        }
    }

    private static List<Item> query(String schema, int limit, boolean withView, boolean withTotals)
            throws Exception {
        String query = sql(schema, limit, withView, withTotals);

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
                            rs.getDouble("QTY"),
                            withTotals ? new Item.Movement(rs.getDouble("PUR_QTY"), rs.getDouble("PUR_VAL")) : null,
                            withTotals ? new Item.Movement(rs.getDouble("SAL_QTY"), rs.getDouble("SAL_VAL")) : null,
                            withTotals ? new Item.Movement(rs.getDouble("RPUR_QTY"), rs.getDouble("RPUR_VAL")) : null,
                            withTotals ? new Item.Movement(rs.getDouble("RSAL_QTY"), rs.getDouble("RSAL_VAL")) : null));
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
