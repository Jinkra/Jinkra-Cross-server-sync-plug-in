package com.Jinkra.ServerSync;

import com.Jinkra.ServerSync.Backup.BackupManager;
import com.Jinkra.ServerSync.Command.ServerSyncCommand;
import com.Jinkra.ServerSync.Database.DatabaseManager;
import com.Jinkra.ServerSync.Hook.CurrencyHook;
import com.Jinkra.ServerSync.Listener.PlayerListener;
import com.Jinkra.ServerSync.Sync.SyncManager;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Jinkra-ServiceSyncEnhanced：跨服玩家数据同步与备份。
 */
public class ServerSync extends JavaPlugin {

    private DatabaseManager databaseManager;
    private SyncManager syncManager;
    private BackupManager backupManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        try {
            databaseManager = new DatabaseManager(this);
        } catch (Exception e) {
            // 不能放玩家进来：没有同步的进度会在数据库恢复后被旧数据覆盖
            getLogger().severe("无法连接数据库: " + e.getMessage());
            getLogger().severe("为防止数据错乱，玩家暂时不能进服。请检查 config.yml 的 database 部分，然后重启服务器。");
            Bukkit.getPluginManager().registerEvents(new LoginBlocker(), this);
            return;
        }

        backupManager = new BackupManager(this);
        syncManager = new SyncManager(this, new CurrencyHook(this));
        Bukkit.getPluginManager().registerEvents(new PlayerListener(this), this);

        PluginCommand command = getCommand("servicesync");
        ServerSyncCommand executor = new ServerSyncCommand(this);
        command.setExecutor(executor);
        command.setTabCompleter(executor);

        startTimers();
        // /reload 后已经在线的玩家
        for (Player player : Bukkit.getOnlinePlayers()) {
            syncManager.join(player);
        }

        getLogger().info("已启用，子服名: " + getServerName() + "，数据库: " + databaseManager.describe());
        if (databaseManager.isSqlite()) {
            getLogger().info("当前使用 SQLite。子服在不同电脑上时，请改用 mysql。");
        }
    }

    @Override
    public void onDisable() {
        if (syncManager != null) {
            syncManager.shutdown();
        }
        if (backupManager != null) {
            backupManager.shutdown();
        }
        if (databaseManager != null) {
            databaseManager.close();
        }
    }

    /** 重新读取配置并按新间隔重建定时任务，数据库连接不变。 */
    public void reload() {
        reloadConfig();
        startTimers();
    }

    private static final class LoginBlocker implements Listener {
        @EventHandler
        public void onLogin(AsyncPlayerPreLoginEvent event) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, "§c同步数据库无法连接，请联系管理员。");
        }
    }

    private void startTimers() {
        syncManager.startTimer();
        backupManager.startTimer();
    }

    public String getServerName() {
        String name = getConfig().getString("server-name", "");
        return name == null || name.trim().isEmpty() ? "端口 " + Bukkit.getPort() : name.trim();
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public SyncManager getSyncManager() {
        return syncManager;
    }

    public BackupManager getBackupManager() {
        return backupManager;
    }
}
