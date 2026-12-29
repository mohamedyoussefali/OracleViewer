package com.micropos.qviewer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/**
 * "صندوق الكاشير": the cash movements of a cashier's box, read the way the
 * POS's own cashier report (CashierBox) reads them.
 *
 * The box is TRANS_WSID (the same "خزنة" the Treasury screen uses) and the
 * cashier is EMP_ID. Movement types in TRANSACTIONS:
 *
 *   2 مبيعات            sale            sales +, cash / visa +, discount = TOT - net
 *   3 مرتجع مبيعات      sales return    sales -, cash / visa - when cash was paid back
 *   4 وارد نقدية        customer cash receipt   incoming +
 *   5 صرف نقدية         supplier cash payment   spent +
 *   8 وارد نثريات       other income            incoming +
 *   9 صرف نثريات        other expense           spent +
 *
 * A row that carries a cheque (CHQNO > 0, CHQDATE, BANK_ID or CHQORDERTO) is
 * not cash, so it stays out of this report; cheques have their own screen.
 *
 * The amount of a movement is FINAL_NET, falling back to TRANS_NET_ITEMS and
 * then TRANS_TOT_ITEMS. The cash / visa split is read from CASH_PAYMENT and
 * VISA_PAYMENT when the POS wrote them. Older rows only carry PAYMENT (cash
 * tendered) and TRANS_VISA (1 = the whole invoice was paid by visa):
 *   sale   : cash = min(PAYMENT, net - visa), or the whole net when PAYMENT is empty
 *   return : cash refunded when REMAINDER < 0 (or PAYMENT > 0); otherwise the
 *            return is a credit note against the customer account.
 *
 * Totals:
 *   sales    = net sales after returns (cash + visa + credit)
 *   cash     = cash sales minus cash refunds
 *   visa     = visa sales minus visa refunds
 *   spent    = cash paid out (supplier payments + expenses)
 *   discount = discount given on sales and returns
 *   incoming = cash received (customer receipts + other income)
 *   netBox   = cash + incoming - spent
 */
public final class CashierBox {

    static final int SALE = 2;
    static final int SALE_RETURN = 3;
    static final int CASH_RECEIPT = 4;
    static final int CASH_PAYMENT = 5;
    static final int OTHER_IN = 8;
    static final int OTHER_OUT = 9;

    /** One selectable box (خزنة) or employee. id 0 on an employee means "all". */
    public static final class Option {
        public final int id;
        public final String label;

        Option(int id, String label) {
            this.id = id;
            this.label = label;
        }

        public String toString() {
            return label;
        }
    }

    /** One movement in the cashier's box. */
    public static final class Row {
        public final Date date;
        public final int documentNo;
        /** TRANS_TYPE as stored. */
        public final int type;
        /** Movement kind after the legacy type-5 rule. */
        public final int kind;
        public final String typeName;
        public final String notes;
        public final int employeeId;
        public final String employee;
        public final int wsid;
        /** Net sale value: + for a sale, - for a return. */
        public final double sales;
        /** Signed cash effect: + sale cash, - cash refund. */
        public final double cash;
        /** Signed visa effect: + visa sale, - visa refund. */
        public final double visa;
        /** The part of the sale left on the customer's account. */
        public final double credit;
        /** Discount on the sale / return, positive. */
        public final double discount;
        /** Cash paid out (supplier payment, expense), positive. */
        public final double spent;
        /** Cash taken in (customer receipt, other income), positive. */
        public final double incoming;

        Row(Date date, int documentNo, int type, int kind, String typeName, String notes,
            int employeeId, String employee, int wsid, double sales, double cash,
            double visa, double credit, double discount, double spent, double incoming) {
            this.date = date;
            this.documentNo = documentNo;
            this.type = type;
            this.kind = kind;
            this.typeName = typeName;
            this.notes = notes == null ? "" : notes.trim();
            this.employeeId = employeeId;
            this.employee = employee == null ? "" : employee.trim();
            this.wsid = wsid;
            this.sales = sales;
            this.cash = cash;
            this.visa = visa;
            this.credit = credit;
            this.discount = discount;
            this.spent = spent;
            this.incoming = incoming;
        }

        public boolean isSale() {
            return kind == SALE || kind == SALE_RETURN;
        }

        public boolean isReturn() {
            return kind == SALE_RETURN;
        }

        /** True for a miscellaneous income or expense row (نثريات). */
        public boolean isOther() {
            return kind == OTHER_IN || kind == OTHER_OUT;
        }

        /** "بيع" / "مرتجع" / "وارد" / "منصرف". */
        public String badgeLabel() {
            if (kind == SALE) {
                return credit > 0.005 && cash < 0.005 && visa < 0.005 ? "آجل" : "بيع";
            }
            if (kind == SALE_RETURN) {
                return "مرتجع";
            }
            if (kind == CASH_RECEIPT || kind == OTHER_IN) {
                return "وارد";
            }
            return "منصرف";
        }

        public String employeeLabel() {
            if (employee.length() > 0) {
                return employee;
            }
            return employeeId > 0 ? "موظف " + employeeId : "—";
        }
    }

    /** One day of movements with its own subtotal. */
    public static final class Day {
        public final Date date;
        public final List<Row> rows = new ArrayList<Row>();
        public double sales;
        public double cash;
        public double visa;
        public double credit;
        public double discount;
        public double spent;
        public double incoming;

        Day(Date date) {
            this.date = date;
        }

        public double netBox() {
            return cash + incoming - spent;
        }

        void add(Row row) {
            rows.add(row);
            sales += row.sales;
            cash += row.cash;
            visa += row.visa;
            credit += row.credit;
            discount += row.discount;
            spent += row.spent;
            incoming += row.incoming;
        }
    }

    /** The whole inquiry: filters, days, movements and the report totals. */
    public static final class Report {
        public final List<Day> days;
        public final List<Row> rows;
        public final int count;
        public final double sales;
        public final double cash;
        public final double visa;
        public final double credit;
        public final double discount;
        public final double spent;
        public final double incoming;
        public final double netBox;
        public final String fromDateLabel;
        public final String toDateLabel;
        public final String boxLabel;
        public final String employeeLabel;

        Report(List<Day> days, List<Row> rows, double discount, double spent,
               double incoming, String fromDateLabel, String toDateLabel,
               String boxLabel, String employeeLabel) {
            this.days = days;
            this.rows = rows;
            this.count = rows.size();
            double s = 0;
            double c = 0;
            double v = 0;
            for (Row row : rows) {
                s += row.sales;
                c += row.cash;
                v += row.visa;
            }
            this.sales = s;
            this.cash = c;
            this.visa = v;
            this.credit = s - c - v;
            this.discount = discount;
            this.spent = spent;
            this.incoming = incoming;
            this.netBox = c + incoming - spent;
            this.fromDateLabel = fromDateLabel;
            this.toDateLabel = toDateLabel;
            this.boxLabel = boxLabel;
            this.employeeLabel = employeeLabel;
        }
    }

    private CashierBox() {
    }

    private static String schema() {
        return DbConfig.owner(DbConfig.active());
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    private static double positive(double value) {
        return value > 0 ? value : 0d;
    }

    /** Every cash box that has at least one movement, lowest id first. */
    public static List<Option> boxes() throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT DISTINCT TRANS_WSID FROM " + schema() + ".TRANSACTIONS"
                            + " WHERE TRANS_WSID IS NOT NULL ORDER BY TRANS_WSID");
            try {
                ResultSet rs = statement.executeQuery();
                List<Option> rows = new ArrayList<Option>();
                try {
                    while (rs.next()) {
                        int id = rs.getInt(1);
                        rows.add(new Option(id, "خزنة " + id));
                    }
                } finally {
                    rs.close();
                }
                if (rows.isEmpty()) {
                    rows.add(new Option(1, "خزنة 1"));
                }
                return rows;
            } finally {
                statement.close();
            }
        } finally {
            connection.close();
        }
    }

    /** The employees of the shop, lowest id first. */
    public static List<Option> employees() throws Exception {
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT EMP_ID, EMP_NAME FROM " + schema() + ".EMPLOYEES"
                            + " ORDER BY EMP_ID");
            try {
                ResultSet rs = statement.executeQuery();
                List<Option> rows = new ArrayList<Option>();
                try {
                    while (rs.next()) {
                        int id = rs.getInt("EMP_ID");
                        String name = text(rs.getString("EMP_NAME"));
                        rows.add(new Option(id, name.length() > 0 ? name : "موظف " + id));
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

    /**
     * Reads one report. The dates are inclusive days, and the box and employee
     * ids are inclusive ranges (id 0 on an employee means "no bound").
     */
    public static Report load(Date from, Date to, Option fromBox, Option toBox,
                              Option fromEmployee, Option toEmployee) throws Exception {
        return load(from, to, fromBox, toBox, fromEmployee, toEmployee, "2, 3, 4, 5, 8, 9");
    }

    /**
     * Reads only the miscellaneous income and expense movements (نثريات):
     * type 8 (وارد نثريات) and type 9 (صرف نثريات), with the same filters and
     * the same amount rules as the cashier's box report.
     */
    public static Report loadSundry(Date from, Date to, Option fromBox, Option toBox,
                                    Option fromEmployee, Option toEmployee) throws Exception {
        return load(from, to, fromBox, toBox, fromEmployee, toEmployee, "8, 9");
    }

    private static Report load(Date from, Date to, Option fromBox, Option toBox,
                               Option fromEmployee, Option toEmployee, String types) throws Exception {
        Date start = startOfDay(from == null ? new Date() : from);
        Date end = startOfDay(to == null ? new Date() : to);
        if (start.after(end)) {
            Date swap = start;
            start = end;
            end = swap;
        }

        Option boxA = fromBox == null ? new Option(1, "خزنة 1") : fromBox;
        Option boxB = toBox == null ? boxA : toBox;
        int boxLow = Math.min(boxA.id, boxB.id);
        int boxHigh = Math.max(boxA.id, boxB.id);
        String boxLabel = "من خزنة " + boxLow + " إلى خزنة " + boxHigh;

        Option empA = fromEmployee == null ? new Option(0, "كل الموظفين") : fromEmployee;
        Option empB = toEmployee == null ? empA : toEmployee;
        int empLow = empA.id;
        int empHigh = empB.id;
        if (empLow > 0 && empHigh > 0 && empLow > empHigh) {
            int swap = empLow;
            empLow = empHigh;
            empHigh = swap;
            Option temp = empA;
            empA = empB;
            empB = temp;
        }
        String employeeLabel;
        if (empLow <= 0 && empHigh <= 0) {
            employeeLabel = "كل الموظفين";
        } else if (empLow <= 0) {
            employeeLabel = "حتى " + empB.label;
        } else if (empHigh <= 0) {
            employeeLabel = "من " + empA.label;
        } else {
            employeeLabel = "من " + empA.label + " إلى " + empB.label;
        }

        SimpleDateFormat dayFormat = new SimpleDateFormat("dd/MM/yyyy", Locale.US);
        String fromLabel = dayFormat.format(start);
        String toLabel = dayFormat.format(end);

        Connection connection = connect();
        try {
            String owner = schema();
            StringBuilder sql = new StringBuilder();
            sql.append("SELECT t.TRANS_NO, t.TRANS_TYPE, t.TRANS_NAME, t.TRANS_DATE, t.TRANS_WSID,")
                    .append(" t.TRANS_NOTES, t.CV_TYPE, NVL(t.EMP_ID, 0) AS EMP_ID,")
                    .append(" NVL(t.FINAL_NET, 0) AS FINAL_NET, NVL(t.TRANS_NET_ITEMS, 0) AS NET_ITEMS,")
                    .append(" NVL(t.TRANS_TOT_ITEMS, 0) AS TOT_ITEMS,")
                    .append(" t.PAYMENT, t.REMAINDER, t.CASH_PAYMENT, t.VISA_PAYMENT, t.TRANS_VISA,")
                    .append(" NVL((SELECT MAX(e.EMP_NAME) FROM ").append(owner).append(".EMPLOYEES e")
                    .append(" WHERE e.EMP_ID = t.EMP_ID), '') AS EMP_NAME")
                    .append(" FROM ").append(owner).append(".TRANSACTIONS t")
                    .append(" WHERE t.TRANS_TYPE IN (").append(types).append(")")
                    .append(" AND t.TRANS_DATE >= ? AND t.TRANS_DATE < ? + 1")
                    .append(" AND t.TRANS_WSID >= ? AND t.TRANS_WSID <= ?")
                    .append(" AND NOT (t.CHQDATE IS NOT NULL OR NVL(t.CHQNO, 0) > 0")
                    .append(" OR t.BANK_ID IS NOT NULL OR t.CHQORDERTO IS NOT NULL)");
            if (empLow > 0) {
                sql.append(" AND t.EMP_ID >= ?");
            }
            if (empHigh > 0) {
                sql.append(" AND t.EMP_ID <= ?");
            }
            sql.append(" ORDER BY TRUNC(t.TRANS_DATE), t.TRANS_DATE, t.TRANS_WSID,")
                    .append(" t.TRANS_NO, t.TRANS_TYPE");

            PreparedStatement query = connection.prepareStatement(sql.toString());
            try {
                int index = 1;
                query.setDate(index++, new java.sql.Date(start.getTime()));
                query.setDate(index++, new java.sql.Date(end.getTime()));
                query.setInt(index++, boxLow);
                query.setInt(index++, boxHigh);
                if (empLow > 0) {
                    query.setInt(index++, empLow);
                }
                if (empHigh > 0) {
                    query.setInt(index++, empHigh);
                }

                List<Day> days = new ArrayList<Day>();
                List<Row> rows = new ArrayList<Row>();
                Day current = null;
                double discount = 0;
                double spent = 0;
                double incoming = 0;

                ResultSet rs = query.executeQuery();
                try {
                    while (rs.next()) {
                        Row row = readRow(rs);
                        if (row == null) {
                            continue;
                        }
                        if (current == null || !sameDay(current.date, row.date)) {
                            current = new Day(startOfDay(row.date));
                            days.add(current);
                        }
                        current.add(row);
                        rows.add(row);
                        discount += row.discount;
                        spent += row.spent;
                        incoming += row.incoming;
                    }
                } finally {
                    rs.close();
                }
                return new Report(days, rows, discount, spent, incoming,
                        fromLabel, toLabel, boxLabel, employeeLabel);
            } finally {
                query.close();
            }
        } finally {
            connection.close();
        }
    }

    /** Works out one movement's effect on the box; null for a zero row. */
    private static Row readRow(ResultSet rs) throws SQLException {
        int type = rs.getInt("TRANS_TYPE");
        int documentNo = rs.getInt("TRANS_NO");
        int wsid = rs.getInt("TRANS_WSID");
        String name = text(rs.getString("TRANS_NAME"));
        String notes = text(rs.getString("TRANS_NOTES"));
        int cvType = rs.getInt("CV_TYPE");
        boolean hasCvType = !rs.wasNull();
        int empId = rs.getInt("EMP_ID");
        String empName = text(rs.getString("EMP_NAME"));
        Date date = rs.getTimestamp("TRANS_DATE");

        double finalNet = rs.getDouble("FINAL_NET");
        double netItems = rs.getDouble("NET_ITEMS");
        double tot = rs.getDouble("TOT_ITEMS");
        double net = Math.abs(finalNet) > 0.005 ? finalNet
                : (Math.abs(netItems) > 0.005 ? netItems : tot);
        double amount = Math.abs(net);
        if (amount < 0.005) {
            return null;
        }
        double totAbs = Math.abs(tot);

        double payment = rs.getDouble("PAYMENT");
        boolean hasPayment = !rs.wasNull();
        double remainder = rs.getDouble("REMAINDER");
        boolean hasRemainder = !rs.wasNull();
        double cashPayment = rs.getDouble("CASH_PAYMENT");
        boolean hasCashPayment = !rs.wasNull();
        double visaPayment = rs.getDouble("VISA_PAYMENT");
        boolean hasVisaPayment = !rs.wasNull();
        double transVisa = rs.getDouble("TRANS_VISA");
        boolean hasTransVisa = !rs.wasNull();

        // Older builds booked a customer receipt as type 5 with CV_TYPE 0.
        int kind = type;
        if (type == CASH_PAYMENT && hasCvType && cvType == 0) {
            kind = CASH_RECEIPT;
        } else if (type == CASH_RECEIPT && hasCvType && cvType == 1) {
            kind = CASH_PAYMENT;
        }

        double sales = 0;
        double cash = 0;
        double visa = 0;
        double credit = 0;
        double discount = 0;
        double spent = 0;
        double incoming = 0;

        if (kind == SALE || kind == SALE_RETURN) {
            boolean sale = kind == SALE;
            discount = Math.max(totAbs - amount, 0d);
            sales = sale ? amount : -amount;

            if (hasCashPayment || hasVisaPayment) {
                double cashPart = hasCashPayment ? positive(cashPayment) : 0d;
                double visaPart = hasVisaPayment ? positive(visaPayment) : 0d;
                if (!hasCashPayment && visaPart > 0) {
                    cashPart = positive(amount - visaPart);
                }
                cash = sale ? cashPart : -cashPart;
                visa = sale ? visaPart : -visaPart;
            } else {
                double visaPart = hasTransVisa ? visaOf(transVisa, amount) : 0d;
                if (sale) {
                    double rest = Math.max(amount - visaPart, 0d);
                    double cashPart = hasPayment ? Math.min(positive(payment), rest) : rest;
                    cash = cashPart;
                    visa = Math.min(visaPart, amount);
                } else {
                    double refund;
                    if (hasRemainder && remainder < 0) {
                        refund = Math.min(-remainder, amount);
                    } else if (hasPayment && payment > 0) {
                        refund = Math.min(payment, amount);
                    } else if (!hasRemainder && !hasPayment) {
                        refund = amount;
                    } else {
                        refund = 0d;
                    }
                    refund = positive(refund);
                    double paidVisa = Math.min(visaPart, refund);
                    cash = -(refund - paidVisa);
                    visa = -paidVisa;
                }
            }
            credit = sales - cash - visa;
        } else if (kind == CASH_RECEIPT || kind == OTHER_IN) {
            if (hasCashPayment) {
                incoming = Math.min(positive(cashPayment), amount);
            } else if (hasVisaPayment && visaPayment > 0) {
                incoming = positive(amount - Math.min(visaPayment, amount));
            } else {
                incoming = amount;
            }
        } else if (kind == CASH_PAYMENT || kind == OTHER_OUT) {
            if (hasCashPayment) {
                spent = Math.min(positive(cashPayment), amount);
            } else if (hasVisaPayment && visaPayment > 0) {
                spent = positive(amount - Math.min(visaPayment, amount));
            } else {
                spent = amount;
            }
        }

        return new Row(date, documentNo, type, kind, typeLabel(kind, name), notes,
                empId, empName, wsid, sales, cash, visa, credit, discount, spent, incoming);
    }

    /** TRANS_VISA: 1 means the whole invoice was paid by visa, above that it is the amount. */
    private static double visaOf(double transVisa, double amount) {
        if (transVisa <= 0) {
            return 0d;
        }
        if (transVisa <= 1.0001) {
            return amount;
        }
        return Math.min(transVisa, amount);
    }

    private static String typeLabel(int kind, String name) {
        if (name.length() > 0) {
            return name;
        }
        if (kind == SALE) {
            return "مبيعات";
        }
        if (kind == SALE_RETURN) {
            return "مرتجع مبيعات";
        }
        if (kind == CASH_RECEIPT) {
            return "وارد نقدية";
        }
        if (kind == CASH_PAYMENT) {
            return "صرف نقدية";
        }
        if (kind == OTHER_IN) {
            return "وارد نثريات";
        }
        if (kind == OTHER_OUT) {
            return "صرف نثريات";
        }
        return "حركة";
    }

    static Date startOfDay(Date value) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(value);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTime();
    }

    private static boolean sameDay(Date a, Date b) {
        Calendar first = Calendar.getInstance();
        first.setTime(a);
        Calendar second = Calendar.getInstance();
        second.setTime(b);
        return first.get(Calendar.YEAR) == second.get(Calendar.YEAR)
                && first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR);
    }

    private static Connection connect() throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");

        Properties props = new Properties();
        props.setProperty("user", DbConfig.user());
        props.setProperty("password", DbConfig.password());
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "CashierBox");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }

    /** A readable reason for a failed load. */
    public static String describe(Throwable error) {
        return OracleSource.describeError(error);
    }
}
