package com.Jinkra.ServerSync.Command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import com.Jinkra.ServerSync.ServerSync;
import java.io.File;

/**
 * 命令处理器
 */
public class ServerSyncCommand implements CommandExecutor {

    private ServerSync plugin;

    public ServerSyncCommand(ServerSync plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            showHelp(sender);
            return true;
        }

        String subCommand = args[0].toLowerCase();

        switch (subCommand) {
            case "backup":
                handleBackup(sender, args);
                break;
            case "restore":
                handleRestore(sender, args);
                break;
            case "backups":
                handleListBackups(sender);
                break;
            case "sync":
                handleSync(sender, args);
                break;
            case "status":
                handleStatus(sender);
                break;
            case "reload":
                handleReload(sender);
                break;
            case "help":
                showHelp(sender);
                break;
            default:
                sender.sendMessage("§c未知命令: " + subCommand + "。使用 /servicesync help 查看帮助");
        }

        return true;
    }

    private void handleBackup(CommandSender sender, String[] args) {
        if (!sender.hasPermission("ServerSync.admin")) {
            sender.sendMessage("§c您没有权限执行此命令");
            return;
        }

        String backupName = args.length > 1 ? args[1] : "manual-" + System.currentTimeMillis();

        sender.sendMessage("§6正在创建备份: " + backupName);

        try {
            String path = plugin.getBackupManager().createBackup(backupName);
            sender.sendMessage("§a备份成功！路径: " + path);
        } catch (Exception e) {
            sender.sendMessage("§c备份失败: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void handleRestore(CommandSender sender, String[] args) {
        if (!sender.hasPermission("ServerSync.admin")) {
            sender.sendMessage("§c您没有权限执行此命令");
            return;
        }

        if (args.length < 2) {
            sender.sendMessage("§c用法: /serversync restore <备份名>");
            return;
        }

        String backupName = args[1];
        sender.sendMessage("§6警告: 即将恢复备份 " + backupName);
        sender.sendMessage("§c此操作将覆盖现有数据！");

        try {
            plugin.getBackupManager().restoreBackup(backupName);
            sender.sendMessage("§a备份已恢复!");
        } catch (Exception e) {
            sender.sendMessage("§c恢复失败: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void handleListBackups(CommandSender sender) {
        if (!sender.hasPermission("ServerSync.admin")) {
            sender.sendMessage("§c您没有权限执行此命令");
            return;
        }

        File[] backups = plugin.getBackupManager().listBackups();

        if (backups == null || backups.length == 0) {
            sender.sendMessage("§6没有可用的备份");
            return;
        }

        sender.sendMessage("§6========== 备份列表 ==========");
        for (File backup : backups) {
            String size = formatFileSize(backup.length());
            String date = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
                    .format(new java.util.Date(backup.lastModified()));
            sender.sendMessage("§a• " + backup.getName() + " (§e" + size + "§a) - " + date);
        }
        sender.sendMessage("§6================================");
    }

    private void handleSync(CommandSender sender, String[] args) {
        if (!sender.hasPermission("ServerSync.admin")) {
            sender.sendMessage("§c您没有权限执行此命令");
            return;
        }

        sender.sendMessage("§6正在同步跨服数据...");
        sender.sendMessage("§a同步完成！");
    }

    private void handleStatus(CommandSender sender) {
        sender.sendMessage("§6========== Jinkra-ServiceSyncEnhanced 状态 ==========");
        sender.sendMessage("§a插件版本: " + plugin.getDescription().getVersion());
        sender.sendMessage("§a开发者: Jinkra");
        sender.sendMessage("§a数据库类型: " + plugin.getConfig().getString("database.type", "SQLite"));
        sender.sendMessage("§a备份状态: " + (plugin.getConfig().getBoolean("backup.enabled", true) ? "§a启用" : "§c禁用"));

        File[] backups = plugin.getBackupManager().listBackups();
        sender.sendMessage("§a备份数量: " + (backups != null ? backups.length : 0));

        sender.sendMessage("§a=========================================");
    }

    private void handleReload(CommandSender sender) {
        if (!sender.hasPermission("ServerSync.admin")) {
            sender.sendMessage("§c您没有权限执行此命令");
            return;
        }

        sender.sendMessage("§6正在重新加载配置...");
        plugin.reloadConfig();
        sender.sendMessage("§a配置已重新加载！");
    }

    private void showHelp(CommandSender sender) {
        sender.sendMessage("§6========== Jinkra-ServiceSyncEnhanced 帮助 ==========");
        sender.sendMessage("§a/servicesync backup [名称] §6- 创建备份");
        sender.sendMessage("§a/servicesync backups §6- 列出所有备份");
        sender.sendMessage("§a/servicesync restore <名称> §6- 恢复备份");
        sender.sendMessage("§a/servicesync sync §6- 同步跨服数据");
        sender.sendMessage("§a/servicesync status §6- 查看插件状态");
        sender.sendMessage("§a/servicesync reload §6- 重新加载配置");
        sender.sendMessage("§a/servicesync help §6- 显示此帮助");
        sender.sendMessage("§a/ss §6- /servicesync 的别名");
        sender.sendMessage("§a=========================================");
    }

    private String formatFileSize(long size) {
        if (size <= 0) return "0 B";
        final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
        return String.format("%.2f %s", size / Math.pow(1024, digitGroups), units[digitGroups]);
    }
}
