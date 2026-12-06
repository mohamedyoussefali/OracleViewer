import java.sql.*;

/** Ad-hoc schema probe for CUSTOMERS_VENDORS. Not part of the app build. */
public class Probe {

    public static void main(String[] args) throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");
        java.util.Properties p = new java.util.Properties();
        p.setProperty("user", "s2026");
        p.setProperty("password", "s");
        Connection c = DriverManager.getConnection("jdbc:oracle:thin:@192.168.100.57:1521:xe", p);
        try {
            run(c, "columns", "SELECT COLUMN_NAME, DATA_TYPE, DATA_LENGTH, NULLABLE, DATA_DEFAULT"
                    + " FROM ALL_TAB_COLUMNS WHERE OWNER='S2026' AND TABLE_NAME='CUSTOMERS_VENDORS'"
                    + " ORDER BY COLUMN_ID");
            run(c, "constraints", "SELECT c.CONSTRAINT_NAME, c.CONSTRAINT_TYPE, cc.COLUMN_NAME, c.SEARCH_CONDITION"
                    + " FROM ALL_CONSTRAINTS c LEFT JOIN ALL_CONS_COLUMNS cc"
                    + " ON cc.OWNER=c.OWNER AND cc.CONSTRAINT_NAME=c.CONSTRAINT_NAME"
                    + " WHERE c.OWNER='S2026' AND c.TABLE_NAME='CUSTOMERS_VENDORS'"
                    + " ORDER BY c.CONSTRAINT_TYPE, c.CONSTRAINT_NAME, cc.POSITION");
            run(c, "triggers", "SELECT TRIGGER_NAME, TRIGGER_TYPE, TRIGGERING_EVENT, STATUS"
                    + " FROM ALL_TRIGGERS WHERE OWNER='S2026' AND TABLE_NAME='CUSTOMERS_VENDORS'");
            run(c, "cv_kind", "SELECT CV_TYPE, NVL(CV_KIND,-1) AS KIND, COUNT(*) AS N"
                    + " FROM S2026.CUSTOMERS_VENDORS GROUP BY CV_TYPE, NVL(CV_KIND,-1) ORDER BY CV_TYPE, KIND");
            run(c, "max_cv", "SELECT CV_TYPE, MAX(CV_ID) AS MAXID, COUNT(*) AS N FROM S2026.CUSTOMERS_VENDORS"
                    + " GROUP BY CV_TYPE");
            run(c, "sequences", "SELECT SEQUENCE_OWNER, SEQUENCE_NAME FROM ALL_SEQUENCES"
                    + " WHERE SEQUENCE_OWNER='S2026' ORDER BY SEQUENCE_NAME");
            run(c, "schemas", "SELECT USERNAME FROM ALL_USERS WHERE REGEXP_LIKE(USERNAME,'^[A-Z][0-9]{4}$') ORDER BY USERNAME");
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
