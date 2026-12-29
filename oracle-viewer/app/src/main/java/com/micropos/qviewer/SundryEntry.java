package com.micropos.qviewer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * Records a miscellaneous income or expense movement (نثريات) in the shop's
 * Oracle schema, in the same shape the POS writes for its two treasury forms
 * "وارد نثريات للخزينة" and "صرف نثريات من الخزينة":
 *
 *   TRANS_TYPE = 8 / TRANS_NAME = 'وارد نثريات'   (cash in)
 *   TRANS_TYPE = 9 / TRANS_NAME = 'صرف نثريات'    (cash out)
 *   TRANS_DATE                          : the movement date (midnight)
 *   TRANS_TOT_ITEMS / TRANS_NET_ITEMS / FINAL_NET : the amount
 *   TRANS_WSID                          : the box (خزنة), 1 in this shop
 *   EMP_ID                              : optional employee
 *   PAID_ID                             : كود النثريات (PAIDOUT)
 *   PAID_ID_PARENT                      : #م رئيسي (PAIDOUT, optional)
 *   TRANS_NOTES                         : optional note
 *   CASH_PAYMENT / VISA_PAYMENT         : cash amount / "فيزا (أخرى)" amount
 *   USER_NAME                           : an existing USERS.USER_ID of box 1
 *
 * The same triggers the POS relies on fill the rest: TRIG_T_OFFLINESEQ builds
 * T_OFFLINESEQ and TRIG_SEQFLAG assigns SEQFLAG. TRIG_LOCK_POSTED rejects a
 * row whose USER_NAME is not a real user of the box.
 */
public final class SundryEntry {

    /** TRANS_TYPE of "وارد نثريات" (money into the box). */
    public static final int TYPE_IN = 8;
    /** TRANS_TYPE of "صرف نثريات" (money out of the box). */
    public static final int TYPE_OUT = 9;

    private static final String NAME_IN = "وارد نثريات";
    private static final String NAME_OUT = "صرف نثريات";

    /** The box (workstation) new movements are booked on. */
    public static final int WORKSTATION = 1;
    /** Preferred USERS.USER_ID; TRIG_LOCK_POSTED rejects a row without a real user. */
    private static final String PREFERRED_USER = "admin";
    /** TRANSACTIONS.TRANS_NOTES is VARCHAR2(200). */
    public static final int MAX_NOTES = 200;
    /** NUMBER(10,2) holds at most this much. */
    public static final double MAX_AMOUNT = 99999999.99;

    private static final int ORA_UNIQUE_VIOLATED = 1;
    private static final int ATTEMPTS = 3;

    private SundryEntry() {
    }

    private static String schema() {
        return DbConfig.owner(DbConfig.active());
    }

    /** One code from PAIDOUT: used for كود النثريات and #م رئيسي. */
    public static final class Code {
        public final int id;
        public final String name;

        Code(int id, String name) {
            this.id = id;
            this.name = name == null ? "" : name.trim();
        }

        public String label() {
            return name.length() > 0 ? name : "كود " + id;
        }

        /** True when the term is part of the name or the code. */
        public boolean matches(String term) {
            String wanted = term == null ? "" : term.trim().toLowerCase(Locale.US);
            if (wanted.length() == 0) {
                return true;
            }
            return String.valueOf(id).contains(wanted)
                    || name.toLowerCase(Locale.US).contains(wanted);
        }
    }

    /** Every PAIDOUT code that has a name, lowest code first. */
    public static List<Code> codes() throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT PAID_ID, PAID_NAME FROM " + schema() + ".PAIDOUT"
                            + " WHERE PAID_NAME IS NOT NULL ORDER BY PAID_ID");
            try {
                ResultSet rs = statement.executeQuery();
                List<Code> rows = new ArrayList<Code>();
                try {
                    while (rs.next()) {
                        rows.add(new Code(rs.getInt("PAID_ID"), rs.getString("PAID_NAME")));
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

    /** The document number the next movement of this type will get. */
    public static int nextDocumentNo(int type) throws Exception {
        Connection connection = connect();
        try {
            return nextDocumentNo(connection, type);
        } finally {
            connection.close();
        }
    }

    private static int nextDocumentNo(Connection connection, int type) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(
                "SELECT NVL(MAX(TRANS_NO), 0) + 1 FROM " + schema() + ".TRANSACTIONS"
                        + " WHERE TRANS_TYPE = ? AND TRANS_WSID = " + WORKSTATION);
        try {
            statement.setInt(1, type);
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
     * Inserts one movement and commits it.
     *
     * The document number is read and used inside the same transaction; if the
     * POS takes the number first, the insert fails on the primary key and is
     * retried with the next free number.
     *
     * @param type       {@link #TYPE_IN} or {@link #TYPE_OUT}
     * @param employeeId EMP_ID, or 0 for no employee
     * @param paidId     كود النثريات (PAIDOUT.PAID_ID), or 0 for none
     * @param parentId   #م رئيسي (PAIDOUT.PAID_ID), or 0 for none
     * @param visaOther  true when the "فيزا (أخرى)" box is checked: the amount
     *                   is booked on visa, so it is not cash in the box
     * @return the document number that was saved
     */
    public static int save(int type, Date date, int employeeId, int paidId, int parentId,
                           double amount, String notes, boolean visaOther) throws Exception {
        if (type != TYPE_IN && type != TYPE_OUT) {
            throw new SQLException("نوع حركة النثريات غير معروف");
        }
        String note = cleanNotes(notes);

        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            SQLException last = null;
            for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
                int documentNo = nextDocumentNo(connection, type);
                try {
                    insert(connection, documentNo, type, date, employeeId, paidId, parentId,
                            amount, note, visaOther);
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

    /** The note to store: trimmed, capped, and null when empty (like the POS). */
    private static String cleanNotes(String notes) {
        if (notes == null) {
            return null;
        }
        String note = notes.trim();
        if (note.length() > MAX_NOTES) {
            note = note.substring(0, MAX_NOTES);
        }
        return note.length() == 0 ? null : note;
    }

    /** A readable reason, including the POS's refusal of posted documents. */
    public static String describe(Throwable error) {
        SQLException sql = error instanceof SQLException ? (SQLException) error : null;
        while (sql != null) {
            if (sql.getErrorCode() == 20002) {
                String message = sql.getMessage() == null ? "" : sql.getMessage();
                if (message.contains("delete")) {
                    return "الحركة مرحَّلة في الكاشير ولا يمكن حذفها";
                }
                if (message.contains("update")) {
                    return "الحركة مرحَّلة في الكاشير ولا يمكن تعديلها";
                }
            }
            sql = sql.getNextException();
        }
        return OracleSource.describeError(error);
    }

    private static void insert(Connection connection, int documentNo, int type, Date date,
                               int employeeId, int paidId, int parentId, double amount,
                               String note, boolean visaOther) throws SQLException {
        String name = type == TYPE_IN ? NAME_IN : NAME_OUT;
        String sql = "INSERT INTO " + schema() + ".TRANSACTIONS ("
                + "TRANS_NO, TRANS_TYPE, TRANS_NAME, TRANS_DATE, TRANS_TOT_ITEMS,"
                + " TRANS_VISA, TRANS_WSID, TRANS_NOTES, EMP_ID, TRANS_NET_ITEMS,"
                + " PAID_ID, PAID_ID_PARENT, FINAL_NET, TAX_VALUE, VAT_VALUE, FREIGHT,"
                + " CASH_PAYMENT, VISA_PAYMENT, USER_NAME, CREATED_DATE)"
                + " VALUES (?, ?, ?, TRUNC(?), ?, 0, " + WORKSTATION + ", ?, ?, ?,"
                + " ?, ?, ?, 0, 0, 0, ?, ?, ?, SYSDATE)";
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            statement.setInt(1, documentNo);
            statement.setInt(2, type);
            statement.setString(3, name);
            statement.setDate(4, new java.sql.Date(date.getTime()));
            statement.setDouble(5, amount);
            statement.setString(6, note);
            if (employeeId > 0) {
                statement.setInt(7, employeeId);
            } else {
                statement.setNull(7, java.sql.Types.INTEGER);
            }
            statement.setDouble(8, amount);
            if (paidId > 0) {
                statement.setInt(9, paidId);
            } else {
                statement.setNull(9, java.sql.Types.INTEGER);
            }
            if (parentId > 0) {
                statement.setInt(10, parentId);
            } else {
                statement.setNull(10, java.sql.Types.INTEGER);
            }
            statement.setDouble(11, amount);
            statement.setDouble(12, visaOther ? 0d : amount);
            statement.setDouble(13, visaOther ? amount : 0d);
            statement.setString(14, shopUser(connection));
            statement.executeUpdate();
        } finally {
            statement.close();
        }
    }

    /**
     * The USER_ID the movement is booked under: a user of this box, preferring
     * the shop's admin account. The trigger's lookup by user name cannot come
     * back empty.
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
        props.setProperty("v$session.program", "SundryEntry");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }
}
