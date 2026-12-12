package com.micropos.qviewer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * The cheque portfolio, read from the movements table the shop's own software
 * writes: a cheque is a TRANSACTIONS row of type 4 (customer receipt), 5
 * (supplier payment), 8 or 9 (sundry in/out) that carries a cheque number, a
 * cheque date, a cheque owner or a bank.
 *
 *   direction  CV_TYPE 0 = incoming (a customer's cheque), 1 = outgoing
 *              (a supplier's cheque). When CV_TYPE is empty, the type decides.
 *   party      the customer or supplier name from CUSTOMERS_VENDORS.
 *   bank       BANK_NAME from BANKS.
 *   status     worked out from CHQDATE: late, due within 7 days, or open.
 *
 * The shop writes -1 in CHQNO when the number is empty, so it is read as "no
 * number". The money is FINAL_NET, or TRANS_TOT_ITEMS when that is zero.
 */
public final class Cheques {

    /** A cheque received from a customer. */
    public static final int INCOMING = 0;
    /** A cheque given to a supplier. */
    public static final int OUTGOING = 1;

    /** Due date is today or later, more than a week away. */
    public static final int OPEN = 0;
    /** Due date is within the next 7 days. */
    public static final int SOON = 1;
    /** Due date has passed. */
    public static final int LATE = 2;
    /** No due date on the row. */
    public static final int NO_DATE = 3;

    private static final int SOON_DAYS = 7;

    /** One cheque on the portfolio. */
    public static final class Cheque {
        public final int direction;
        /** TRANS_TYPE of the row: 4 incoming, 5 outgoing. */
        public final int type;
        /** TRANS_WSID of the row; the document is number + type + box. */
        public final int wsid;
        public final int documentNo;
        /** CV_ID of the customer or supplier account. */
        public final int partyCode;
        /** CHQNO, or 0 when the shop left it empty. */
        public final int number;
        /** The movement date. */
        public final Date date;
        /** The date written on the cheque; null when the row has none. */
        public final Date dueDate;
        public final double amount;
        public final String party;
        public final String bank;
        public final String orderTo;
        public final String notes;
        public final int status;
        /** The state the shop tracks: under collection, collected, returned or transferred. */
        public final int state;

        Cheque(int direction, int type, int wsid, int documentNo, int partyCode,
               int number, Date date, Date dueDate, double amount, String party,
               String bank, String orderTo, String notes, int status, int state) {
            this.direction = direction;
            this.type = type;
            this.wsid = wsid;
            this.documentNo = documentNo;
            this.partyCode = partyCode;
            this.number = number;
            this.date = date;
            this.dueDate = dueDate;
            this.amount = amount;
            this.party = text(party);
            this.bank = text(bank);
            this.orderTo = text(orderTo);
            this.notes = text(notes);
            this.status = status;
            this.state = state;
        }

        public boolean isIncoming() {
            return direction == INCOMING;
        }

        public String directionLabel() {
            return isIncoming() ? "وارد" : "صادر";
        }

        /** "تحت التحصيل" / "محصل" / "مرتد" / "محول" / "غير محددة". */
        public String stateLabel() {
            return ChequeState.label(state);
        }

        /** The due-date label: how close the cheque is to its date. */
        public String statusLabel() {
            if (status == LATE) {
                return "متأخر";
            }
            if (status == SOON) {
                return "خلال 7 أيام";
            }
            if (status == NO_DATE) {
                return "بدون تاريخ";
            }
            return "ساري";
        }

        public String numberLabel() {
            return number > 0 ? String.valueOf(number) : "بدون رقم";
        }

        /** True when the cheque is still waiting to be collected or paid. */
        public boolean isLate() {
            return status == LATE;
        }

        /** "وارد من العميل" / "صادر إلى المورد". */
        public String partyCaption() {
            return isIncoming() ? "من العميل" : "إلى المورد";
        }

        public boolean matches(String term) {
            if (term == null || term.length() == 0) {
                return true;
            }
            String needle = term.trim().toLowerCase(Locale.US);
            return numberLabel().toLowerCase(Locale.US).contains(needle)
                    || party.toLowerCase(Locale.US).contains(needle)
                    || bank.toLowerCase(Locale.US).contains(needle)
                    || orderTo.toLowerCase(Locale.US).contains(needle)
                    || notes.toLowerCase(Locale.US).contains(needle)
                    || directionLabel().contains(needle)
                    || statusLabel().contains(needle)
                    || stateLabel().contains(needle)
                    || String.valueOf(documentNo).contains(needle)
                    || Item.money(amount).contains(needle)
                    || (dueDate != null && dayOf(dueDate).contains(needle));
        }
    }

    /** Every cheque of the open fiscal year, with its totals. */
    public static final class Portfolio {
        public final List<Cheque> cheques;
        public final double incoming;
        public final double outgoing;
        public final double late;

        Portfolio(List<Cheque> cheques, double incoming, double outgoing, double late) {
            this.cheques = cheques;
            this.incoming = incoming;
            this.outgoing = outgoing;
            this.late = late;
        }

        public int countIncoming() {
            int count = 0;
            for (Cheque cheque : cheques) {
                if (cheque.isIncoming()) {
                    count++;
                }
            }
            return count;
        }

        public int countOutgoing() {
            return cheques.size() - countIncoming();
        }

        public int countLate() {
            int count = 0;
            for (Cheque cheque : cheques) {
                if (cheque.status == LATE) {
                    count++;
                }
            }
            return count;
        }
    }

    private Cheques() {
    }

    private static String schema() {
        return DbConfig.owner(DbConfig.active());
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    private static String dayOf(Date date) {
        return new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(date);
    }

    /** Works out the status of a cheque from the date written on it. */
    static int statusOf(Date due) {
        if (due == null) {
            return NO_DATE;
        }
        Calendar today = Calendar.getInstance();
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);

        Calendar dueDay = Calendar.getInstance();
        dueDay.setTime(due);
        dueDay.set(Calendar.HOUR_OF_DAY, 0);
        dueDay.set(Calendar.MINUTE, 0);
        dueDay.set(Calendar.SECOND, 0);
        dueDay.set(Calendar.MILLISECOND, 0);

        if (dueDay.before(today)) {
            return LATE;
        }
        long days = (dueDay.getTimeInMillis() - today.getTimeInMillis()) / 86400000L;
        return days <= SOON_DAYS ? SOON : OPEN;
    }

    public static Portfolio load() throws Exception {
        Connection connection = connect();
        try {
            String owner = schema();
            PreparedStatement query = connection.prepareStatement(
                    "SELECT t.TRANS_NO, t.TRANS_TYPE, t.TRANS_WSID, t.TRANS_DATE, t.CV_TYPE,"
                            + " NVL(t.CV_ID, 0) AS CV_ID,"
                            + " t.CHQNO, t.CHQDATE, t.CHQORDERTO, t.TRANS_NOTES,"
                            + " NVL(t.FINAL_NET, 0) AS NET, NVL(t.TRANS_TOT_ITEMS, 0) AS TOT,"
                            + " NVL((SELECT MAX(c.CV_NAME) FROM " + owner + ".CUSTOMERS_VENDORS c"
                            + " WHERE c.CV_ID = t.CV_ID AND c.CV_TYPE = t.CV_TYPE), '') AS CV_NAME,"
                            + " NVL((SELECT MAX(b.BANK_NAME) FROM " + owner + ".BANKS b"
                            + " WHERE b.BANK_ID = t.BANK_ID), '') AS BANK_NAME"
                            + " FROM " + owner + ".TRANSACTIONS t"
                            + " WHERE t.TRANS_TYPE IN (4, 5, 8, 9)"
                            + " AND (t.CHQNO IS NOT NULL OR t.CHQDATE IS NOT NULL"
                            + " OR t.CHQORDERTO IS NOT NULL OR t.BANK_ID IS NOT NULL)"
                            + " ORDER BY NVL(t.CHQDATE, t.TRANS_DATE), t.TRANS_NO");

            List<Cheque> rows = new ArrayList<Cheque>();
            double incoming = 0d;
            double outgoing = 0d;
            double late = 0d;
            try {
                ResultSet rs = query.executeQuery();
                try {
                    while (rs.next()) {
                        int type = rs.getInt("TRANS_TYPE");
                        int cvType = rs.getInt("CV_TYPE");
                        boolean hasCvType = !rs.wasNull();
                        int direction = hasCvType
                                ? (cvType == 1 ? OUTGOING : INCOMING)
                                : (type == 5 || type == 9 ? OUTGOING : INCOMING);

                        double amount = rs.getDouble("NET");
                        if (Math.abs(amount) < 0.005) {
                            amount = rs.getDouble("TOT");
                        }
                        int number = rs.getInt("CHQNO");
                        if (rs.wasNull() || number < 0) {
                            number = 0;
                        }
                        Date due = rs.getTimestamp("CHQDATE");
                        int status = statusOf(due);
                        int documentNo = rs.getInt("TRANS_NO");
                        int wsid = rs.getInt("TRANS_WSID");
                        Cheque cheque = new Cheque(direction, type, wsid, documentNo,
                                rs.getInt("CV_ID"), number, rs.getTimestamp("TRANS_DATE"),
                                due, amount, rs.getString("CV_NAME"),
                                rs.getString("BANK_NAME"), rs.getString("CHQORDERTO"),
                                rs.getString("TRANS_NOTES"), status,
                                ChequeState.of(wsid, type, documentNo));
                        rows.add(cheque);
                        if (direction == INCOMING) {
                            incoming += amount;
                        } else {
                            outgoing += amount;
                        }
                        if (status == LATE) {
                            late += amount;
                        }
                    }
                } finally {
                    rs.close();
                }
            } finally {
                query.close();
            }
            return new Portfolio(rows, incoming, outgoing, late);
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
        props.setProperty("v$session.program", "Cheques");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }
}
