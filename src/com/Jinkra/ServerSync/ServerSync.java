package com.Jinkra.ServerSync;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import com.Jinkra.ServerSync.Backup.BackupManager;
import com.Jinkra.ServerSync.Database.DatabaseManager;
import com.Jinkra.ServerSync.Command.ServerSyncCommand;
import com.Jinkra.ServerSync.Listener.PlayerListener;
import com.Jinkra.ServerSync.Bungee.BungeeAssociation;

/**
 * Jinkra-ServiceSyncEnhanced
 *
 * Enhanced Cross-Server Synchronization Plugin
 * Developer: Jinkra
 *
 * Features:
 * - Cross-server player data synchronization
 * - Automatic backup and recovery
 * - Multi-database support (MySQL, SQLite, MongoDB)
 * - Encrypted inter-server communication
 */
public class ServerSync extends JavaPlugin {

    private static ServerSync instance;
    private BackupManager backupManager;
    private DatabaseManager databaseManager;
    private BungeeAssociation bungeeAssociation;

    @Override
    public void onEnable() {
        instance = this;

        // 保存默认配置
        saveDefaultConfig();

        // 初始化管理器
        try {
            databaseManager = new DatabaseManager(this);
            backupManager = new BackupManager(this);
            bungeeAssociation = new BungeeAssociation(this);

            // 注册命令
            getCommand("serversync").setExecutor(new ServerSyncCommand(this));
            getCommand("sc").setExecutor(new ServerSyncCommand(this));

            // 注册监听器
            Bukkit.getPluginManager().registerEvents(new PlayerListener(this), this);

            getLogger().info("§a========== Jinkra-ServiceSyncEnhanced ==========");
            getLogger().info("§av" + getDescription().getVersion() + " 已启用");
            getLogger().info("§a开发者: Jinkra");
            getLogger().info("§a数据库: " + getConfig().getString("database.type", "SQLite"));
            getLogger().info("§a备份模式: " + (getConfig().getBoolean("backup.enabled", true) ? "启用" : "禁用"));
            getLogger().info("§a=========================================");

        } catch (Exception e) {
            getLogger().severe("§c插件启用失败!");
            e.printStackTrace();
            setEnabled(false);
        }
    }

    @Override
    public void onDisable() {
        if (backupManager != null) {
            backupManager.shutdown();
        }
        if (databaseManager != null) {
            databaseManager.shutdown();
        }
        if (bungeeAssociation != null) {
            bungeeAssociation.shutdown();
        }
        getLogger().info("§cJinkra-ServiceSyncEnhanced已禁用");
    }

    public static ServerSync getInstance() {
        return instance;
    }

    public BackupManager getBackupManager() {
        return backupManager;
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public BungeeAssociation getBungeeAssociation() {
        return bungeeAssociation;
    }
}
