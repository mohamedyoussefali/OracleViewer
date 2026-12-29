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
     * One saved نثريات movement: a row of the records screen and the values
     * the edit form starts from. The amount follows the cashier box rule:
     * FINAL_NET, then TRANS_NET_ITEMS, then TRANS_TOT_ITEMS.
     */
    public static final class Entry {
        public final int documentNo;
        public final int type;
        public final int wsid;
        public final Date date;
        public final double amount;
        public final String notes;
        public final int employeeId;
        public final String employeeName;
        public final int paidId;
        public final String paidName;
        public final int parentId;
        public final String parentName;
        /** True when the row was booked on visa ("فيزا (أخرى)"): no cash in the box. */
        public final boolean visaOther;

        Entry(int documentNo, int type, int wsid, Date date, double amount, String notes,
              int employeeId, String employeeName, int paidId, String paidName,
              int parentId, String parentName, boolean visaOther) {
            this.documentNo = documentNo;
            this.type = type;
            this.wsid = wsid;
            this.date = date;
            this.amount = amount;
            this.notes = notes == null ? "" : notes.trim();
            this.employeeId = employeeId;
            this.employeeName = employeeName == null ? "" : employeeName.trim();
            this.paidId = paidId;
            this.paidName = paidName == null ? "" : paidName.trim();
            this.parentId = parentId;
            this.parentName = parentName == null ? "" : parentName.trim();
            this.visaOther = visaOther;
        }

        public boolean isIncoming() {
            return type == TYPE_IN;
        }

        /** "وارد نثريات" or "صرف نثريات". */
        public String typeLabel() {
            return isIncoming() ? NAME_IN : NAME_OUT;
        }

        public String employeeLabel() {
            if (employeeName.length() > 0) {
                return employeeName;
            }
            return employeeId > 0 ? "موظف " + employeeId : "—";
        }

        public String paidLabel() {
            return codeText(paidId, paidName);
        }

        public String parentLabel() {
            return codeText(parentId, parentName);
        }

        private static String codeText(int id, String name) {
            if (name.length() > 0) {
                return name;
            }
            return id > 0 ? "كود " + id : "—";
        }

        /** True when the term is part of the type, number, date, employee, codes, amount or note. */
        public boolean matches(String term) {
            String wanted = normalize(term);
            if (wanted.length() == 0) {
                return true;
            }
            if (String.valueOf(documentNo).contains(wanted)) {
                return true;
            }
            if (typeLabel().toLowerCase(Locale.US).contains(wanted)) {
                return true;
            }
            if (("خزنة " + wsid).contains(wanted)) {
                return true;
            }
            if (employeeLabel().toLowerCase(Locale.US).contains(wanted)) {
                return true;
            }
            if (paidLabel().toLowerCase(Locale.US).contains(wanted)
                    || parentLabel().toLowerCase(Locale.US).contains(wanted)) {
                return true;
            }
            if (paidId > 0 && String.valueOf(paidId).equals(wanted)) {
                return true;
            }
            if (parentId > 0 && String.valueOf(parentId).equals(wanted)) {
                return true;
            }
            if (notes.toLowerCase(Locale.US).contains(wanted)) {
                return true;
            }
            if (visaOther && ("فيزا".contains(wanted) || "فيزا (أخرى)".contains(wanted))) {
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

    private static final String ENTRY_COLUMNS =
            "SELECT t.TRANS_NO, t.TRANS_TYPE, t.TRANS_WSID, t.TRANS_DATE,"
                    + " NVL(t.FINAL_NET, 0) AS FINAL_NET, NVL(t.TRANS_NET_ITEMS, 0) AS NET_ITEMS,"
                    + " NVL(t.TRANS_TOT_ITEMS, 0) AS TOT_ITEMS, t.TRANS_NOTES,"
                    + " NVL(t.EMP_ID, 0) AS EMP_ID, NVL(t.PAID_ID, 0) AS PAID_ID,"
                    + " NVL(t.PAID_ID_PARENT, 0) AS PARENT_ID,"
                    + " NVL(t.CASH_PAYMENT, 0) AS CASH_PAYMENT, NVL(t.VISA_PAYMENT, 0) AS VISA_PAYMENT,"
                    + " NVL((SELECT MAX(e.EMP_NAME) FROM %s.EMPLOYEES e"
                    + " WHERE e.EMP_ID = t.EMP_ID), '') AS EMP_NAME,"
                    + " NVL((SELECT MAX(p.PAID_NAME) FROM %s.PAIDOUT p"
                    + " WHERE p.PAID_ID = t.PAID_ID), '') AS PAID_NAME,"
                    + " NVL((SELECT MAX(p2.PAID_NAME) FROM %s.PAIDOUT p2"
                    + " WHERE p2.PAID_ID = t.PAID_ID_PARENT), '') AS PARENT_NAME";

    /** Every نثريات movement (types 8 and 9), newest date and document first. */
    public static List<Entry> entries() throws Exception {
        Connection connection = connect();
        try {
            String owner = schema();
            PreparedStatement statement = connection.prepareStatement(
                    String.format(Locale.US, ENTRY_COLUMNS, owner, owner, owner)
                            + " FROM " + owner + ".TRANSACTIONS t"
                            + " WHERE t.TRANS_TYPE IN (" + TYPE_IN + ", " + TYPE_OUT + ")"
                            + " ORDER BY t.TRANS_DATE DESC, t.TRANS_NO DESC, t.TRANS_TYPE DESC");
            try {
                ResultSet rs = statement.executeQuery();
                List<Entry> rows = new ArrayList<Entry>();
                try {
                    while (rs.next()) {
                        rows.add(readEntry(rs));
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

    /** One movement by its key (TRANS_NO + TRANS_TYPE + TRANS_WSID), or null when it is gone. */
    public static Entry entry(int type, int documentNo, int wsid) throws Exception {
        Connection connection = connect();
        try {
            String owner = schema();
            PreparedStatement statement = connection.prepareStatement(
                    String.format(Locale.US, ENTRY_COLUMNS, owner, owner, owner)
                            + " FROM " + owner + ".TRANSACTIONS t"
                            + " WHERE t.TRANS_NO = ? AND t.TRANS_TYPE = ?"
                            + " AND t.TRANS_WSID = ?");
            try {
                statement.setInt(1, documentNo);
                statement.setInt(2, type);
                statement.setInt(3, wsid);
                ResultSet rs = statement.executeQuery();
                try {
                    return rs.next() ? readEntry(rs) : null;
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

    private static Entry readEntry(ResultSet rs) throws SQLException {
        double finalNet = rs.getDouble("FINAL_NET");
        double netItems = rs.getDouble("NET_ITEMS");
        double tot = rs.getDouble("TOT_ITEMS");
        double net = Math.abs(finalNet) > 0.005 ? finalNet
                : (Math.abs(netItems) > 0.005 ? netItems : tot);
        double amount = Math.abs(net);
        double cashPayment = rs.getDouble("CASH_PAYMENT");
        double visaPayment = rs.getDouble("VISA_PAYMENT");
        // "فيزا (أخرى)": the whole amount sits on VISA_PAYMENT and nothing on cash.
        boolean visaOther = visaPayment > 0.005 && cashPayment <= 0.005;
        return new Entry(rs.getInt("TRANS_NO"), rs.getInt("TRANS_TYPE"),
                rs.getInt("TRANS_WSID"), rs.getTimestamp("TRANS_DATE"), amount,
                rs.getString("TRANS_NOTES"), rs.getInt("EMP_ID"), rs.getString("EMP_NAME"),
                rs.getInt("PAID_ID"), rs.getString("PAID_NAME"),
                rs.getInt("PARENT_ID"), rs.getString("PARENT_NAME"), visaOther);
    }

    /**
     * Changes an existing movement and commits it: date, employee, codes, amount,
     * note and the cash / visa split. The document number, its type and the row's
     * user stay as they are. A movement the POS has posted is refused by
     * TRIG_LOCK_POSTED (see {@link #describe}).
     *
     * @return true when the row was found and updated
     */
    public static boolean update(int type, int documentNo, int wsid, Date date,
                                 int employeeId, int paidId, int parentId, double amount,
                                 String notes, boolean visaOther) throws Exception {
        if (type != TYPE_IN && type != TYPE_OUT) {
            throw new SQLException("نوع حركة النثريات غير معروف");
        }
        String note = cleanNotes(notes);
        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            PreparedStatement statement = connection.prepareStatement(
                    "UPDATE " + schema() + ".TRANSACTIONS SET TRANS_DATE = TRUNC(?)"
                            + ", TRANS_TOT_ITEMS = ?, TRANS_NET_ITEMS = ?, FINAL_NET = ?"
                            + ", EMP_ID = ?, PAID_ID = ?, PAID_ID_PARENT = ?, TRANS_NOTES = ?"
                            + ", CASH_PAYMENT = ?, VISA_PAYMENT = ?"
                            + " WHERE TRANS_NO = ? AND TRANS_TYPE = ? AND TRANS_WSID = ?");
            try {
                statement.setDate(1, new java.sql.Date(date.getTime()));
                statement.setDouble(2, amount);
                statement.setDouble(3, amount);
                statement.setDouble(4, amount);
                if (employeeId > 0) {
                    statement.setInt(5, employeeId);
                } else {
                    statement.setNull(5, java.sql.Types.INTEGER);
                }
                if (paidId > 0) {
                    statement.setInt(6, paidId);
                } else {
                    statement.setNull(6, java.sql.Types.INTEGER);
                }
                if (parentId > 0) {
                    statement.setInt(7, parentId);
                } else {
                    statement.setNull(7, java.sql.Types.INTEGER);
                }
                statement.setString(8, note);
                statement.setDouble(9, visaOther ? 0d : amount);
                statement.setDouble(10, visaOther ? amount : 0d);
                statement.setInt(11, documentNo);
                statement.setInt(12, type);
                statement.setInt(13, wsid);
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
     * Deletes one movement and commits it. TRIG_LOCK_POSTED refuses a posted
     * row; TRIG_TRANS writes the POS audit row in CONTROLS.
     *
     * @return true when the row was found and deleted
     */
    public static boolean delete(int type, int documentNo, int wsid) throws Exception {
        if (type != TYPE_IN && type != TYPE_OUT) {
            throw new SQLException("نوع حركة النثريات غير معروف");
        }
        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM " + schema() + ".TRANSACTIONS"
                            + " WHERE TRANS_NO = ? AND TRANS_TYPE = ? AND TRANS_WSID = ?");
            try {
                statement.setInt(1, documentNo);
                statement.setInt(2, type);
                statement.setInt(3, wsid);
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
