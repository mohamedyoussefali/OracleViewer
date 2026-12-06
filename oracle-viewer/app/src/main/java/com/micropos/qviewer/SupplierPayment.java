package com.micropos.qviewer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Properties;

/**
 * Records a cash payment to a supplier in the shop's Oracle schema.
 *
 * The POS stores such a payment as a TRANSACTIONS row with
 * TRANS_TYPE = 5 and TRANS_NAME = 'صرف نقدية', exactly the shape the old
 * invoices in the schema already have:
 *
 *   TRANS_NO / TRANS_TYPE / TRANS_WSID  : primary key, TRANS_NO counted per type
 *   TRANS_DATE                          : the payment date (midnight, like the POS)
 *   TRANS_TOT_ITEMS / TRANS_NET_ITEMS / FINAL_NET : the paid amount
 *   CV_ID / CV_TYPE = 1                 : the supplier account
 *   TRANS_NOTES                         : the payment note ('نقدى' by default)
 *   USER_NAME                           : must be an existing USERS.USER_ID
 *
 * Two triggers do the rest: TRIG_T_OFFLINESEQ builds the unique offline key
 * (workshop + type + warehouse + document number) and TRIG_SEQFLAG assigns
 * SEQFLAG, so neither is written here. TRIG_LOCK_POSTED rejects the row when
 * USER_NAME is not a real user of the box, or when TRANS_WSID belongs to
 * another box, which is why the workstation and the user are fixed below.
 *
 * Nothing is deleted or updated: one INSERT in one transaction, so the
 * supplier account gains exactly one payment or nothing at all.
 */
public final class SupplierPayment {

    /** TRANS_TYPE of a supplier cash payment in the POS. */
    private static final int TYPE_CASH_PAYMENT = 5;
    /** The name the POS itself writes for that type. */
    private static final String PAYMENT_NAME = "صرف نقدية";
    /** The box (workstation) the payments belong to; all shop users share box 1. */
    private static final int WORKSTATION = 1;
    /** Preferred USERS.USER_ID; TRIG_LOCK_POSTED rejects a row without a real user. */
    private static final String PREFERRED_USER = "admin";
    /** Default note, the word the POS puts on its own cash payments. */
    private static final String DEFAULT_NOTES = "نقدى";
    /** TRANSACTIONS.TRANS_NOTES is VARCHAR2(200). */
    public static final int MAX_NOTES = 200;
    /** NUMBER(10,2) holds at most this much. */
    public static final double MAX_AMOUNT = 99999999.99;
    /** A document number taken by a concurrent insert; retried with a fresh one. */
    private static final int ORA_UNIQUE_VIOLATED = 1;
    private static final int ATTEMPTS = 3;

    private SupplierPayment() {
    }

    private static String schema() {
        return DbConfig.owner(DbConfig.OWNERS[0]);
    }

    /** Every supplier account (CV_TYPE = 1), alphabetically by name. */
    public static List<Supplier> suppliers() throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT CV_ID, CV_NAME FROM " + schema() + ".CUSTOMERS_VENDORS"
                            + " WHERE CV_TYPE = 1 ORDER BY CV_NAME");
            ResultSet rs = statement.executeQuery();
            List<Supplier> rows = new ArrayList<Supplier>();
            try {
                while (rs.next()) {
                    rows.add(new Supplier(rs.getInt("CV_ID"), rs.getString("CV_NAME")));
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

    /** The document number the next cash payment will get. */
    public static int nextDocumentNo() throws Exception {
        Connection connection = connect();
        try {
            return nextDocumentNo(connection);
        } finally {
            connection.close();
        }
    }

    private static int nextDocumentNo(Connection connection) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(
                "SELECT NVL(MAX(TRANS_NO), 0) + 1 FROM " + schema() + ".TRANSACTIONS"
                        + " WHERE TRANS_TYPE = " + TYPE_CASH_PAYMENT
                        + " AND TRANS_WSID = " + WORKSTATION);
        try {
            ResultSet rs = statement.executeQuery();
            try {
                return rs.next() ? rs.getInt(1) : 1;
            } finally {
                rs.close();
            }
        } finally {
            statement.close();
        }
    }

    /**
     * Inserts the payment and commits it.
     *
     * The document number is read and used inside the same transaction; if a
     * payment from another till takes the number first, the insert fails on the
     * primary key and is retried with the next free number.
     *
     * @return the document number that was saved
     */
    public static int save(int supplierCode, Date date, double amount, String notes) throws Exception {
        String note = notes == null ? "" : notes.trim();
        if (note.length() > MAX_NOTES) {
            note = note.substring(0, MAX_NOTES);
        }
        if (note.length() == 0) {
            note = DEFAULT_NOTES;
        }

        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            SQLException last = null;
            for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
                int documentNo = nextDocumentNo(connection);
                try {
                    insert(connection, documentNo, supplierCode, date, amount, note);
                    connection.commit();
                    return documentNo;
                } catch (SQLException error) {
                    connection.rollback();
                    last = error;
                    if (error.getErrorCode() != ORA_UNIQUE_VIOLATED) {
                        throw error;
                    }
                }
            }
            throw last;
        } finally {
            connection.close();
        }
    }

    private static void insert(Connection connection, int documentNo, int supplierCode,
                               Date date, double amount, String note) throws SQLException {
        String sql = "INSERT INTO " + schema() + ".TRANSACTIONS ("
                + "TRANS_NO, TRANS_TYPE, TRANS_NAME, TRANS_DATE, TRANS_TOT_ITEMS,"
                + " TRANS_VISA, TRANS_WSID, TRANS_NOTES, CV_ID, TRANS_NET_ITEMS,"
                + " CV_TYPE, FINAL_NET, USER_NAME, CREATED_DATE)"
                + " VALUES (?, " + TYPE_CASH_PAYMENT + ", '" + PAYMENT_NAME + "', TRUNC(?), ?,"
                + " 0, " + WORKSTATION + ", ?, ?, ?, 1, ?, ?, SYSDATE)";
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            statement.setInt(1, documentNo);
            statement.setDate(2, new java.sql.Date(date.getTime()));
            statement.setDouble(3, amount);
            statement.setString(4, note);
            statement.setInt(5, supplierCode);
            statement.setDouble(6, amount);
            statement.setDouble(7, amount);
            statement.setString(8, shopUser(connection));
            statement.executeUpdate();
        } finally {
            statement.close();
        }
    }

    /**
     * The USER_ID the payment is booked under: a user of this box, preferring
     * the shop's admin account. The table always holds one, so the trigger's
     * lookup by user name cannot come back empty.
     */
    private static String shopUser(Connection connection) throws SQLException {
        String sql = "SELECT USER_ID FROM (SELECT USER_ID,"
                + " CASE WHEN USER_ID = ? THEN 0 ELSE 1 END AS BY_USER,"
                + " CASE WHEN TRIM(NVL(TO_CHAR(WS_ID), ' ')) = ? THEN 0 ELSE 1 END AS BY_BOX"
                + " FROM " + schema() + ".USERS"
                + " ORDER BY BY_USER, BY_BOX, USER_ID) WHERE ROWNUM <= 1";
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            statement.setString(1, PREFERRED_USER);
            statement.setString(2, String.valueOf(WORKSTATION));
            ResultSet rs = statement.executeQuery();
            try {
                if (rs.next()) {
                    String user = rs.getString(1);
                    if (user != null && user.trim().length() > 0) {
                        return user;
                    }
                }
            } finally {
                rs.close();
            }
        } finally {
            statement.close();
        }
        throw new SQLException("لا يوجد مستخدم مسجَّل في نظام الكاشير (جدول USERS)");
    }

    private static Connection connect() throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");

        Properties props = new Properties();
        props.setProperty("user", DbConfig.USER);
        props.setProperty("password", DbConfig.PASSWORD);
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "SupplierPayment");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }
}
