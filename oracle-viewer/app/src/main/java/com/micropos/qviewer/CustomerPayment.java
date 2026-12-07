package com.micropos.qviewer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * Records a cash payment to a customer in the shop's Oracle schema.
 *
 * The POS stores such a payment as a TRANSACTIONS row with
 * TRANS_TYPE = 5 and TRANS_NAME = 'وارد نقدية', exactly the shape the old
 * invoices in the schema already have:
 *
 *   TRANS_NO / TRANS_TYPE / TRANS_WSID  : primary key, TRANS_NO counted per type
 *   TRANS_DATE                          : the payment date (midnight, like the POS)
 *   TRANS_TOT_ITEMS / TRANS_NET_ITEMS / FINAL_NET : the paid amount
 *   CV_ID / CV_TYPE = 0                 : the customer account
 *   TRANS_NOTES                         : the payment note ('نقدى' by default)
 *   USER_NAME                           : must be an existing USERS.USER_ID
 *
 * Two triggers do the rest: TRIG_T_OFFLINESEQ builds the unique offline key
 * (workshop + type + warehouse + document number) and TRIG_SEQFLAG assigns
 * SEQFLAG, so neither is written here. TRIG_LOCK_POSTED rejects the row when
 * USER_NAME is not a real user of the box, or when TRANS_WSID belongs to
 * another box, which is why the workstation and the user are fixed below.
 *
 * A payment is inserted, updated or deleted in one transaction, so the
 * customer account gains exactly the movement that was saved and nothing else.
 * The POS's own audit trigger writes an UPDATE/DELETE row to CONTROLS, and a
 * posted document (POSTED = 'T') is refused by TRIG_LOCK_POSTED.
 */
public final class CustomerPayment {

    /** TRANS_TYPE of a customer cash receipt in the POS. */
    private static final int TYPE_CASH_PAYMENT = 4;
    /** The name the POS itself writes for that type. */
    private static final String PAYMENT_NAME = "وارد نقدية";
    /** The box (workstation) this app books new payments on; all shop users share box 1. */
    public static final int WORKSTATION = 1;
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

    private CustomerPayment() {
    }

    private static String schema() {
        return DbConfig.owner(DbConfig.active());
    }

    /**
     * One saved cash payment: the list row, and the values the edit form
     * starts from. The amount is FINAL_NET (the field the payment is booked
     * with), falling back to TRANS_TOT_ITEMS for older rows.
     */
    public static final class Voucher {
        public final int documentNo;
        /** The box that owns the row; a document is TRANS_NO + TYPE + WSID. */
        public final int wsid;
        public final Date date;
        public final double amount;
        public final String notes;
        public final int customerCode;
        public final String customerName;

        Voucher(int documentNo, int wsid, Date date, double amount, String notes,
                int customerCode, String customerName) {
            this.documentNo = documentNo;
            this.wsid = wsid;
            this.date = date;
            this.amount = amount;
            this.notes = notes == null ? "" : notes.trim();
            this.customerCode = customerCode;
            this.customerName = customerName == null ? "" : customerName.trim();
        }

        /** True when the term is part of the number, customer, amount, date or note. */
        public boolean matches(String term) {
            String wanted = normalize(term);
            if (wanted.length() == 0) {
                return true;
            }
            if (String.valueOf(documentNo).contains(wanted)) {
                return true;
            }
            if (String.valueOf(customerCode).contains(wanted)) {
                return true;
            }
            if (customerName.toLowerCase(Locale.US).contains(wanted)) {
                return true;
            }
            if (notes.toLowerCase(Locale.US).contains(wanted)) {
                return true;
            }
            if (date != null) {
                SimpleDateFormat format = new SimpleDateFormat("dd/MM/yyyy", Locale.US);
                if (format.format(date).contains(wanted)) {
                    return true;
                }
            }
            String digits = digitsOnly(wanted);
            return digits.length() > 0
                    && (digitsOnly(Item.money(amount)).contains(digits)
                    || digitsOnly(Item.amount(amount)).contains(digits));
        }

        /** Arabic-Indic and Persian digits become plain digits, as in the amount parser. */
        private static String normalize(String raw) {
            if (raw == null) {
                return "";
            }
            StringBuilder value = new StringBuilder();
            for (int i = 0; i < raw.length(); i++) {
                char ch = raw.charAt(i);
                if (ch >= '\u0660' && ch <= '\u0669') {
                    value.append((char) ('0' + (ch - '\u0660')));
                } else if (ch >= '\u06F0' && ch <= '\u06F9') {
                    value.append((char) ('0' + (ch - '\u06F0')));
                } else if (ch == '\u066B') {
                    value.append('.');
                } else if (ch == '\u066C') {
                    // Arabic thousands separator
                } else {
                    value.append(ch);
                }
            }
            return value.toString().trim().toLowerCase(Locale.US);
        }

        private static String digitsOnly(String value) {
            StringBuilder digits = new StringBuilder();
            for (int i = 0; i < value.length(); i++) {
                char ch = value.charAt(i);
                if ((ch >= '0' && ch <= '9') || ch == '.') {
                    digits.append(ch);
                }
            }
            return digits.toString();
        }
    }

    /** Every saved cash payment, newest document first, with its customer's name. */
    public static List<Voucher> vouchers() throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT t.TRANS_NO, t.TRANS_WSID, t.TRANS_DATE,"
                            + " NVL(t.FINAL_NET, 0) AS NET, NVL(t.TRANS_TOT_ITEMS, 0) AS TOT,"
                            + " t.TRANS_NOTES, NVL(t.CV_ID, 0) AS CV,"
                            + " (SELECT MAX(c.CV_NAME) FROM " + schema() + ".CUSTOMERS_VENDORS c"
                            + " WHERE c.CV_ID = t.CV_ID AND c.CV_TYPE = 0) AS CV_NAME"
                            + " FROM " + schema() + ".TRANSACTIONS t"
                            + " WHERE t.TRANS_TYPE IN (" + TYPE_CASH_PAYMENT + ", 5)"
                            + " AND t.CV_TYPE = 0"
                            + " ORDER BY t.TRANS_NO DESC");
            try {
                ResultSet rs = statement.executeQuery();
                List<Voucher> rows = new ArrayList<Voucher>();
                try {
                    while (rs.next()) {
                        rows.add(readVoucher(rs));
                    }
                } finally {
                    rs.close();
                }
                return rows;
            } finally {
                statement.close();
            }
        } finally {
            connection.close();
        }
    }

    /** One payment by its document key, or null when it no longer exists. */
    public static Voucher voucher(int documentNo, int wsid) throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT t.TRANS_NO, t.TRANS_WSID, t.TRANS_DATE,"
                            + " NVL(t.FINAL_NET, 0) AS NET, NVL(t.TRANS_TOT_ITEMS, 0) AS TOT,"
                            + " t.TRANS_NOTES, NVL(t.CV_ID, 0) AS CV,"
                            + " (SELECT MAX(c.CV_NAME) FROM " + schema() + ".CUSTOMERS_VENDORS c"
                            + " WHERE c.CV_ID = t.CV_ID AND c.CV_TYPE = 0) AS CV_NAME"
                            + " FROM " + schema() + ".TRANSACTIONS t"
                            + " WHERE t.TRANS_NO = ? AND t.TRANS_TYPE IN (" + TYPE_CASH_PAYMENT + ", 5)"
                            + " AND t.CV_TYPE = 0"
                            + " AND t.TRANS_WSID = ?");
            try {
                statement.setInt(1, documentNo);
                statement.setInt(2, wsid);
                ResultSet rs = statement.executeQuery();
                try {
                    return rs.next() ? readVoucher(rs) : null;
                } finally {
                    rs.close();
                }
            } finally {
                statement.close();
            }
        } finally {
            connection.close();
        }
    }

    private static Voucher readVoucher(ResultSet rs) throws SQLException {
        double amount = rs.getDouble("NET");
        if (Math.abs(amount) < 0.005) {
            amount = rs.getDouble("TOT");
        }
        return new Voucher(rs.getInt("TRANS_NO"), rs.getInt("TRANS_WSID"),
                rs.getTimestamp("TRANS_DATE"), amount, rs.getString("TRANS_NOTES"),
                rs.getInt("CV"), rs.getString("CV_NAME"));
    }

    /** Every customer account (CV_TYPE = 0), alphabetically by name. */
    public static List<Customer> customers() throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT CV_ID, CV_NAME FROM " + schema() + ".CUSTOMERS_VENDORS"
                            + " WHERE CV_TYPE = 0 ORDER BY CV_NAME");
            ResultSet rs = statement.executeQuery();
            List<Customer> rows = new ArrayList<Customer>();
            try {
                while (rs.next()) {
                    rows.add(new Customer(rs.getInt("CV_ID"), rs.getString("CV_NAME")));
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
    public static int save(int customerCode, Date date, double amount, String notes) throws Exception {
        String note = cleanNotes(notes);

        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            SQLException last = null;
            for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
                int documentNo = nextDocumentNo(connection);
                try {
                    insert(connection, documentNo, customerCode, date, amount, note);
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

    /**
     * Changes an existing payment and commits it: date, customer, amount and
     * note. The document number and the row's user are left alone, so the
     * POS audit trigger (CONTROLS) records only the fields that really changed.
     *
     * @return true when the row was found and updated
     */
    public static boolean update(int documentNo, int wsid, int customerCode,
                                 Date date, double amount, String notes) throws Exception {
        String note = cleanNotes(notes);

        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            PreparedStatement statement = connection.prepareStatement(
                    "UPDATE " + schema() + ".TRANSACTIONS SET TRANS_DATE = TRUNC(?),"
                            + " TRANS_TOT_ITEMS = ?, TRANS_NET_ITEMS = ?, FINAL_NET = ?,"
                            + " CV_ID = ?, TRANS_NOTES = ?"
                            + " WHERE TRANS_NO = ? AND TRANS_TYPE = " + TYPE_CASH_PAYMENT
                            + " AND TRANS_WSID = ?");
            try {
                statement.setDate(1, new java.sql.Date(date.getTime()));
                statement.setDouble(2, amount);
                statement.setDouble(3, amount);
                statement.setDouble(4, amount);
                statement.setInt(5, customerCode);
                statement.setString(6, note);
                statement.setInt(7, documentNo);
                statement.setInt(8, wsid);
                int rows = statement.executeUpdate();
                connection.commit();
                return rows > 0;
            } catch (SQLException error) {
                connection.rollback();
                throw error;
            } finally {
                statement.close();
            }
        } finally {
            connection.close();
        }
    }

    /**
     * Removes a payment and commits it, so the customer account loses it.
     *
     * @return true when the row was found and deleted
     */
    public static boolean delete(int documentNo, int wsid) throws Exception {
        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM " + schema() + ".TRANSACTIONS"
                            + " WHERE TRANS_NO = ? AND TRANS_TYPE = " + TYPE_CASH_PAYMENT
                            + " AND TRANS_WSID = ?");
            try {
                statement.setInt(1, documentNo);
                statement.setInt(2, wsid);
                int rows = statement.executeUpdate();
                connection.commit();
                return rows > 0;
            } catch (SQLException error) {
                connection.rollback();
                throw error;
            } finally {
                statement.close();
            }
        } finally {
            connection.close();
        }
    }

    /** The note to store: trimmed, capped, and the POS's default when empty. */
    private static String cleanNotes(String notes) {
        String note = notes == null ? "" : notes.trim();
        if (note.length() > MAX_NOTES) {
            note = note.substring(0, MAX_NOTES);
        }
        return note.length() == 0 ? DEFAULT_NOTES : note;
    }

    /** A readable reason, including the POS's refusal of posted documents. */
    public static String describe(Throwable error) {
        SQLException sql = error instanceof SQLException ? (SQLException) error : null;
        while (sql != null) {
            if (sql.getErrorCode() == 20002) {
                String message = sql.getMessage() == null ? "" : sql.getMessage();
                if (message.contains("delete")) {
                    return "الإذن مرحَّل في الكاشير ولا يمكن حذفه";
                }
                if (message.contains("update")) {
                    return "الإذن مرحَّل في الكاشير ولا يمكن تعديله";
                }
            }
            sql = sql.getNextException();
        }
        return OracleSource.describeError(error);
    }

    private static void insert(Connection connection, int documentNo, int customerCode,
                               Date date, double amount, String note) throws SQLException {
        String sql = "INSERT INTO " + schema() + ".TRANSACTIONS ("
                + "TRANS_NO, TRANS_TYPE, TRANS_NAME, TRANS_DATE, TRANS_TOT_ITEMS,"
                + " TRANS_VISA, TRANS_WSID, TRANS_NOTES, CV_ID, TRANS_NET_ITEMS,"
                + " CV_TYPE, FINAL_NET, USER_NAME, CREATED_DATE)"
                + " VALUES (?, " + TYPE_CASH_PAYMENT + ", '" + PAYMENT_NAME + "', TRUNC(?), ?,"
                + " 0, " + WORKSTATION + ", ?, ?, ?, 0, ?, ?, SYSDATE)";
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            statement.setInt(1, documentNo);
            statement.setDate(2, new java.sql.Date(date.getTime()));
            statement.setDouble(3, amount);
            statement.setString(4, note);
            statement.setInt(5, customerCode);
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
        props.setProperty("user", DbConfig.user());
        props.setProperty("password", DbConfig.password());
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "CustomerPayment");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }
}
