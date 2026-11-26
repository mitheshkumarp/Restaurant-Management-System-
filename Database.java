import java.nio.file.*;
import java.sql.*;

public final class Database {
    private static final String URL = "jdbc:sqlite:restaurant.db";

    private Database() {}

    /** One connection per operation, so chef threads never share a connection. */
    public static Connection connect() throws SQLException {
        Connection c = DriverManager.getConnection(URL);
        try (Statement s = c.createStatement()) {
            s.execute("PRAGMA foreign_keys=ON");
            s.execute("PRAGMA busy_timeout=5000");
        }
        return c;
    }

    public static void init() throws Exception {
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute("PRAGMA journal_mode=WAL");
            runScript(s, "schema.sql");
            s.execute("CREATE TABLE IF NOT EXISTS app_flags (k TEXT PRIMARY KEY)");
            ensureColumn(s, "bills", "payment_method", "TEXT DEFAULT 'CASH'");
            ensureColumn(s, "bills", "tip", "REAL DEFAULT 0");
            ensureColumn(s, "bills", "fee", "REAL DEFAULT 0");
            seedOnce(s, "indian_chinese_menu", "menu_seed.sql");
        }
    }

    /** Adds a column to an older database file if it is missing. */
    private static void ensureColumn(Statement s, String table, String column, String definition) throws SQLException {
        try (ResultSet r = s.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (r.next()) {
                if (column.equalsIgnoreCase(r.getString("name"))) return;
            }
        }
        s.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
    }

    private static void runScript(Statement s, String file) throws Exception {
        for (String part : Files.readString(Path.of(file)).split(";")) {
            if (!part.isBlank()) s.execute(part);
        }
    }

    /** Runs a seed file only once, so dishes you delete later do not come back. */
    private static void seedOnce(Statement s, String flag, String file) throws Exception {
        if (!Files.exists(Path.of(file))) return;
        try (ResultSet r = s.executeQuery("SELECT 1 FROM app_flags WHERE k='" + flag + "'")) {
            if (r.next()) return;
        }
        runScript(s, file);
        s.execute("INSERT INTO app_flags(k) VALUES('" + flag + "')");
    }
}
