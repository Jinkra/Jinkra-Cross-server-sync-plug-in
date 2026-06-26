package com.Jinkra.ServerSync.Database;

import org.bukkit.plugin.java.JavaPlugin;
import java.io.*;
import java.sql.*;
import java.util.*;

/**
 * 数据库管理器 - 支持 MySQL, SQLite, MongoDB
 */
public class DatabaseManager {

    private JavaPlugin plugin;
    private Connection connection;
    private String dbType;
    private String dbHost;
    private int dbPort;
    private String dbName;
    private String dbUser;
    private String dbPass;

    public DatabaseManager(JavaPlugin plugin) throws Exception {
        this.plugin = plugin;
        loadConfig();
        initializeDatabase();
    }

    private void loadConfig() {
        dbType = plugin.getConfig().getString("database.type", "SQLite");
        dbHost = plugin.getConfig().getString("database.host", "localhost");
        dbPort = plugin.getConfig().getInt("database.port", 3306);
        dbName = plugin.getConfig().getString("database.name", "serversync");
        dbUser = plugin.getConfig().getString("database.user", "root");
        dbPass = plugin.getConfig().getString("database.password", "");
    }

    private void initializeDatabase() throws Exception {
        plugin.getLogger().info("正在连接到 " + dbType + " 数据库...");

        switch (dbType.toLowerCase()) {
            case "mysql":
                initMySQL();
                break;
            case "sqlite":
                initSQLite();
                break;
            case "mongodb":
                initMongoDB();
                break;
            default:
                throw new Exception("未知的数据库类型: " + dbType);
        }

        createTables();
        plugin.getLogger().info("数据库初始化成功!");
    }

    private void initMySQL() throws Exception {
        try {
            Class.forName("com.mysql.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            Class.forName("com.mysql.cj.jdbc.Driver");
        }

        String url = String.format("jdbc:mysql://%s:%d/%s?useSSL=false&serverTimezone=UTC",
                dbHost, dbPort, dbName);
        connection = DriverManager.getConnection(url, dbUser, dbPass);
        plugin.getLogger().info("MySQL 连接成功!");
    }

    private void initSQLite() throws Exception {
        Class.forName("org.sqlite.JDBC");

        File dbFile = new File(plugin.getDataFolder(), dbName + ".db");
        if (!dbFile.exists()) {
            dbFile.getParentFile().mkdirs();
            dbFile.createNewFile();
        }

        String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        connection = DriverManager.getConnection(url);
        plugin.getLogger().info("SQLite 连接成功!");
    }

    private void initMongoDB() throws Exception {
        plugin.getLogger().info("MongoDB 支持需要额外的驱动库");
        plugin.getLogger().warning("请添加 mongodb-driver 到 lib 目录");
    }

    private void createTables() throws SQLException {
        if (connection == null) return;

        String[] tables = {
            // 玩家数据表
            "CREATE TABLE IF NOT EXISTS player_data (" +
            "uuid VARCHAR(36) PRIMARY KEY," +
            "name VARCHAR(16)," +
            "money DOUBLE DEFAULT 0," +
            "points INT DEFAULT 0," +
            "last_server VARCHAR(255)," +
            "last_login BIGINT," +
            "data JSON," +
            "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
            "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP" +
            ");",

            // 备份记录表
            "CREATE TABLE IF NOT EXISTS backup_records (" +
            "id INT PRIMARY KEY AUTO_INCREMENT," +
            "backup_time BIGLONG," +
            "backup_type VARCHAR(50)," +
            "file_path VARCHAR(500)," +
            "size LONG," +
            "description TEXT," +
            "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
            ");",

            // 跨服日志表
            "CREATE TABLE IF NOT EXISTS sync_logs (" +
            "id INT PRIMARY KEY AUTO_INCREMENT," +
            "player_uuid VARCHAR(36)," +
            "action VARCHAR(100)," +
            "source_server VARCHAR(100)," +
            "target_server VARCHAR(100)," +
            "data TEXT," +
            "timestamp BIGLONG," +
            "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
            ");"
        };

        try (Statement stmt = connection.createStatement()) {
            for (String table : tables) {
                try {
                    stmt.execute(table);
                } catch (SQLException e) {
                    plugin.getLogger().warning("表创建失败: " + e.getMessage());
                }
            }
        }
    }

    /**
     * 保存玩家数据
     */
    public void savePlayerData(String uuid, String name, double money, int points, String data) throws SQLException {
        String sql = "INSERT INTO player_data (uuid, name, money, points, data) VALUES (?, ?, ?, ?, ?)" +
                   " ON DUPLICATE KEY UPDATE name=?, money=?, points=?, data=?, updated_at=CURRENT_TIMESTAMP";

        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setString(1, uuid);
            stmt.setString(2, name);
            stmt.setDouble(3, money);
            stmt.setInt(4, points);
            stmt.setString(5, data);
            stmt.setString(6, name);
            stmt.setDouble(7, money);
            stmt.setInt(8, points);
            stmt.setString(9, data);
            stmt.executeUpdate();
        }
    }

    /**
     * 获取玩家数据
     */
    public Map<String, Object> getPlayerData(String uuid) throws SQLException {
        String sql = "SELECT * FROM player_data WHERE uuid = ?";
        Map<String, Object> data = new HashMap<>();

        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setString(1, uuid);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    data.put("uuid", rs.getString("uuid"));
                    data.put("name", rs.getString("name"));
                    data.put("money", rs.getDouble("money"));
                    data.put("points", rs.getInt("points"));
                    data.put("data", rs.getString("data"));
                    data.put("last_login", rs.getLong("last_login"));
                }
            }
        }
        return data;
    }

    /**
     * 记录同步日志
     */
    public void logSync(String uuid, String action, String sourceServer, String targetServer, String data) throws SQLException {
        String sql = "INSERT INTO sync_logs (player_uuid, action, source_server, target_server, data, timestamp) VALUES (?, ?, ?, ?, ?, ?)";

        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setString(1, uuid);
            stmt.setString(2, action);
            stmt.setString(3, sourceServer);
            stmt.setString(4, targetServer);
            stmt.setString(5, data);
            stmt.setLong(6, System.currentTimeMillis());
            stmt.executeUpdate();
        }
    }

    /**
     * 获取连接
     */
    public Connection getConnection() {
        return connection;
    }

    /**
     * 关闭数据库连接
     */
    public void shutdown() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
                plugin.getLogger().info("数据库连接已关闭");
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("关闭数据库时出错: " + e.getMessage());
        }
    }
}
