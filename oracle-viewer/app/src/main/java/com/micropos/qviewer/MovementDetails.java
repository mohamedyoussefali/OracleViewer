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
 * Read-only loader for one TRANSACTIONS row and its lines, used by the
 * "بيانات الحركة" screen that opens from a movement notification.
 *
 * A movement is identified by its primary key: TRANS_NO + TRANS_TYPE +
 * TRANS_WSID. The amount follows the same rule as the rest of the app:
 * FINAL_NET, then TRANS_NET_ITEMS, then TRANS_TOT_ITEMS.
 */
public final class MovementDetails {

    /** One line of TRANSACTION_DETAILS with the item name. */
    public static final class Line {
        public final String code;
        public final String itemName;
        public final double qty;
        public final double unitPrice;
        public final double total;

        Line(String code, String itemName, double qty, double unitPrice, double total) {
            this.code = code == null ? "" : code.trim();
            this.itemName = itemName == null ? "" : itemName.trim();
            this.qty = qty;
            this.unitPrice = unitPrice;
            this.total = total;
        }

        public String label() {
            return itemName.length() > 0 ? itemName : ("صنف " + code);
        }
    }

    /** One saved movement with everything the details screen shows. */
    public static final class Movement {
        public final int documentNo;
        public final int type;
        public final int wsid;
        public final String owner;
        public final String typeName;
        public final Date date;
        public final double amount;
        public final double cash;
        public final double visa;
        public final double total;
        public final double net;
        public final String notes;
        public final String employee;
        public final String party;
        public final boolean posted;
        public final List<Line> lines;

        Movement(int documentNo, int type, int wsid, String owner, String typeName, Date date,
                 double amount, double cash, double visa, double total, double net,
                 String notes, String employee, String party, boolean posted, List<Line> lines) {
            this.documentNo = documentNo;
            this.type = type;
            this.wsid = wsid;
            this.owner = owner;
            this.typeName = typeName == null ? "" : typeName.trim();
            this.date = date;
            this.amount = amount;
            this.cash = cash;
            this.visa = visa;
            this.total = total;
            this.net = net;
            this.notes = notes == null ? "" : notes.trim();
            this.employee = employee == null ? "" : employee.trim();
            this.party = party == null ? "" : party.trim();
            this.posted = posted;
            this.lines = lines;
        }
    }

    private MovementDetails() {
    }

    /** The movement name: what the POS stored, or the known type label. */
    public static String typeLabel(int type, String stored) {
        if (stored != null && stored.trim().length() > 0) {
            return stored.trim();
        }
        switch (type) {
            case 0: return "مشتريات";
            case 1: return "مرتجع مشتريات";
            case 2: return "مبيعات";
            case 3: return "مرتجع مبيعات";
            case 4: return "وارد نقدية";
            case 5: return "صرف نقدية";
            case 8: return "وارد نثريات";
            case 9: return "صرف نثريات";
            default: return "حركة رقم " + type;
        }
    }

    public static Movement load(String ownerSchema, int type, int documentNo, int wsid)
            throws Exception {
        String owner = DbConfig.owner(ownerSchema);
        Connection connection = connect();
        try {
            PreparedStatement statement = connection.prepareStatement(
                    "SELECT t.TRANS_NO, t.TRANS_TYPE, t.TRANS_WSID, t.TRANS_NAME, t.TRANS_DATE,"
                            + " t.TRANS_NOTES, t.POSTED,"
                            + " NVL(t.FINAL_NET, 0) AS FINAL_NET,"
                            + " NVL(t.TRANS_NET_ITEMS, 0) AS NET_ITEMS,"
                            + " NVL(t.TRANS_TOT_ITEMS, 0) AS TOT_ITEMS,"
                            + " NVL(t.CASH_PAYMENT, 0) AS CASH_PAYMENT,"
                            + " NVL(t.VISA_PAYMENT, 0) AS VISA_PAYMENT,"
                            + " NVL((SELECT MAX(e.EMP_NAME) FROM " + owner + ".EMPLOYEES e"
                            + " WHERE e.EMP_ID = t.EMP_ID), ' ') AS EMP_NAME,"
                            + " NVL((SELECT MAX(cv.CV_NAME) FROM " + owner + ".CUSTOMERS_VENDORS cv"
                            + " WHERE cv.CV_ID = t.CV_ID AND cv.CV_TYPE = t.CV_TYPE), ' ') AS CV_NAME"
                            + " FROM " + owner + ".TRANSACTIONS t"
                            + " WHERE t.TRANS_NO = ? AND t.TRANS_TYPE = ? AND t.TRANS_WSID = ?");
            try {
                statement.setInt(1, documentNo);
                statement.setInt(2, type);
                statement.setInt(3, wsid);
                ResultSet rs = statement.executeQuery();
                Movement found = null;
                try {
                    if (rs.next()) {
                        double finalNet = rs.getDouble("FINAL_NET");
                        double netItems = rs.getDouble("NET_ITEMS");
                        double total = rs.getDouble("TOT_ITEMS");
                        double net = Math.abs(finalNet) > 0.005 ? finalNet
                                : (Math.abs(netItems) > 0.005 ? netItems : total);
                        double amount = Math.abs(net);
                        List<Line> lines = readLines(connection, owner, type, documentNo, wsid);
                        found = new Movement(documentNo, type, wsid, owner,
                                typeLabel(type, rs.getString("TRANS_NAME")),
                                rs.getTimestamp("TRANS_DATE"), amount,
                                rs.getDouble("CASH_PAYMENT"), rs.getDouble("VISA_PAYMENT"),
                                total, net, rs.getString("TRANS_NOTES"),
                                rs.getString("EMP_NAME"), rs.getString("CV_NAME"),
                                "T".equalsIgnoreCase(trim(rs.getString("POSTED"))), lines);
                    }
                } finally {
                    rs.close();
                }
                return found;
            } finally {
                statement.close();
            }
        } finally {
            connection.close();
        }
    }

    private static List<Line> readLines(Connection connection, String owner, int type,
                                        int documentNo, int wsid) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(
                "SELECT d.ITEM_ID, NVL(d.QTYIN_PUR, 0) AS QTYIN_PUR,"
                        + " NVL(d.QTYOUT_SAL, 0) AS QTYOUT_SAL,"
                        + " NVL(d.QTYIN_RSAL, 0) AS QTYIN_RSAL,"
                        + " NVL(d.QTYOUT_RPUR, 0) AS QTYOUT_RPUR,"
                        + " NVL(d.QTYIN, 0) AS QTYIN, NVL(d.QTYOUT, 0) AS QTYOUT,"
                        + " NVL(d.TRA_DET_UNIT_PRICE, 0) AS UNIT_PRICE,"
                        + " NVL(d.TRA_DET_TOTALITEM, 0) AS TOTAL_ITEM,"
                        + " NVL((SELECT MAX(i.ITEM_NAME) FROM " + owner + ".ITEMS i"
                        + " WHERE i.ITEM_ID = d.ITEM_ID), ' ') AS ITEM_NAME"
                        + " FROM " + owner + ".TRANSACTION_DETAILS d"
                        + " WHERE d.TRANS_NO = ? AND d.TRANS_TYPE = ? AND d.TRA_DET_WSID = ?"
                        + " ORDER BY d.TRA_DET_ID");
        try {
            statement.setInt(1, documentNo);
            statement.setInt(2, type);
            statement.setInt(3, wsid);
            ResultSet rs = statement.executeQuery();
            List<Line> lines = new ArrayList<Line>();
            try {
                while (rs.next() && lines.size() < 300) {
                    double qtyInPur = rs.getDouble("QTYIN_PUR");
                    double qtyOutSal = rs.getDouble("QTYOUT_SAL");
                    double qtyInRsal = rs.getDouble("QTYIN_RSAL");
                    double qtyOutRpur = rs.getDouble("QTYOUT_RPUR");
                    double qtyIn = rs.getDouble("QTYIN");
                    double qtyOut = rs.getDouble("QTYOUT");
                    double qty = quantityFor(type, qtyInPur, qtyOutSal, qtyInRsal,
                            qtyOutRpur, qtyIn, qtyOut);
                    lines.add(new Line(rs.getString("ITEM_ID"), rs.getString("ITEM_NAME"),
                            qty, rs.getDouble("UNIT_PRICE"), rs.getDouble("TOTAL_ITEM")));
                }
            } finally {
                rs.close();
            }
            return lines;
        } finally {
            statement.close();
        }
    }

    /** The quantity column that belongs to the movement type, else the first filled one. */
    private static double quantityFor(int type, double qtyInPur, double qtyOutSal,
                                      double qtyInRsal, double qtyOutRpur,
                                      double qtyIn, double qtyOut) {
        double[] order;
        if (type == 2) {
            order = new double[]{qtyOutSal, qtyInPur, qtyInRsal, qtyOutRpur, qtyIn, qtyOut};
        } else if (type == 3) {
            order = new double[]{qtyInRsal, qtyOutSal, qtyInPur, qtyOutRpur, qtyIn, qtyOut};
        } else if (type == 0) {
            order = new double[]{qtyInPur, qtyOutSal, qtyInRsal, qtyOutRpur, qtyIn, qtyOut};
        } else if (type == 1) {
            order = new double[]{qtyOutRpur, qtyInPur, qtyOutSal, qtyInRsal, qtyOut, qtyIn};
        } else {
            order = new double[]{qtyIn, qtyOut, qtyInPur, qtyOutSal, qtyInRsal, qtyOutRpur};
        }
        for (double value : order) {
            if (Math.abs(value) > 0.0001) {
                return Math.abs(value);
            }
        }
        return 0d;
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static Connection connect() throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");

        Properties props = new Properties();
        props.setProperty("user", DbConfig.user());
        props.setProperty("password", DbConfig.password());
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "MovementDetails");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }
}
