package com.micropos.qviewer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the fiscal-year schemas from Oracle, so a year created in the POS
 * program shows up in the app without any change: S2026, W2026, S2027, …
 *
 * A schema is listed when it owns at least three of the program's tables
 * (ITEMS, TRANSACTIONS, CUSTOMERS_VENDORS, COMPANY, SUPPLIERS), which keeps
 * system schemas out. The year is the four digits after the leading letter
 * ("S2026" -> 2026, "W2027" -> 2027); any other schema (like POS) is listed
 * with its own name and marked as not a fiscal year.
 */
public final class FiscalYears {

    /** Shared tables that identify a POS schema. */
    private static final String DISCOVERY_DBA =
            "SELECT t.OWNER AS OWNER, COUNT(*) AS C"
                    + " FROM DBA_TABLES t"
                    + " WHERE t.TABLE_NAME IN ('ITEMS','TRANSACTIONS','CUSTOMERS_VENDORS','COMPANY','SUPPLIERS')"
                    + " GROUP BY t.OWNER HAVING COUNT(*) >= 3"
                    + " ORDER BY t.OWNER DESC";

    /** Same listing for an account that only sees its own/ granted tables. */
    private static final String DISCOVERY_ALL =
            "SELECT t.OWNER AS OWNER, COUNT(*) AS C"
                    + " FROM ALL_TABLES t"
                    + " WHERE t.TABLE_NAME IN ('ITEMS','TRANSACTIONS','CUSTOMERS_VENDORS','COMPANY','SUPPLIERS')"
                    + " GROUP BY t.OWNER HAVING COUNT(*) >= 3"
                    + " ORDER BY t.OWNER DESC";

    private static final int ORA_TABLE_OR_VIEW_MISSING = 942;
    private static final Pattern YEAR = Pattern.compile("^([A-Z])(\\d{4})$");

    private FiscalYears() {
    }

    /** One selectable schema and what it holds. */
    public static final class Year {
        public final String schema;
        /** 2026, or 0 when the schema name carries no year (e.g. POS). */
        public final int year;
        /** The leading letter of S2026/W2027, empty for other schemas. */
        public final String prefix;
        /** -1 when the count could not be read. */
        public final int items;
        public final int transactions;

        Year(String schema, int items, int transactions) {
            this.schema = schema;
            Matcher match = YEAR.matcher(schema);
            if (match.matches()) {
                this.prefix = match.group(1);
                this.year = Integer.parseInt(match.group(2));
            } else {
                this.prefix = "";
                this.year = 0;
            }
            this.items = items;
            this.transactions = transactions;
        }

        public boolean legacy() {
            return year <= 0;
        }

        /** The big line on the card: the year, or the schema name when it has none. */
        public String title() {
            return legacy() ? schema : String.valueOf(year);
        }

        public String subtitle() {
            return legacy() ? "مخطط " + schema + " — ليس سنة مالية" : "مخطط " + schema;
        }
    }

    /** "2026" for S2026/W2026, otherwise the name itself. */
    public static String label(String schema) {
        String value = schema == null ? "" : schema.trim().toUpperCase(Locale.US);
        Matcher match = YEAR.matcher(value);
        return match.matches() ? match.group(2) : value;
    }

    /** Lists every fiscal-year schema, newest first, legacy schemas last. */
    public static List<Year> list() throws Exception {
        Class.forName("oracle.jdbc.driver.OracleDriver");
        Connection connection = connect();
        try {
            List<String> owners = owners(connection);
            List<Year> years = new ArrayList<Year>();
            for (String owner : owners) {
                years.add(new Year(owner, count(connection, owner, "ITEMS"),
                        count(connection, owner, "TRANSACTIONS")));
            }
            Collections.sort(years, new Comparator<Year>() {
                public int compare(Year left, Year right) {
                    if (left.year != right.year) {
                        return right.year - left.year;
                    }
                    return right.schema.compareTo(left.schema);
                }
            });
            return years;
        } finally {
            connection.close();
        }
    }

    private static List<String> owners(Connection connection) throws SQLException {
        try {
            return owners(connection, DISCOVERY_DBA);
        } catch (SQLException error) {
            if (error.getErrorCode() != ORA_TABLE_OR_VIEW_MISSING) {
                throw error;
            }
            return owners(connection, DISCOVERY_ALL);
        }
    }

    private static List<String> owners(Connection connection, String query) throws SQLException {
        List<String> owners = new ArrayList<String>();
        Statement statement = connection.createStatement();
        try {
            ResultSet rs = statement.executeQuery(query);
            try {
                while (rs.next()) {
                    owners.add(rs.getString("OWNER"));
                }
            } finally {
                rs.close();
            }
        } finally {
            statement.close();
        }
        return owners;
    }

    /** Row count of one table; -1 when the schema does not have it. */
    private static int count(Connection connection, String owner, String table) {
        String sql = "SELECT COUNT(*) AS C FROM " + DbConfig.owner(owner) + "." + table;
        try {
            Statement statement = connection.createStatement();
            try {
                ResultSet rs = statement.executeQuery(sql);
                try {
                    return rs.next() ? rs.getInt("C") : 0;
                } finally {
                    rs.close();
                }
            } finally {
                statement.close();
            }
        } catch (SQLException error) {
            return -1;
        }
    }

    private static Connection connect() throws Exception {
        Properties props = new Properties();
        props.setProperty("user", DbConfig.user());
        props.setProperty("password", DbConfig.password());
        props.setProperty("oracle.net.CONNECT_TIMEOUT", "15000");
        props.setProperty("oracle.jdbc.ReadTimeout", "30000");
        props.setProperty("v$session.program", "FiscalYears");

        DriverManager.setLoginTimeout(15);
        return DriverManager.getConnection(DbConfig.url(), props);
    }

    /** Arabic message for the year screen, matching the rest of the app. */
    public static String describeError(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().length() == 0) {
            message = error.getClass().getSimpleName();
        }
        String lower = message.toLowerCase(Locale.US);
        if (lower.contains("the network adapter could not establish the connection")
                || lower.contains("connection refused")
                || lower.contains("connect timed out")) {
            return "تعذر الوصول إلى السيرفر. تأكد من اتصال الواي فاي ثم أعد المحاولة.";
        }
        if (lower.contains("invalid username/password")) {
            return "بيانات الدخول إلى قاعدة البيانات غير صحيحة.";
        }
        return message;
    }
}
