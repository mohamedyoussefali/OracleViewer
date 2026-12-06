import java.sql.*;

/** Prints the CUSTOMERS_VENDORS trigger body and a sample row. Not part of the app build. */
public class Probe2 {

    public static void main(String[] args) throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");
        java.util.Properties p = new java.util.Properties();
        p.setProperty("user", "s2026");
        p.setProperty("password", "s");
        Connection c = DriverManager.getConnection("jdbc:oracle:thin:@192.168.100.57:1521:xe", p);
        try {
            Statement s = c.createStatement();
            ResultSet rs = s.executeQuery("SELECT TRIGGER_NAME, TABLE_OWNER, TRIGGER_BODY"
                    + " FROM ALL_TRIGGERS WHERE OWNER='S2026' AND TRIGGER_NAME='TRIG_CV_OFFLINESEQ'");
            while (rs.next()) {
                System.out.println("---- " + rs.getString(1) + " on " + rs.getString(2));
                System.out.println(rs.getString(3));
            }
            rs.close();
            rs = s.executeQuery("SELECT COLUMN_NAME FROM ALL_TAB_COLUMNS"
                    + " WHERE OWNER='S2026' AND TABLE_NAME='CONTROLS' ORDER BY COLUMN_ID");
            System.out.println("\n==== CONTROLS columns ====");
            while (rs.next()) {
                System.out.print(rs.getString(1) + " ");
            }
            System.out.println();
            rs.close();
            s.close();
        } finally {
            c.close();
        }
    }
}
