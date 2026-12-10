import java.sql.*;

/** Runs the 2.25 cheque queries against the server of the new connection file. */
public class ChequeProbe {

    static final String HOST = "192.168.8.101";
    static final String OWNER = "S2026";

    public static void main(String[] args) throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");
        java.util.Properties p = new java.util.Properties();
        p.setProperty("user", "s2026");
        p.setProperty("password", "s");
        p.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        Connection c = DriverManager.getConnection("jdbc:oracle:thin:@" + HOST + ":1521:xe", p);
        try {
            run(c, "version", "SELECT BANNER FROM V$VERSION WHERE ROWNUM = 1");
            run(c, "cheques", "SELECT t.TRANS_NO, t.TRANS_TYPE, t.TRANS_DATE, t.CV_TYPE,"
                    + " t.CHQNO, t.CHQDATE, t.CHQORDERTO,"
                    + " NVL(t.FINAL_NET, 0) AS NET, NVL(t.TRANS_TOT_ITEMS, 0) AS TOT,"
                    + " NVL((SELECT MAX(c.CV_NAME) FROM " + OWNER + ".CUSTOMERS_VENDORS c"
                    + " WHERE c.CV_ID = t.CV_ID AND c.CV_TYPE = t.CV_TYPE), '') AS CV_NAME,"
                    + " NVL((SELECT MAX(b.BANK_NAME) FROM " + OWNER + ".BANKS b"
                    + " WHERE b.BANK_ID = t.BANK_ID), '') AS BANK_NAME"
                    + " FROM " + OWNER + ".TRANSACTIONS t"
                    + " WHERE t.TRANS_TYPE IN (4, 5, 8, 9)"
                    + " AND (t.CHQNO IS NOT NULL OR t.CHQDATE IS NOT NULL"
                    + " OR t.CHQORDERTO IS NOT NULL OR t.BANK_ID IS NOT NULL)"
                    + " ORDER BY NVL(t.CHQDATE, t.TRANS_DATE), t.TRANS_NO");
            run(c, "customer_statement_cheque_columns",
                    "SELECT t.TRANS_NO, t.CHQNO, t.CHQDATE, t.CHQORDERTO, b.BANK_NAME"
                    + " FROM " + OWNER + ".TRANSACTIONS t"
                    + " LEFT JOIN " + OWNER + ".BANKS b ON b.BANK_ID = t.BANK_ID"
                    + " WHERE t.CV_TYPE = 0 AND t.CV_ID IS NOT NULL AND ROWNUM <= 5");
            run(c, "supplier_statement_cheque_columns",
                    "SELECT t.TRANS_NO, t.CHQNO, t.CHQDATE, t.CHQORDERTO, b.BANK_NAME"
                    + " FROM " + OWNER + ".TRANSACTIONS t"
                    + " LEFT JOIN " + OWNER + ".BANKS b ON b.BANK_ID = t.BANK_ID"
                    + " WHERE t.CV_TYPE = 1 AND t.CV_ID IS NOT NULL AND ROWNUM <= 5");
            run(c, "banks", "SELECT BANK_ID, BANK_NAME FROM " + OWNER + ".BANKS ORDER BY BANK_ID");
        } finally {
            c.close();
        }
    }

    private static void run(Connection c, String label, String sql) throws SQLException {
        System.out.println("\n==== " + label + " ====");
        Statement s = c.createStatement();
        try {
            ResultSet rs = s.executeQuery(sql);
            try {
                ResultSetMetaData m = rs.getMetaData();
                int n = m.getColumnCount();
                while (rs.next()) {
                    StringBuilder line = new StringBuilder();
                    for (int i = 1; i <= n; i++) {
                        if (i > 1) {
                            line.append(" | ");
                        }
                        String v = rs.getString(i);
                        line.append(v == null ? "" : v.replaceAll("\\s+", " ").trim());
                    }
                    System.out.println(line);
                }
            } finally {
                rs.close();
            }
        } finally {
            s.close();
        }
    }
}
