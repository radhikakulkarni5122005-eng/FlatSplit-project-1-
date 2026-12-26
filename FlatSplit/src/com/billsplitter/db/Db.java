package com.billsplitter.db;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.*;

/** Central place for JDBC connections and schema setup. Override with DB_URL / DB_USER / DB_PASS. */
public final class Db {
    private static final String URL  = env("DB_URL", "jdbc:mysql://127.0.0.1:3306/bill_splitter?createDatabaseIfNotExist=true");
    private static final String USER = env("DB_USER", "root");
    private static final String PASS = env("DB_PASS", "root");

    private Db() {}

    private static String env(String k, String def) {
        String v = System.getenv(k);
        return v == null || v.isBlank() ? def : v;
    }

    public static Connection get() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASS);
    }

    /** Creates tables if they do not exist (reads /schema.sql from the classpath). */
    public static void initSchema() throws Exception {
        try (InputStream in = Db.class.getResourceAsStream("/schema.sql")) {
            if (in == null) throw new IllegalStateException("schema.sql not found on classpath");
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            try (Connection c = get(); Statement st = c.createStatement()) {
                for (String stmt : sql.split(";")) {
                    if (!stmt.isBlank()) st.execute(stmt);
                }
            }
        }
    }

    /** Wipes all data (used by the demo). */
    public static void reset() throws SQLException {
        try (Connection c = get(); Statement st = c.createStatement()) {
            st.execute("SET FOREIGN_KEY_CHECKS=0");
            for (String t : new String[]{"settlement", "bill_share", "bill", "flatmate"})
                st.execute("DROP TABLE IF EXISTS " + t);
            st.execute("SET FOREIGN_KEY_CHECKS=1");
        }
    }
}
