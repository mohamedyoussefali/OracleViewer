package com.micropos.qviewer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Properties;

/**
 * A supplier's account statement, read the way the shop's own books read it:
 *
 *   opening   = CV_OPENCREDIT - CV_OPENDEBIT   (credit is what the shop owes)
 *   purchases = TRANS_TYPE 0  'مشتريات'         adds to the balance
 *   returns   = TRANS_TYPE 1  'مرتجع مشتريات'   takes from it
 *   payments  = TRANS_TYPE 5  'صرف نقدية'       takes from it
 *
 * Only rows of that supplier (CV_ID + CV_TYPE = 1) are counted, so a customer
 * that happens to share the CV_ID number never leaks into the statement.
 * Every movement carries the balance that follows it, so the list reads top
 * to bottom like a ledger.
 */
public final class SupplierStatement {

    /** The three movement types that touch a supplier account. */
    static final int PURCHASE = 0;
    static final int PURCHASE_RETURN = 1;
    static final int CASH_PAYMENT = 5;
    /** Not a stored type: the opening balance line the ledger starts with. */
    static final int OPENING = -1;

    /** One movement line on the statement. */
    public static final class Entry {
        public final int type;
        public final int documentNo;
        public final Date date;
        public final double amount;
        public final String notes;
        /** Balance after this movement. */
        public final double balance;
        /** CHQNO, or 0 when the movement carries no cheque. */
        public final int chequeNo;
        /** The date written on the cheque; null when there is none. */
        public final Date chequeDate;
        /** BANK_NAME of the cheque's bank; empty when there is none. */
        public final String bank;
        /** CHQORDERTO: the name written on the cheque. */
        public final String chequeOwner;
        /** TRANS_WSID of the row; with the type and number it finds the cheque's state. */
        public final int wsid;

        Entry(int type, int documentNo, Date date, double amount, String notes, double balance) {
            this(type, documentNo, date, amount, notes, balance, 0, null, "", "", 0);
        }

        Entry(int type, int documentNo, Date date, double amount, String notes, double balance,
              int chequeNo, Date chequeDate, String bank, String chequeOwner, int wsid) {
            this.wsid = wsid;
            this.type = type;
            this.documentNo = documentNo;
            this.date = date;
            this.amount = amount;
            this.notes = notes == null ? "" : notes.trim();
            this.balance = balance;
            this.chequeNo = chequeNo;
            this.chequeDate = chequeDate;
            this.bank = bank == null ? "" : bank.trim();
            this.chequeOwner = chequeOwner == null ? "" : chequeOwner.trim();
        }

        /** True when this payment was made by cheque. */
        public boolean hasCheque() {
            return chequeNo > 0 || chequeDate != null || bank.length() > 0;
        }

        /**
         * "شيك 123 — بنك مصر — استحقاق 12/01/2027 — الحالة: محصل".
         * The state is added only when the shop saved one on this phone.
         */
        public String chequeLine() {
            if (!hasCheque()) {
                return "";
            }
            StringBuilder text = new StringBuilder("شيك ");
            text.append(chequeNo > 0 ? String.valueOf(chequeNo) : "بدون رقم");
            if (bank.length() > 0) {
                text.append("  —  ").append(bank);
            }
            if (chequeDate != null) {
                text.append("  —  استحقاق ")
                        .append(new java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.US)
                                .format(chequeDate));
            }
            int state = ChequeState.of(wsid, type, documentNo);
            if (state != ChequeState.UNSET) {
                text.append("  —  الحالة: ").append(ChequeState.label(state));
            }
            return text.toString();
        }

        public boolean isPayment() {
            return type == CASH_PAYMENT;
        }

        public boolean isPurchase() {
            return type == PURCHASE;
        }

        public boolean isPurchaseReturn() {
            return type == PURCHASE_RETURN;
        }

        /** "مشتريات" / "مرتجع مشتريات" / "صرف نقدية" / "رصيد افتتاحي". */
        public String label() {
            if (type == OPENING) {
                return "رصيد افتتاحي";
            }
            if (isPayment()) {
                return "صرف نقدية";
            }
            if (isPurchaseReturn()) {
                return "مرتجع مشتريات";
            }
            return "مشتريات";
        }
    }

    /** The whole account of one supplier. */
    public static final class Statement {
        public final int code;
        public final String name;
        public final double opening;
        public final double purchases;
        public final double returns;
        public final double payments;
        public final List<Entry> entries;

        Statement(int code, String name, double opening, double purchases,
                  double returns, double payments, List<Entry> entries) {
            this.code = code;
            this.name = name;
            this.opening = opening;
            this.purchases = purchases;
            this.returns = returns;
            this.payments = payments;
            this.entries = entries;
        }

        /** What is still owed to the supplier; negative means paid in advance. */
        public double balance() {
            return opening + purchases - returns - payments;
        }
    }

    private SupplierStatement() {
    }

    private static String schema() {
        return DbConfig.owner(DbConfig.active());
    }

    public static Statement load(int supplierCode) throws Exception {
        Connection connection = connect();
        try {
            String name = "";
            double opening = 0d;

            PreparedStatement account = connection.prepareStatement(
                    "SELECT CV_NAME, NVL(CV_OPENDEBIT, 0) AS OD, NVL(CV_OPENCREDIT, 0) AS OC"
                            + " FROM " + schema() + ".CUSTOMERS_VENDORS"
                            + " WHERE CV_ID = ? AND CV_TYPE = 1");
            try {
                account.setInt(1, supplierCode);
                ResultSet rs = account.executeQuery();
                try {
                    if (rs.next()) {
                        name = rs.getString("CV_NAME");
                        opening = rs.getDouble("OC") - rs.getDouble("OD");
                    }
                } finally {
                    rs.close();
                }
            } finally {
                account.close();
            }

            PreparedStatement movements = connection.prepareStatement(
                    "SELECT t.TRANS_NO, t.TRANS_TYPE, t.TRANS_WSID, t.TRANS_DATE,"
                            + " NVL(t.FINAL_NET, 0) AS NET,"
                            + " NVL(t.TRANS_TOT_ITEMS, 0) AS TOT, t.TRANS_NOTES, t.CHQNO, t.CHQDATE,"
                            + " t.CHQORDERTO, NVL((SELECT MAX(b.BANK_NAME) FROM " + schema() + ".BANKS b"
                            + " WHERE b.BANK_ID = t.BANK_ID), '') AS BANK_NAME"
                            + " FROM " + schema() + ".TRANSACTIONS t"
                            + " WHERE t.CV_ID = ? AND t.CV_TYPE = 1 AND t.TRANS_TYPE IN (0, 1, 5)"
                            + " ORDER BY t.TRANS_DATE, t.TRANS_NO, t.TRANS_TYPE");

            List<Entry> entries = new ArrayList<Entry>();
            double purchases = 0d;
            double returns = 0d;
            double payments = 0d;
            double running = opening;
            try {
                movements.setInt(1, supplierCode);
                ResultSet rs = movements.executeQuery();
                try {
                    while (rs.next()) {
                        int type = rs.getInt("TRANS_TYPE");
                        double net = rs.getDouble("NET");
                        if (type == CASH_PAYMENT && Math.abs(net) < 0.005) {
                            net = rs.getDouble("TOT");
                        }
                        if (type == PURCHASE) {
                            purchases += net;
                            running += net;
                        } else if (type == PURCHASE_RETURN) {
                            returns += net;
                            running -= net;
                        } else {
                            payments += net;
                            running -= net;
                        }
                        int chequeNo = rs.getInt("CHQNO");
                        if (rs.wasNull() || chequeNo < 0) {
                            chequeNo = 0;
                        }
                        entries.add(new Entry(type, rs.getInt("TRANS_NO"),
                                rs.getTimestamp("TRANS_DATE"), net,
                                rs.getString("TRANS_NOTES"), running, chequeNo,
                                rs.getTimestamp("CHQDATE"), rs.getString("BANK_NAME"),
                                rs.getString("CHQORDERTO"), rs.getInt("TRANS_WSID")));
                    }
                } finally {
                    rs.close();
                }
            } finally {
                movements.close();
            }
            return new Statement(supplierCode, name, opening, purchases, returns, payments, entries);
        } finally {
            connection.close();
        }
    }

    private static Connection connect() throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");

        Properties props = new Properties();
        props.setProperty("user", DbConfig.user());
        props.setProperty("password", DbConfig.password());
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "SupplierStatement");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }
}
