import java.sql.*;

/** Read-only: prints the customer/supplier id and name for every cheque row. */
public class ChequeParty {
    public static void main(String[] args) throws Exception {
        Class.forName("oracle.jdbc.OracleDriver");
        String url = "jdbc:oracle:thin:@192.168.8.101:1521:xe";
        Connection c = DriverManager.getConnection(url, "s2026", "s");
        try {
            Statement s = c.createStatement();
            ResultSet rs = s.executeQuery(
                    "SELECT t.TRANS_NO, t.TRANS_TYPE, t.CV_TYPE, t.CV_ID, t.CHQNO,"
                            + " NVL(t.FINAL_NET,0) NET, NVL(t.CHQORDERTO,' ') ORD,"
                            + " (SELECT MAX(c.CV_NAME) FROM S2026.CUSTOMERS_VENDORS c"
                            + " WHERE c.CV_ID = t.CV_ID AND c.CV_TYPE = t.CV_TYPE) PARTY"
                            + " FROM S2026.TRANSACTIONS t WHERE t.TRANS_TYPE IN (4,5,8,9)"
                            + " AND (t.CHQNO IS NOT NULL OR t.CHQDATE IS NOT NULL"
                            + " OR t.CHQORDERTO IS NOT NULL OR t.BANK_ID IS NOT NULL)"
                            + " ORDER BY t.TRANS_NO");
            while (rs.next()) {
                System.out.println("no=" + rs.getInt("TRANS_NO")
                        + " type=" + rs.getInt("TRANS_TYPE")
                        + " cvType=" + rs.getInt("CV_TYPE")
                        + " cvId=" + rs.getInt("CV_ID")
                        + " chq=" + rs.getInt("CHQNO")
                        + " net=" + rs.getDouble("NET")
                        + " ord=" + rs.getString("ORD").trim()
                        + " party=" + rs.getString("PARTY"));
            }
            rs.close();
            s.close();
        } finally {
            c.close();
        }
    }
}
