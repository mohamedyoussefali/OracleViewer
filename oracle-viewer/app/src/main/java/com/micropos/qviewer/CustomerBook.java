package com.micropos.qviewer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * The customer book: the CUSTOMERS_VENDORS rows of the chosen fiscal year with
 * CV_TYPE = 0 (customers are CV_TYPE = 0), added, changed and removed from the
 * app exactly as the POS writes them.
 *
 *   CV_ID        the account code the shop uses (entered by hand, so a code can
 *                be reused once a customer is deleted)
 *   CV_NAME      the customer name; it carries a UNIQUE index, so the same name
 *                cannot be saved twice
 *   CV_PHONE     first phone                    CV_FAX       second phone
 *   CV_EMAIL     e-mail                         CV_ADDRESS   address
 *   CV_CONTACT   the person to call             CV_NOTES     free notes
 *   CV_OPENDEBIT  opening balance the shop owes to the customer from last year
 *   CV_OPENCREDIT opening balance the shop paid in advance
 *   CV_KIND      Cash Or Credit: 0 = آجل, 1 = نقدى (every existing row is 0)
 *   WSID         the box; TRIG_CV_OFFLINESEQ builds CV_OFFLINESEQ from it
 *
 * The statement screen reads the same two balance columns, so whatever is typed
 * here as مدين / دائن is what the customer account starts from:
 *
 *   opening = CV_OPENCREDIT - CV_OPENDEBIT
 *   balance = opening + purchases - returns - payments
 */
public final class CustomerBook {

    /** A customer is CV_TYPE 0 in CUSTOMERS_VENDORS. */
    public static final int TYPE_CUSTOMER = 0;
    /** The box the POS books rows on; TRIG_CV_OFFLINESEQ pads it to 3 digits. */
    public static final int WORKSTATION = 1;
    /** CV_KIND: credit (آجل) is what every existing row holds, cash is نقدى. */
    public static final int KIND_CREDIT = 0;
    public static final int KIND_CASH = 1;

    /** Column widths, so a value is cut before Oracle rejects the whole row. */
    public static final int MAX_NAME = 100;
    public static final int MAX_PHONE = 50;
    public static final int MAX_EMAIL = 50;
    public static final int MAX_ADDRESS = 500;
    public static final int MAX_CONTACT = 50;
    public static final int MAX_NOTES = 1500;
    /** CV_OPENDEBIT / CV_OPENCREDIT are NUMBER(10,2). */
    public static final double MAX_AMOUNT = 99999999.99;

    /** {@link #remove} results. */
    public static final int REMOVE_OK = 1;
    public static final int REMOVE_MISSING = 0;
    public static final int REMOVE_IN_USE = -1;

    private static final int ORA_UNIQUE_VIOLATED = 1;
    /** Error code carried by the messages this class writes for the user. */
    private static final int OWN_MESSAGE = 20001;

    private CustomerBook() {
    }

    private static String schema() {
        return DbConfig.owner(DbConfig.active());
    }

    /** One customer with its opening balances and its live account balance. */
    public static final class Entry {
        public final int code;
        public final String name;
        public final String phone;
        public final String phone2;
        public final String email;
        public final String address;
        public final String contact;
        public final String notes;
        public final double debit;
        public final double credit;
        public final int kind;
        public final int movements;
        /** credit - debit + purchases - returns - payments. */
        public final double balance;

        Entry(int code, String name, String phone, String phone2, String email,
              String address, String contact, String notes, double debit,
              double credit, int kind, int movements, double balance) {
            this.code = code;
            this.name = clean(name);
            this.phone = clean(phone);
            this.phone2 = clean(phone2);
            this.email = clean(email);
            this.address = clean(address);
            this.contact = clean(contact);
            this.notes = clean(notes);
            this.debit = debit;
            this.credit = credit;
            this.kind = kind;
            this.movements = movements;
            this.balance = balance;
        }

        public boolean isCash() {
            return kind == KIND_CASH;
        }

        /** "آجل" / "نقدى". */
        public String kindLabel() {
            return isCash() ? "نقدى" : "آجل";
        }

        /** True when the term is the code, or part of the name, phone or e-mail. */
        public boolean matches(String term) {
            String wanted = term == null ? "" : term.trim().toLowerCase(Locale.US);
            if (wanted.length() == 0) {
                return true;
            }
            return String.valueOf(code).contains(wanted)
                    || name.toLowerCase(Locale.US).contains(wanted)
                    || phone.toLowerCase(Locale.US).contains(wanted)
                    || phone2.toLowerCase(Locale.US).contains(wanted)
                    || email.toLowerCase(Locale.US).contains(wanted)
                    || contact.toLowerCase(Locale.US).contains(wanted)
                    || address.toLowerCase(Locale.US).contains(wanted);
        }
    }

    /** Every customer of the active year, alphabetically by name. */
    public static List<Entry> list() throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT cv.CV_ID, cv.CV_NAME, cv.CV_PHONE, cv.CV_FAX, cv.CV_EMAIL,"
                            + " cv.CV_ADDRESS, cv.CV_CONTACT, cv.CV_NOTES,"
                            + " NVL(cv.CV_OPENDEBIT, 0) AS OD, NVL(cv.CV_OPENCREDIT, 0) AS OC,"
                            + " NVL(cv.CV_KIND, 0) AS KIND,"
                            + " NVL(t.MOVES, 0) AS MOVES,"
                            + " NVL(cv.CV_OPENCREDIT, 0) - NVL(cv.CV_OPENDEBIT, 0)"
                            + " + NVL(t.PUR, 0) - NVL(t.RET, 0) - NVL(t.PAY, 0) AS BALANCE"
                            + " FROM " + schema() + ".CUSTOMERS_VENDORS cv"
                            + " LEFT JOIN (SELECT CV_ID, COUNT(*) AS MOVES,"
                            + " SUM(CASE WHEN TRANS_TYPE = 2 THEN NVL(FINAL_NET, 0) ELSE 0 END) AS PUR,"
                            + " SUM(CASE WHEN TRANS_TYPE = 3 THEN NVL(FINAL_NET, 0) ELSE 0 END) AS RET,"
                            + " SUM(CASE WHEN TRANS_TYPE IN (4, 5) THEN"
                            + "           CASE WHEN NVL(FINAL_NET, 0) = 0"
                            + "                THEN NVL(TRANS_TOT_ITEMS, 0) ELSE NVL(FINAL_NET, 0) END"
                            + "           ELSE 0 END) AS PAY"
                            + " FROM " + schema() + ".TRANSACTIONS"
                            + " WHERE CV_TYPE = " + TYPE_CUSTOMER
                            + " AND TRANS_TYPE IN (2, 3, 4, 5)"
                            + " GROUP BY CV_ID) t ON t.CV_ID = cv.CV_ID"
                            + " WHERE cv.CV_TYPE = " + TYPE_CUSTOMER
                            + " ORDER BY cv.CV_NAME");
            try {
                ResultSet rs = statement.executeQuery();
                List<Entry> rows = new ArrayList<Entry>();
                try {
                    while (rs.next()) {
                        rows.add(read(rs));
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

    /** One customer by its code, or null when it no longer exists. */
    public static Entry get(int code) throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT cv.CV_ID, cv.CV_NAME, cv.CV_PHONE, cv.CV_FAX, cv.CV_EMAIL,"
                            + " cv.CV_ADDRESS, cv.CV_CONTACT, cv.CV_NOTES,"
                            + " NVL(cv.CV_OPENDEBIT, 0) AS OD, NVL(cv.CV_OPENCREDIT, 0) AS OC,"
                            + " NVL(cv.CV_KIND, 0) AS KIND,"
                            + " (SELECT COUNT(*) FROM " + schema() + ".TRANSACTIONS tr"
                            + "   WHERE tr.CV_ID = cv.CV_ID AND tr.CV_TYPE = " + TYPE_CUSTOMER
                            + "   AND tr.TRANS_TYPE IN (2, 3, 4, 5)) AS MOVES,"
                            + " NVL(cv.CV_OPENCREDIT, 0) - NVL(cv.CV_OPENDEBIT, 0)"
                            + " + NVL((SELECT SUM(NVL(tr.FINAL_NET, 0)) FROM " + schema() + ".TRANSACTIONS tr"
                            + "        WHERE tr.CV_ID = cv.CV_ID AND tr.CV_TYPE = " + TYPE_CUSTOMER
                            + "        AND tr.TRANS_TYPE = 2), 0)"
                            + " - NVL((SELECT SUM(NVL(tr.FINAL_NET, 0)) FROM " + schema() + ".TRANSACTIONS tr"
                            + "        WHERE tr.CV_ID = cv.CV_ID AND tr.CV_TYPE = " + TYPE_CUSTOMER
                            + "        AND tr.TRANS_TYPE = 3), 0)"
                            + " - NVL((SELECT SUM(CASE WHEN NVL(tr.FINAL_NET, 0) = 0"
                            + "                        THEN NVL(tr.TRANS_TOT_ITEMS, 0)"
                            + "                        ELSE NVL(tr.FINAL_NET, 0) END)"
                            + "        FROM " + schema() + ".TRANSACTIONS tr"
                            + "        WHERE tr.CV_ID = cv.CV_ID AND tr.CV_TYPE = " + TYPE_CUSTOMER
                            + "        AND tr.TRANS_TYPE IN (4, 5)), 0) AS BALANCE"
                            + " FROM " + schema() + ".CUSTOMERS_VENDORS cv"
                            + " WHERE cv.CV_ID = ? AND cv.CV_TYPE = " + TYPE_CUSTOMER);
            try {
                statement.setInt(1, code);
                ResultSet rs = statement.executeQuery();
                try {
                    return rs.next() ? read(rs) : null;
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

    private static Entry read(ResultSet rs) throws SQLException {
        return new Entry(rs.getInt("CV_ID"), rs.getString("CV_NAME"),
                rs.getString("CV_PHONE"), rs.getString("CV_FAX"),
                rs.getString("CV_EMAIL"), rs.getString("CV_ADDRESS"),
                rs.getString("CV_CONTACT"), rs.getString("CV_NOTES"),
                rs.getDouble("OD"), rs.getDouble("OC"), rs.getInt("KIND"),
                rs.getInt("MOVES"), rs.getDouble("BALANCE"));
    }

    /** The first free customer code, so the form can suggest one. */
    public static int nextCode() throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT NVL(MAX(CV_ID), 0) + 1 FROM " + schema() + ".CUSTOMERS_VENDORS"
                            + " WHERE CV_TYPE = " + TYPE_CUSTOMER);
            try {
                ResultSet rs = statement.executeQuery();
                try {
                    return rs.next() ? Math.max(1, rs.getInt(1)) : 1;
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

    /** How many account movements the customer has (0 while it is new). */
    public static int movements(int code) throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM " + schema() + ".TRANSACTIONS"
                            + " WHERE CV_ID = ? AND CV_TYPE = " + TYPE_CUSTOMER);
            try {
                statement.setInt(1, code);
                ResultSet rs = statement.executeQuery();
                try {
                    return rs.next() ? rs.getInt(1) : 0;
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

    /**
     * Inserts the customer and commits it.
     *
     * CV_OFFLINESEQ is written the way TRIG_CV_OFFLINESEQ builds it
     * (CV_TYPE || WSID padded to 3 || CV_ID padded to 8), so the row is valid
     * even in a year whose trigger is missing.
     *
     * @throws SQLException with an Arabic message when the code or the name is
     *                      already taken, or when Oracle refuses the row
     */
    public static void create(int code, String name, String phone, String phone2,
                              String email, String address, String notes,
                              double debit, double credit, int kind) throws Exception {
        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            checkCodeFree(connection, code);
            checkNameFree(connection, name);
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO " + schema() + ".CUSTOMERS_VENDORS ("
                            + "CV_ID, CV_NAME, CV_TYPE, CV_PHONE, CV_FAX, CV_EMAIL,"
                            + " CV_ADDRESS, CV_NOTES, CV_OPENDEBIT, CV_OPENCREDIT, CV_KIND,"
                            + " WSID, CV_OFFLINESEQ, CREATED_DATE)"
                            + " VALUES (?, ?, " + TYPE_CUSTOMER + ", ?, ?, ?, ?, ?, ?, ?, ?,"
                            + " " + WORKSTATION + ", ?, SYSDATE)");
            try {
                statement.setInt(1, code);
                statement.setString(2, cut(name, MAX_NAME));
                statement.setString(3, emptyToNull(cut(phone, MAX_PHONE)));
                statement.setString(4, emptyToNull(cut(phone2, MAX_PHONE)));
                statement.setString(5, emptyToNull(cut(email, MAX_EMAIL)));
                statement.setString(6, emptyToNull(cut(address, MAX_ADDRESS)));
                statement.setString(7, emptyToNull(cut(notes, MAX_NOTES)));
                statement.setDouble(8, money(debit));
                statement.setDouble(9, money(credit));
                statement.setInt(10, kind);
                statement.setString(11, offlineSeq(code));
                statement.executeUpdate();
                connection.commit();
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
     * Saves the edited values and commits them. The code and the box are left
     * alone, so the account keeps its movements and its offline key.
     *
     * @return true when the customer was found and updated
     */
    public static boolean update(int code, String name, String phone, String phone2,
                                 String email, String address, String notes,
                                 double debit, double credit, int kind) throws Exception {
        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            checkNameFree(connection, name, code);
            PreparedStatement statement = connection.prepareStatement(
                    "UPDATE " + schema() + ".CUSTOMERS_VENDORS SET"
                            + " CV_NAME = ?, CV_PHONE = ?, CV_FAX = ?, CV_EMAIL = ?,"
                            + " CV_ADDRESS = ?, CV_NOTES = ?, CV_OPENDEBIT = ?,"
                            + " CV_OPENCREDIT = ?, CV_KIND = ?"
                            + " WHERE CV_ID = ? AND CV_TYPE = " + TYPE_CUSTOMER);
            try {
                statement.setString(1, cut(name, MAX_NAME));
                statement.setString(2, emptyToNull(cut(phone, MAX_PHONE)));
                statement.setString(3, emptyToNull(cut(phone2, MAX_PHONE)));
                statement.setString(4, emptyToNull(cut(email, MAX_EMAIL)));
                statement.setString(5, emptyToNull(cut(address, MAX_ADDRESS)));
                statement.setString(6, emptyToNull(cut(notes, MAX_NOTES)));
                statement.setDouble(7, money(debit));
                statement.setDouble(8, money(credit));
                statement.setInt(9, kind);
                statement.setInt(10, code);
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
     * Removes the customer and commits it. A customer that already has account
     * movements is refused, so a statement can never lose its ledger.
     *
     * @return {@link #REMOVE_OK}, {@link #REMOVE_MISSING} or {@link #REMOVE_IN_USE}
     */
    public static int remove(int code) throws Exception {
        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            PreparedStatement used = connection.prepareStatement(
                    "SELECT COUNT(*) FROM " + schema() + ".TRANSACTIONS"
                            + " WHERE CV_ID = ? AND CV_TYPE = " + TYPE_CUSTOMER);
            try {
                used.setInt(1, code);
                ResultSet rs = used.executeQuery();
                try {
                    if (rs.next() && rs.getInt(1) > 0) {
                        return REMOVE_IN_USE;
                    }
                } finally {
                    rs.close();
                }
            } finally {
                used.close();
            }

            PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM " + schema() + ".CUSTOMERS_VENDORS"
                            + " WHERE CV_ID = ? AND CV_TYPE = " + TYPE_CUSTOMER);
            try {
                statement.setInt(1, code);
                int rows = statement.executeUpdate();
                connection.commit();
                return rows > 0 ? REMOVE_OK : REMOVE_MISSING;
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

    private static void checkCodeFree(Connection connection, int code) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM " + schema() + ".CUSTOMERS_VENDORS"
                        + " WHERE CV_ID = ? AND CV_TYPE = " + TYPE_CUSTOMER);
        try {
            statement.setInt(1, code);
            ResultSet rs = statement.executeQuery();
            try {
                if (rs.next() && rs.getInt(1) > 0) {
                    throw new SQLException("كود العميل " + code + " مستخدم بالفعل",
                            "72000", OWN_MESSAGE);
                }
            } finally {
                rs.close();
            }
        } finally {
            statement.close();
        }
    }

    private static void checkNameFree(Connection connection, String name) throws SQLException {
        checkNameFree(connection, name, 0);
    }

    /** The name index is unique across customers and customers alike. */
    private static void checkNameFree(Connection connection, String name, int exceptCode)
            throws SQLException {
        PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM " + schema() + ".CUSTOMERS_VENDORS"
                        + " WHERE UPPER(TRIM(CV_NAME)) = UPPER(TRIM(?))"
                        + " AND NOT (CV_ID = ? AND CV_TYPE = " + TYPE_CUSTOMER + ")");
        try {
            statement.setString(1, cut(name, MAX_NAME));
            statement.setInt(2, exceptCode);
            ResultSet rs = statement.executeQuery();
            try {
                if (rs.next() && rs.getInt(1) > 0) {
                    throw new SQLException("الاسم «" + name.trim()
                            + "» مستخدم بالفعل — اختر اسمًا آخر", "72000", OWN_MESSAGE);
                }
            } finally {
                rs.close();
            }
        } finally {
            statement.close();
        }
    }

    /** "0" + "001" + code padded to 8, exactly what TRIG_CV_OFFLINESEQ builds. */
    private static String offlineSeq(int code) {
        return String.valueOf(TYPE_CUSTOMER)
                + String.format(Locale.US, "%03d", WORKSTATION)
                + String.format(Locale.US, "%08d", code);
    }

    /** Two decimals, never negative and never past NUMBER(10,2). */
    public static double money(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0d) {
            return 0d;
        }
        double rounded = Math.rint(value * 100d) / 100d;
        return Math.min(MAX_AMOUNT, rounded);
    }

    /** Reads a typed amount: Arabic-Indic digits and both separators are accepted. */
    public static double parseMoney(String raw) {
        if (raw == null) {
            return 0d;
        }
        StringBuilder value = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch >= '\u0660' && ch <= '\u0669') {
                value.append((char) ('0' + (ch - '\u0660')));
            } else if (ch >= '\u06F0' && ch <= '\u06F9') {
                value.append((char) ('0' + (ch - '\u06F0')));
            } else if (ch == '\u066B' || ch == ',') {
                value.append('.');
            } else if (ch == '\u066C' || ch == ' ' || ch == '\u00A0' || ch == '\u200F') {
                // thousands separators and RTL marks carry no value
            } else {
                value.append(ch);
            }
        }
        try {
            double parsed = Double.parseDouble(value.toString());
            return Double.isNaN(parsed) || Double.isInfinite(parsed) ? 0d : parsed;
        } catch (NumberFormatException error) {
            return 0d;
        }
    }

    /** A readable reason for a failed save, including the two uniqueness rules. */
    public static String describe(Throwable error) {
        SQLException sql = error instanceof SQLException ? (SQLException) error : null;
        while (sql != null) {
            if (sql.getErrorCode() == OWN_MESSAGE) {
                // Our own message, already written for the user.
                return sql.getMessage();
            }
            if (sql.getErrorCode() == ORA_UNIQUE_VIOLATED) {
                return "الكود أو الاسم مستخدم بالفعل — غيّره ثم أعد الحفظ";
            }
            if (sql.getErrorCode() == 1400) {
                return "حقل مطلوب ناقص: الكود والاسم لا يمكن تركهما فارغين";
            }
            if (sql.getErrorCode() == 12899) {
                return "أحد الحقول أطول من المسموح في قاعدة البيانات";
            }
            sql = sql.getNextException();
        }
        return OracleSource.describeError(error);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static String cut(String value, int max) {
        String text = value == null ? "" : value.trim();
        return text.length() > max ? text.substring(0, max) : text;
    }

    private static String emptyToNull(String value) {
        return value == null || value.length() == 0 ? null : value;
    }

    private static Connection connect() throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");

        Properties props = new Properties();
        props.setProperty("user", DbConfig.user());
        props.setProperty("password", DbConfig.password());
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "CustomerBook");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }
}
