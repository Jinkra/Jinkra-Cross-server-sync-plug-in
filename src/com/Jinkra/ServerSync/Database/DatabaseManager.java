package com.Jinkra.ServerSync.Database;

import com.Jinkra.ServerSync.ServerSync;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

/**
 * 数据库读写。
 *
 * 每名玩家一行，lock_session 表示哪一次进服正在使用这份数据。只有持有锁的会话能写入，
 * 所以两个子服不会互相覆盖。时间一律取数据库时间，各子服时钟不一致也没有影响。
 *
 * 除 openConnection 外，所有方法只在 SyncManager 的数据库线程上调用。
 */
public class DatabaseManager {

    /** 锁超过这个秒数没有续期，视为原子服已崩溃，可以接管 */
    public static final int LOCK_TIMEOUT_SECONDS = 30;

    private static final String TABLE = "serversync_players";

    private final String url;
    private final Properties properties = new Properties();
    private final boolean sqlite;
    private final String now;
    private Connection connection;

    /** 拿到锁后读出的玩家数据，data 为 null 表示数据库里还没有这名玩家的数据 */
    public static final class Row {
        public final byte[] data;
        public final String restoreId;

        Row(byte[] data, String restoreId) {
            this.data = data;
            this.restoreId = restoreId;
        }
    }

    public DatabaseManager(ServerSync plugin) throws Exception {
        FileConfiguration config = plugin.getConfig();
        String type = config.getString("database.type", "sqlite").toLowerCase();
        switch (type) {
            case "sqlite":
                sqlite = true;
                File file = new File(config.getString("database.file", "serversync.db"));
                if (!file.isAbsolute()) {
                    file = new File(plugin.getDataFolder(), file.getPath());
                }
                file.getAbsoluteFile().getParentFile().mkdirs();
                loadDriver("org.sqlite.JDBC");
                url = "jdbc:sqlite:" + file.getAbsolutePath();
                now = "CAST(strftime('%s','now') AS INTEGER)";
                break;
            case "mysql":
            case "mariadb":
                sqlite = false;
                loadDriver("com.mysql.cj.jdbc.Driver", "com.mysql.jdbc.Driver");
                String options = config.getString("database.options", "useSSL=false");
                url = "jdbc:mysql://" + config.getString("database.host", "localhost") + ":"
                        + config.getInt("database.port", 3306) + "/" + config.getString("database.name", "serversync")
                        + (options.isEmpty() ? "" : "?" + options);
                properties.setProperty("user", config.getString("database.user", "root"));
                properties.setProperty("password", config.getString("database.password", ""));
                properties.setProperty("characterEncoding", "utf8");
                properties.setProperty("connectTimeout", "5000");
                properties.setProperty("socketTimeout", "15000");
                now = "UNIX_TIMESTAMP()";
                break;
            default:
                throw new IllegalArgumentException("不支持的数据库类型 " + type + "，请填 mysql 或 sqlite");
        }
        connection = openConnection();
        createTable();
    }

    private static void loadDriver(String... names) throws ClassNotFoundException {
        for (String name : names) {
            try {
                Class.forName(name);
                return;
            } catch (ClassNotFoundException ignored) {
                // 继续尝试旧版驱动的类名
            }
        }
        throw new ClassNotFoundException("服务端没有自带数据库驱动 " + names[0]);
    }

    /** 新开一个连接，用完由调用方关闭。备份和恢复用它，避免拖慢锁的续期。 */
    public Connection openConnection() throws SQLException {
        Connection opened = DriverManager.getConnection(url, properties);
        if (sqlite) {
            try (Statement statement = opened.createStatement()) {
                statement.execute("PRAGMA busy_timeout=5000");
                statement.execute("PRAGMA journal_mode=WAL");
            }
        }
        return opened;
    }

    private void createTable() throws SQLException {
        String blob = sqlite ? "BLOB" : "LONGBLOB";
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS " + TABLE + " ("
                    + "uuid CHAR(36) NOT NULL PRIMARY KEY,"
                    + "name VARCHAR(64) NOT NULL,"
                    + "data " + blob + ","
                    + "restore_id CHAR(36),"
                    + "restore_data " + blob + ","
                    + "lock_session CHAR(36),"
                    + "lock_server VARCHAR(128),"
                    + "lock_time BIGINT NOT NULL DEFAULT 0,"
                    + "updated_at BIGINT NOT NULL DEFAULT 0"
                    + (sqlite ? ")" : ") DEFAULT CHARSET=utf8mb4"));
        }
    }

    private Connection connection() throws SQLException {
        if (connection == null || connection.isClosed() || !connection.isValid(3)) {
            close();
            connection = openConnection();
        }
        return connection;
    }

    /** 尝试取得玩家数据的锁。返回 null 表示另一个会话正在使用。 */
    public Row acquire(UUID uuid, String name, String session, String server) throws SQLException {
        Connection c = connection();
        try (PreparedStatement update = c.prepareStatement("UPDATE " + TABLE
                + " SET lock_session=?, lock_server=?, lock_time=" + now + ", name=?"
                + " WHERE uuid=? AND (lock_session IS NULL OR lock_session=? OR lock_time < " + now + " - " + LOCK_TIMEOUT_SECONDS + ")")) {
            update.setString(1, session);
            update.setString(2, server);
            update.setString(3, name);
            update.setString(4, uuid.toString());
            update.setString(5, session);
            if (update.executeUpdate() == 0) {
                if (exists(c, uuid)) {
                    return null;
                }
                try (PreparedStatement insert = c.prepareStatement("INSERT INTO " + TABLE
                        + " (uuid, name, lock_session, lock_server, lock_time) VALUES (?,?,?,?," + now + ")")) {
                    insert.setString(1, uuid.toString());
                    insert.setString(2, name);
                    insert.setString(3, session);
                    insert.setString(4, server);
                    insert.executeUpdate();
                } catch (SQLException e) {
                    if (exists(c, uuid)) {
                        return null; // 另一个子服抢先插入
                    }
                    throw e;
                }
                return new Row(null, null);
            }
        }
        try (PreparedStatement select = c.prepareStatement("SELECT data, restore_id, restore_data FROM " + TABLE + " WHERE uuid=?")) {
            select.setString(1, uuid.toString());
            try (ResultSet rs = select.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("玩家数据行在读取时消失: " + uuid);
                }
                String restoreId = rs.getString(2);
                return new Row(restoreId == null ? rs.getBytes(1) : rs.getBytes(3), restoreId);
            }
        }
    }

    private boolean exists(Connection c, UUID uuid) throws SQLException {
        try (PreparedStatement select = c.prepareStatement("SELECT 1 FROM " + TABLE + " WHERE uuid=?")) {
            select.setString(1, uuid.toString());
            try (ResultSet rs = select.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** 当前持有锁的子服名。 */
    public String lockHolder(UUID uuid) throws SQLException {
        try (PreparedStatement select = connection().prepareStatement("SELECT lock_server FROM " + TABLE + " WHERE uuid=?")) {
            select.setString(1, uuid.toString());
            try (ResultSet rs = select.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /**
     * 写入玩家数据，只有仍持有锁时才会成功。
     *
     * @param restoreId 已经应用到玩家身上的恢复编号，写入时一并清除，防止重复恢复
     * @return false 表示锁已被其他会话接管，没有写入
     */
    public boolean save(UUID uuid, String session, byte[] data, String restoreId, boolean release) throws SQLException {
        String sql = "UPDATE " + TABLE + " SET data=?, updated_at=" + now + ", lock_time=" + now
                + ", restore_data=CASE WHEN restore_id=? THEN NULL ELSE restore_data END"
                + ", restore_id=CASE WHEN restore_id=? THEN NULL ELSE restore_id END"
                + (release ? ", lock_session=NULL, lock_server=NULL" : "")
                + " WHERE uuid=? AND lock_session=?";
        try (PreparedStatement update = connection().prepareStatement(sql)) {
            String applied = restoreId == null ? "" : restoreId;
            update.setBytes(1, data);
            update.setString(2, applied);
            update.setString(3, applied);
            update.setString(4, uuid.toString());
            update.setString(5, session);
            return update.executeUpdate() > 0;
        }
    }

    /** 放弃锁，不改动数据。 */
    public void release(UUID uuid, String session) throws SQLException {
        try (PreparedStatement update = connection().prepareStatement("UPDATE " + TABLE
                + " SET lock_session=NULL, lock_server=NULL WHERE uuid=? AND lock_session=?")) {
            update.setString(1, uuid.toString());
            update.setString(2, session);
            update.executeUpdate();
        }
    }

    /** 续期锁，返回 false 表示锁已经不属于这个会话。 */
    public boolean touch(UUID uuid, String session) throws SQLException {
        try (PreparedStatement update = connection().prepareStatement("UPDATE " + TABLE
                + " SET lock_time=" + now + " WHERE uuid=? AND lock_session=?")) {
            update.setString(1, uuid.toString());
            update.setString(2, session);
            return update.executeUpdate() > 0;
        }
    }

    /** 在线玩家等待恢复的编号，键为会话编号。 */
    public Map<String, String> pendingRestores() throws SQLException {
        Map<String, String> result = new HashMap<>();
        try (Statement statement = connection().createStatement();
             ResultSet rs = statement.executeQuery("SELECT lock_session, restore_id FROM " + TABLE
                     + " WHERE restore_id IS NOT NULL AND lock_session IS NOT NULL")) {
            while (rs.next()) {
                result.put(rs.getString(1), rs.getString(2));
            }
        }
        return result;
    }

    public byte[] restoreData(UUID uuid, String restoreId) throws SQLException {
        try (PreparedStatement select = connection().prepareStatement("SELECT restore_data FROM " + TABLE + " WHERE uuid=? AND restore_id=?")) {
            select.setString(1, uuid.toString());
            select.setString(2, restoreId);
            try (ResultSet rs = select.executeQuery()) {
                return rs.next() ? rs.getBytes(1) : null;
            }
        }
    }

    public interface RowConsumer {
        void accept(UUID uuid, String name, byte[] data) throws Exception;
    }

    /** 逐行读出全部玩家数据，包含还没生效的恢复。 */
    public void readAll(Connection c, RowConsumer consumer) throws Exception {
        try (Statement statement = c.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
            statement.setFetchSize(sqlite ? 100 : Integer.MIN_VALUE); // MySQL 的逐行读取方式
            try (ResultSet rs = statement.executeQuery("SELECT uuid, name, COALESCE(restore_data, data) FROM " + TABLE)) {
                while (rs.next()) {
                    byte[] data = rs.getBytes(3);
                    if (data != null) {
                        consumer.accept(UUID.fromString(rs.getString(1)), rs.getString(2), data);
                    }
                }
            }
        }
    }

    /** 登记一次恢复。在线玩家几秒内生效，离线玩家下次进服时生效。 */
    public void queueRestore(Connection c, UUID uuid, String name, byte[] data, String restoreId) throws SQLException {
        try (PreparedStatement update = c.prepareStatement("UPDATE " + TABLE + " SET restore_data=?, restore_id=? WHERE uuid=?")) {
            update.setBytes(1, data);
            update.setString(2, restoreId);
            update.setString(3, uuid.toString());
            if (update.executeUpdate() > 0) {
                return;
            }
        }
        try (PreparedStatement insert = c.prepareStatement("INSERT INTO " + TABLE + " (uuid, name, restore_data, restore_id) VALUES (?,?,?,?)")) {
            insert.setString(1, uuid.toString());
            insert.setString(2, name);
            insert.setBytes(3, data);
            insert.setString(4, restoreId);
            insert.executeUpdate();
        }
    }

    public boolean isSqlite() {
        return sqlite;
    }

    public String describe() {
        return sqlite ? "SQLite" : "MySQL";
    }

    public void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
                // 连接已经失效
            }
            connection = null;
        }
    }
}
