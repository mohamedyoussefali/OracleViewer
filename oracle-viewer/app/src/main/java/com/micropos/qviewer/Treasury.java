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
 * Cash in the box, read from the POS transactions.
 *
 * The POS does not keep a separate treasury table: every movement that
 * changes the cash in a box is a TRANSACTIONS row, so the balance of a box
 * is the sum of the cash that went in (customer receipts, miscellaneous
 * income) minus the cash that went out (supplier payments, miscellaneous
 * expenses). Each row carries TRANS_WSID, the box it was booked on, which is
 * what lets the user look at one box or a range of boxes.
 */
public final class Treasury {

    private Treasury() {
    }

    /** One cash box and the cash currently in it. */
    public static final class Box {
        public final int id;
        public final double total;

        Box(int id, double total) {
            this.id = id;
            this.total = total;
        }

        public String label() {
            return "خزنة " + id;
        }
    }

    /** Every box that has at least one movement, lowest id first. */
    public static List<Box> boxes() throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT TRANS_WSID, "
                            + " NVL(SUM(CASE WHEN TRANS_TYPE IN (4, 8) "
                            + " THEN NVL(FINAL_NET, NVL(TRANS_TOT_ITEMS, 0)) ELSE 0 END), 0) "
                            + " - NVL(SUM(CASE WHEN TRANS_TYPE IN (5, 9) "
                            + " THEN NVL(FINAL_NET, NVL(TRANS_TOT_ITEMS, 0)) ELSE 0 END), 0) AS TOTAL"
                            + " FROM " + schema() + ".TRANSACTIONS"
                            + " GROUP BY TRANS_WSID ORDER BY TRANS_WSID");
            try {
                ResultSet rs = statement.executeQuery();
                List<Box> rows = new ArrayList<Box>();
                try {
                    while (rs.next()) {
                        rows.add(new Box(rs.getInt("TRANS_WSID"), rs.getDouble("TOTAL")));
                    }
                } finally {
                    rs.close();
                }
                if (rows.isEmpty()) {
                    rows.add(new Box(1, 0d));
                }
                return rows;
            } finally {
                statement.close();
            }
        } finally {
            connection.close();
        }
    }

    private static String schema() {
        return DbConfig.owner(DbConfig.active());
    }

    private static Connection connect() throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");

        Properties props = new Properties();
        props.setProperty("user", DbConfig.user());
        props.setProperty("password", DbConfig.password());
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "Treasury");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }

    /** A readable reason for a failed load. */
    public static String describe(Throwable error) {
        return OracleSource.describeError(error);
    }
}