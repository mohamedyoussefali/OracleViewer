package com.micropos.qviewer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Read-only reader for the S2026 Oracle schema.
 *
 * The whole app reads through this class once a connection is configured:
 *
 *   ITEMS (ITEM_ID, ITEM_NAME, ITEM_BARCODE, QTY, CV_ID, CV_TYPE)
 *   ITEMS_SIZES (ITEM_ID, IS_SALES1 = selling price)
 *   CUSTOMERS_VENDORS (CV_ID, CV_TYPE, CV_NAME)
 *
 * CV_ID alone is not unique (customers use type 0, suppliers type 1), so the
 * join also matches CV_TYPE — otherwise supplier names are duplicated.
 */
public final class OracleSource {

    public static final int DEFAULT_LIMIT = 5000;

    private OracleSource() {
    }

    public static String sql(DbConfig cfg, int limit) {
        String owner = cfg.owner();
        return "SELECT * FROM ("
                + " SELECT i.ITEM_ID AS CODE,"
                + " i.ITEM_BARCODE AS BARCODE,"
                + " i.ITEM_NAME AS NAME,"
                + " cv.CV_NAME AS SUPPLIER,"
                + " NVL(s.PRICE, 0) AS PRICE,"
                + " NVL(i.QTY, 0) AS QTY"
                + " FROM " + owner + ".ITEMS i"
                + " LEFT JOIN " + owner + ".CUSTOMERS_VENDORS cv"
                + "   ON cv.CV_ID = i.CV_ID AND cv.CV_TYPE = i.CV_TYPE"
                + " LEFT JOIN (SELECT ITEM_ID, MAX(IS_SALES1) AS PRICE"
                + "              FROM " + owner + ".ITEMS_SIZES GROUP BY ITEM_ID) s"
                + "   ON s.ITEM_ID = i.ITEM_ID"
                + " ORDER BY i.ITEM_NAME"
                + ") WHERE ROWNUM <= " + limit;
    }

    /** Loads every item row; cheap enough for a lookup app (a few thousand rows). */
    public static List<Item> load(DbConfig cfg) throws Exception {
        return load(cfg, DEFAULT_LIMIT);
    }

    public static List<Item> load(DbConfig cfg, int limit) throws Exception {
        String query = sql(cfg, limit);

        Class.forName("oracle.jdbc.driver.OracleDriver");

        Properties props = new Properties();
        props.setProperty("user", cfg.user.trim());
        props.setProperty("password", cfg.password);
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "ItemLookup");

        DriverManager.setLoginTimeout(15);
        Connection connection = DriverManager.getConnection(cfg.url(), props);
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
