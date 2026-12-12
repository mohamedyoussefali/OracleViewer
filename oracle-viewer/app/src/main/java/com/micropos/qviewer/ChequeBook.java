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
 * Adds, changes and removes a cheque in the shop's Oracle schema, and reads the
 * banks it can be drawn on.
 *
 * A cheque is a TRANSACTIONS row, exactly the shape the shop's own software
 * writes: TRANS_TYPE 4 with CV_TYPE 0 for a cheque taken from a customer,
 * TRANS_TYPE 5 with CV_TYPE 1 for a cheque given to a supplier, the amount in
 * TRANS_TOT_ITEMS / TRANS_NET_ITEMS / FINAL_NET, and CHQNO, CHQDATE,
 * CHQORDERTO and BANK_ID for the cheque itself. Because the row is a normal
 * movement, the customer or supplier account gains or loses it at once and the
 * statement screens show it without any extra work.
 *
 * The shop writes -1 in CHQNO when the cheque has no number, so the same value
 * is stored here. The document number is counted per type and box and is
 * retried when another till takes it first, like {@link CustomerPayment}.
 * A posted document (POSTED = 'T') is refused by TRIG_LOCK_POSTED, so a posted
 * cheque cannot be edited or deleted; {@link #describe} says so in Arabic.
 */
public final class ChequeBook {

    /** TRANS_TYPE of a cheque received from a customer (CV_TYPE 0). */
    static final int TYPE_INCOMING = 4;
    /** TRANS_TYPE of a cheque given to a supplier (CV_TYPE 1). */
    static final int TYPE_OUTGOING = 5;

    private static final String NAME_INCOMING = "وارد حافظة شيكات";
    private static final String NAME_OUTGOING = "صرف حافظة شيكات";

    /** The box (workstation) this app books cheques on; all shop users share box 1. */
    public static final int WORKSTATION = 1;
    /** Preferred USERS.USER_ID; TRIG_LOCK_POSTED rejects a row without a real user. */
    private static final String PREFERRED_USER = "admin";

    public static final int MAX_NOTES = 200;
    public static final int MAX_OWNER = 100;
    public static final double MAX_AMOUNT = 99999999.99;
    public static final int MAX_NUMBER = 999999999;

    private static final int ORA_UNIQUE_VIOLATED = 1;
    private static final int ATTEMPTS = 3;

    private ChequeBook() {
    }

    private static String schema() {
        return DbConfig.owner(DbConfig.active());
    }

    /** The transaction type that carries a cheque of this direction. */
    static int typeOf(int direction) {
        return direction == Cheques.OUTGOING ? TYPE_OUTGOING : TYPE_INCOMING;
    }

    /** CV_TYPE of the account a cheque of this direction belongs to. */
    static int cvTypeOf(int direction) {
        return direction == Cheques.OUTGOING ? 1 : 0;
    }

    /** The type a transferred cheque is written with: the other side. */
    static int otherTypeOf(int type) {
        return type == TYPE_OUTGOING ? TYPE_INCOMING : TYPE_OUTGOING;
    }

    /** A bank a cheque can be drawn on: BANKS.BANK_ID and BANK_NAME. */
    public static final class Bank {
        public final int id;
        public final String name;

        Bank(int id, String name) {
            this.id = id;
            this.name = name == null ? "" : name.trim();
        }

        public String toString() {
            return name;
        }
    }

    /** One cheque row, as the edit form starts from. */
    public static final class Document {
        public final int direction;
        public final int type;
        public final int wsid;
        public final int documentNo;
        public final int cvType;
        public final int partyCode;
        public final String partyName;
        public final Date date;
        public final double amount;
        public final int number;
        public final Date dueDate;
        public final int bankId;
        public final String bank;
        public final String orderTo;
        public final String notes;
        public final int state;

        Document(int direction, int type, int wsid, int documentNo, int cvType,
                 int partyCode, String partyName, Date date, double amount, int number,
                 Date dueDate, int bankId, String bank, String orderTo, String notes,
                 int state) {
            this.direction = direction;
            this.type = type;
            this.wsid = wsid;
            this.documentNo = documentNo;
            this.cvType = cvType;
            this.partyCode = partyCode;
            this.partyName = partyName == null ? "" : partyName.trim();
            this.date = date;
            this.amount = amount;
            this.number = number;
            this.dueDate = dueDate;
            this.bankId = bankId;
            this.bank = bank == null ? "" : bank.trim();
            this.orderTo = orderTo == null ? "" : orderTo.trim();
            this.notes = notes == null ? "" : notes.trim();
            this.state = state;
        }
    }

    /** Every bank in the schema, alphabetically by name. */
    public static List<Bank> banks() throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT BANK_ID, BANK_NAME FROM " + schema() + ".BANKS ORDER BY BANK_NAME");
            try {
                ResultSet rs = statement.executeQuery();
                List<Bank> rows = new ArrayList<Bank>();
                try {
                    while (rs.next()) {
                        rows.add(new Bank(rs.getInt("BANK_ID"), rs.getString("BANK_NAME")));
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

    /** One cheque by its document key, or null when it no longer exists. */
    public static Document load(int wsid, int type, int documentNo) throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT t.TRANS_NO, t.TRANS_TYPE, t.TRANS_WSID, t.TRANS_DATE,"
                            + " NVL(t.FINAL_NET, 0) AS NET, NVL(t.TRANS_TOT_ITEMS, 0) AS TOT,"
                            + " t.TRANS_NOTES, t.CHQNO, t.CHQDATE, t.CHQORDERTO, t.CV_ID, t.CV_TYPE,"
                            + " NVL(t.BANK_ID, 0) AS BANK_ID,"
                            + " NVL((SELECT MAX(b.BANK_NAME) FROM " + schema() + ".BANKS b"
                            + " WHERE b.BANK_ID = t.BANK_ID), '') AS BANK_NAME,"
                            + " NVL((SELECT MAX(c.CV_NAME) FROM " + schema() + ".CUSTOMERS_VENDORS c"
                            + " WHERE c.CV_ID = t.CV_ID AND c.CV_TYPE = t.CV_TYPE), '') AS CV_NAME"
                            + " FROM " + schema() + ".TRANSACTIONS t"
                            + " WHERE t.TRANS_NO = ? AND t.TRANS_TYPE = ? AND t.TRANS_WSID = ?");
            try {
                statement.setInt(1, documentNo);
                statement.setInt(2, type);
                statement.setInt(3, wsid);
                ResultSet rs = statement.executeQuery();
                try {
                    if (!rs.next()) {
                        return null;
                    }
                    double amount = rs.getDouble("NET");
                    if (Math.abs(amount) < 0.005) {
                        amount = rs.getDouble("TOT");
                    }
                    int number = rs.getInt("CHQNO");
                    if (rs.wasNull() || number < 0) {
                        number = 0;
                    }
                    int cvType = rs.getInt("CV_TYPE");
                    if (rs.wasNull()) {
                        cvType = type == TYPE_OUTGOING ? 1 : 0;
                    }
                    int direction = cvType == 1 ? Cheques.OUTGOING : Cheques.INCOMING;
                    return new Document(direction, rs.getInt("TRANS_TYPE"),
                            rs.getInt("TRANS_WSID"), rs.getInt("TRANS_NO"), cvType,
                            rs.getInt("CV_ID"), rs.getString("CV_NAME"),
                            rs.getTimestamp("TRANS_DATE"), amount, number,
                            rs.getTimestamp("CHQDATE"), rs.getInt("BANK_ID"),
                            rs.getString("BANK_NAME"), rs.getString("CHQORDERTO"),
                            rs.getString("TRANS_NOTES"),
                            ChequeState.of(wsid, type, documentNo));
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
     * Inserts a new cheque and commits it.
     *
     * The document number is read and used inside the same transaction; if
     * another till takes the number first, the insert fails on the primary key
     * and is retried with the next free number.
     *
     * @return the document number that was saved
     */
    public static int save(int direction, int partyCode, Date date, double amount,
                           int number, Date dueDate, int bankId, String orderTo,
                           String notes) throws Exception {
        final int type = typeOf(direction);
        final String name = direction == Cheques.OUTGOING ? NAME_OUTGOING : NAME_INCOMING;
        final String note = cleanNotes(notes);
        final String owner = cleanOwner(orderTo);

        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            SQLException last = null;
            for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
                int documentNo = nextDocumentNo(connection, type);
                try {
                    insert(connection, documentNo, type, name, direction, partyCode,
                            date, amount, number, dueDate, bankId, owner, note);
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
     * Changes an existing cheque and commits it: date, party, amount, number,
     * due date, bank, the name written on it and the note. The document number,
     * its type and the row's user stay as they are, and the direction cannot
     * change, so the account keeps exactly one movement.
     *
     * @return true when the row was found and updated
     */
    public static boolean update(int wsid, int type, int documentNo, int partyCode,
                                 Date date, double amount, int number, Date dueDate,
                                 int bankId, String orderTo, String notes) throws Exception {
        final String note = cleanNotes(notes);
        final String owner = cleanOwner(orderTo);
        final int cvType = type == TYPE_OUTGOING ? 1 : 0;

        Connection connection = connect();
        try {
            connection.setAutoCommit(false);
            PreparedStatement statement = connection.prepareStatement(
                    "UPDATE " + schema() + ".TRANSACTIONS SET TRANS_DATE = TRUNC(?),"
                            + " TRANS_TOT_ITEMS = ?, TRANS_NET_ITEMS = ?, FINAL_NET = ?,"
                            + " CV_ID = ?, CV_TYPE = ?, TRANS_NOTES = ?, CHQNO = ?,"
                            + " CHQDATE = TRUNC(?), CHQORDERTO = ?, BANK_ID = ?"
                            + " WHERE TRANS_NO = ? AND TRANS_TYPE = ? AND TRANS_WSID = ?");
            try {
                statement.setDate(1, new java.sql.Date(date.getTime()));
                statement.setDouble(2, amount);
                statement.setDouble(3, amount);
                statement.setDouble(4, amount);
                statement.setInt(5, partyCode);
                statement.setInt(6, cvType);
                statement.setString(7, note);
                statement.setInt(8, number > 0 ? number : -1);
                if (dueDate == null) {
                    statement.setNull(9, java.sql.Types.DATE);
                } else {
                    statement.setDate(9, new java.sql.Date(dueDate.getTime()));
                }
                if (owner.length() == 0) {
                    statement.setNull(10, java.sql.Types.VARCHAR);
                } else {
                    statement.setString(10, owner);
                }
                if (bankId > 0) {
                    statement.setInt(11, bankId);
                } else {
                    statement.setNull(11, java.sql.Types.NUMERIC);
                }
                statement.setInt(12, documentNo);
                statement.setInt(13, type);
                statement.setInt(14, wsid);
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
     * Endorses a cheque on another party's account, so a cheque from a customer
     * can be given to a supplier and the other way round.
     *
     * The books need two movements for that and the app writes the second one:
     * the customer's paid us (the row that already exists), and the supplier was
     * paid with that same cheque (a row of type 5 on the supplier account). The
     * amount, the cheque number, its date, its bank and the name written on it
     * are copied, so both movements describe one cheque. Neither side is edited,
     * so no account loses or gains money twice.
     *
     * A cheque that is collected, returned or already transferred is refused:
     * paying a second account with it would be wrong.
     *
     * @return the document number of the movement written on the other account
     */
    public static int transfer(int wsid, int type, int documentNo, int partyCode) throws Exception {
        int state = ChequeState.of(wsid, type, documentNo);
        if (state == ChequeState.COLLECTED) {
            throw new SQLException("الشيك محصل — لا يمكن تحويله");
        }
        if (state == ChequeState.RETURNED) {
            throw new SQLException("الشيك مرتد — لا يمكن تحويله");
        }
        if (state == ChequeState.TRANSFERRED) {
            throw new SQLException("الشيك محوَّل بالفعل — ألغِ التحويل أولًا");
        }

        final int targetType = otherTypeOf(type);
        final int targetDirection = targetType == TYPE_OUTGOING ? Cheques.OUTGOING : Cheques.INCOMING;
        final String name = targetType == TYPE_OUTGOING ? NAME_OUTGOING : NAME_INCOMING;

        Connection connection = connect();
        try {
            connection.setAutoCommit(false);

            double amount;
            int number;
            Date date;
            Date due;
            int bankId;
            String owner;
            String partyName;
            PreparedStatement read = connection.prepareStatement(
                    "SELECT NVL(t.FINAL_NET, 0) AS NET, NVL(t.TRANS_TOT_ITEMS, 0) AS TOT,"
                            + " t.CHQNO, t.TRANS_DATE, t.CHQDATE, NVL(t.BANK_ID, 0) AS BANK_ID,"
                            + " t.CHQORDERTO,"
                            + " NVL((SELECT MAX(c.CV_NAME) FROM " + schema() + ".CUSTOMERS_VENDORS c"
                            + " WHERE c.CV_ID = t.CV_ID AND c.CV_TYPE = t.CV_TYPE), '') AS CV_NAME"
                            + " FROM " + schema() + ".TRANSACTIONS t"
                            + " WHERE t.TRANS_NO = ? AND t.TRANS_TYPE = ? AND t.TRANS_WSID = ?"
                            + " FOR UPDATE");
            try {
                read.setInt(1, documentNo);
                read.setInt(2, type);
                read.setInt(3, wsid);
                ResultSet rs = read.executeQuery();
                try {
                    if (!rs.next()) {
                        connection.rollback();
                        throw new SQLException("الشيك لم يعد موجودًا في القاعدة");
                    }
                    amount = rs.getDouble("NET");
                    if (Math.abs(amount) < 0.005) {
                        amount = rs.getDouble("TOT");
                    }
                    number = rs.getInt("CHQNO");
                    if (rs.wasNull() || number < 0) {
                        number = 0;
                    }
                    date = rs.getTimestamp("TRANS_DATE");
                    due = rs.getTimestamp("CHQDATE");
                    bankId = rs.getInt("BANK_ID");
                    owner = rs.getString("CHQORDERTO");
                    partyName = rs.getString("CV_NAME");
                } finally {
                    rs.close();
                }
            } finally {
                read.close();
            }

            if (amount <= 0.004) {
                connection.rollback();
                throw new SQLException("مبلغ الشيك صفر — لا يمكن تحويله");
            }

            String note = "تحويل شيك " + (type == TYPE_INCOMING ? "من عميل" : "من مورد")
                    + " «" + (partyName == null ? "" : partyName.trim()) + "»"
                    + " — مستند " + documentNo;
            final String transferNote = cleanNotes(note);
            final String transferOwner = cleanOwner(owner);
            final double amountToWrite = amount;
            final int numberToWrite = number;
            final Date dateToWrite = date;
            final Date dueToWrite = due;
            final int bankToWrite = bankId;

            SQLException last = null;
            for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
                int otherDocument = nextDocumentNo(connection, targetType);
                try {
                    insert(connection, otherDocument, targetType, name, targetDirection,
                            partyCode, dateToWrite, amountToWrite, numberToWrite, dueToWrite,
                            bankToWrite, transferOwner, transferNote);
                    connection.commit();

                    ChequeState.set(wsid, type, documentNo, ChequeState.TRANSFERRED);
                    ChequeState.set(WORKSTATION, targetType, otherDocument, ChequeState.TRANSFERRED);
                    ChequeLink.pair(wsid, type, documentNo, WORKSTATION, targetType, otherDocument);
                    return otherDocument;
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
     * Takes a transfer back: removes the movement written on the other account
     * and returns the cheque to "under collection".
     *
     * @return true when the other movement was found and removed
     */
    public static boolean cancelTransfer(int wsid, int type, int documentNo) throws Exception {
        int[] other = ChequeLink.of(wsid, type, documentNo);
        if (other == null) {
            return false;
        }
        boolean removed;
        if (ChequeLink.isShadow(wsid, type, documentNo)) {
            // Started from the movement the app wrote: remove it and free the cheque.
            removed = delete(wsid, type, documentNo);
            if (removed) {
                ChequeState.clear(wsid, type, documentNo);
                ChequeState.set(other[0], other[1], other[2], ChequeState.PENDING);
            }
        } else {
            removed = delete(other[0], other[1], other[2]);
            if (removed) {
                ChequeState.clear(other[0], other[1], other[2]);
                ChequeState.set(wsid, type, documentNo, ChequeState.PENDING);
            }
        }
        if (removed) {
            ChequeLink.clear(wsid, type, documentNo);
            ChequeLink.clear(other[0], other[1], other[2]);
        }
        return removed;
    }

    /**
     * Removes a cheque and commits it, so the customer or supplier account
     * loses that movement.
     *
     * @return true when the row was found and deleted
     */
    public static boolean delete(int wsid, int type, int documentNo) throws Exception {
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

    /** The note to store: trimmed, capped, and empty when the shop wrote none. */
    private static String cleanNotes(String notes) {
        String note = notes == null ? "" : notes.trim();
        return note.length() > MAX_NOTES ? note.substring(0, MAX_NOTES) : note;
    }

    /** CHQORDERTO: the name written on the cheque, capped at the column size. */
    static String cleanOwner(String orderTo) {
        String owner = orderTo == null ? "" : orderTo.trim();
        return owner.length() > MAX_OWNER ? owner.substring(0, MAX_OWNER) : owner;
    }

    /** The document number the next cheque of this type will get. */
    static int nextNumber(int type) throws Exception {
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
                        + " WHERE TRANS_TYPE = ? AND TRANS_WSID = ?");
        try {
            statement.setInt(1, type);
            statement.setInt(2, WORKSTATION);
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

    private static void insert(Connection connection, int documentNo, int type, String name,
                               int direction, int partyCode, Date date, double amount,
                               int number, Date dueDate, int bankId, String owner,
                               String note) throws SQLException {
        String sql = "INSERT INTO " + schema() + ".TRANSACTIONS ("
                + "TRANS_NO, TRANS_TYPE, TRANS_NAME, TRANS_DATE, TRANS_TOT_ITEMS,"
                + " TRANS_VISA, TRANS_WSID, TRANS_NOTES, CV_ID, TRANS_NET_ITEMS,"
                + " CV_TYPE, FINAL_NET, CHQNO, CHQDATE, CHQORDERTO, BANK_ID,"
                + " USER_NAME, CREATED_DATE)"
                + " VALUES (?, ?, ?, TRUNC(?), ?, 0, ?, ?, ?, ?, ?, ?, ?, TRUNC(?), ?, ?, ?, SYSDATE)";
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            statement.setInt(1, documentNo);
            statement.setInt(2, type);
            statement.setString(3, name);
            statement.setDate(4, new java.sql.Date(date.getTime()));
            statement.setDouble(5, amount);
            statement.setInt(6, WORKSTATION);
            statement.setString(7, note);
            statement.setInt(8, partyCode);
            statement.setDouble(9, amount);
            statement.setInt(10, cvTypeOf(direction));
            statement.setDouble(11, amount);
            statement.setInt(12, number > 0 ? number : -1);
            if (dueDate == null) {
                statement.setNull(13, java.sql.Types.DATE);
            } else {
                statement.setDate(13, new java.sql.Date(dueDate.getTime()));
            }
            if (owner.length() == 0) {
                statement.setNull(14, java.sql.Types.VARCHAR);
            } else {
                statement.setString(14, owner);
            }
            if (bankId > 0) {
                statement.setInt(15, bankId);
            } else {
                statement.setNull(15, java.sql.Types.NUMERIC);
            }
            statement.setString(16, shopUser(connection));
            statement.executeUpdate();
        } finally {
            statement.close();
        }
    }

    /**
     * The USER_ID the cheque is booked under: a user of this box, preferring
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

    /** A readable reason, including the POS's refusal of posted documents. */
    public static String describe(Throwable error) {
        if (error instanceof SQLException) {
            SQLException own = (SQLException) error;
            String message = own.getMessage();
            if (own.getErrorCode() == 0 && message != null && message.length() > 0) {
                return message;
            }
        }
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

    private static Connection connect() throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");

        Properties props = new Properties();
        props.setProperty("user", DbConfig.user());
        props.setProperty("password", DbConfig.password());
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "ChequeBook");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }
}
