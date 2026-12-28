package com.Jinkra.ServerSync.Command;

import com.Jinkra.ServerSync.Backup.BackupManager;
import com.Jinkra.ServerSync.ServerSync;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * /servicesync 命令
 */
public class ServerSyncCommand implements TabExecutor {

    private static final int LIST_LIMIT = 20;

    private final ServerSync plugin;

    public ServerSyncCommand(ServerSync plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase();
        if (sub.equals("help")) {
            help(sender);
            return true;
        }
        if (sub.equals("status")) {
            status(sender);
            return true;
        }
        if (!sender.hasPermission("ServiceSync.admin")) {
            sender.sendMessage("§c你没有权限执行此命令");
            return true;
        }
        switch (sub) {
            case "backup":
                backup(sender, args);
                break;
            case "backups":
                backups(sender);
                break;
            case "restore":
                restore(sender, args);
                break;
            case "sync":
                int count = plugin.getSyncManager().saveAll();
                plugin.getSyncManager().afterPendingWrites(() -> sender.sendMessage("§a已保存本服 " + count + " 名在线玩家的数据"));
                break;
            case "reload":
                plugin.reload();
                sender.sendMessage("§a配置已重新加载。数据库和 server-name 的改动需要重启服务器。");
                break;
            default:
                sender.sendMessage("§c未知命令: " + sub + "，使用 /servicesync help 查看帮助");
        }
        return true;
    }

    private void backup(CommandSender sender, String[] args) {
        String name = args.length > 1 ? args[1] : "manual-" + BackupManager.timestamp();
        if (!BackupManager.isValidName(name)) {
            sender.sendMessage("§c备份名只能包含文字、数字、下划线和短横线，最长 64 个字符");
            return;
        }
        sender.sendMessage("§6正在创建备份 " + name + " …");
        plugin.getBackupManager().create(name, (result, error) ->
                sender.sendMessage(error == null ? "§a备份完成: " + result : "§c备份失败: " + error.getMessage()));
    }

    private void restore(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("§c用法: /servicesync restore <备份名> [玩家]");
            return;
        }
        String name = args[1].endsWith(".zip") ? args[1].substring(0, args[1].length() - 4) : args[1];
        if (!BackupManager.isValidName(name)) {
            sender.sendMessage("§c备份名不正确，使用 /servicesync backups 查看");
            return;
        }
        String player = args.length > 2 ? args[2] : null;
        sender.sendMessage("§6正在恢复 " + name + " …");
        plugin.getBackupManager().restore(name, player, (result, error) -> {
            if (error == null) {
                sender.sendMessage("§a已恢复 " + result);
                sender.sendMessage("§a在线玩家几秒内生效，离线玩家下次进服时生效。");
            } else {
                sender.sendMessage("§c恢复失败: " + error.getMessage());
            }
        });
    }

    private void backups(CommandSender sender) {
        File[] files = plugin.getBackupManager().listBackups();
        if (files.length == 0) {
            sender.sendMessage("§6没有可用的备份");
            return;
        }
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        sender.sendMessage("§6===== 备份列表（共 " + files.length + " 个，新的在前） =====");
        for (int i = 0; i < Math.min(files.length, LIST_LIMIT); i++) {
            sender.sendMessage("§a" + baseName(files[i]) + " §7" + (files[i].length() + 1023) / 1024 + " KB，"
                    + format.format(new Date(files[i].lastModified())));
        }
        if (files.length > LIST_LIMIT) {
            sender.sendMessage("§7更早的备份在 plugins/" + plugin.getName() + "/backups/");
        }
    }

    private void status(CommandSender sender) {
        sender.sendMessage("§6===== " + plugin.getName() + " =====");
        sender.sendMessage("§a版本: §f" + plugin.getDescription().getVersion());
        sender.sendMessage("§a子服: §f" + plugin.getServerName());
        sender.sendMessage("§a数据库: §f" + plugin.getDatabaseManager().describe());
        sender.sendMessage("§a自动备份: §f" + (plugin.getConfig().getBoolean("backup.enabled", true) ? "启用" : "关闭"));
        sender.sendMessage("§a本服备份数: §f" + plugin.getBackupManager().listBackups().length);
    }

    private void help(CommandSender sender) {
        sender.sendMessage("§6===== " + plugin.getName() + " 帮助 =====");
        sender.sendMessage("§a/servicesync status §7- 查看插件状态");
        if (sender.hasPermission("ServiceSync.admin")) {
            sender.sendMessage("§a/servicesync sync §7- 立即保存本服在线玩家");
            sender.sendMessage("§a/servicesync backup [名称] §7- 创建备份");
            sender.sendMessage("§a/servicesync backups §7- 列出备份");
            sender.sendMessage("§a/servicesync restore <备份名> [玩家] §7- 恢复全部玩家或一名玩家");
            sender.sendMessage("§a/servicesync reload §7- 重新加载配置");
        }
        sender.sendMessage("§7/ss 是 /servicesync 的别名");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> options = new ArrayList<>();
        boolean admin = sender.hasPermission("ServiceSync.admin");
        if (args.length == 1) {
            options.addAll(admin
                    ? Arrays.asList("status", "sync", "backup", "backups", "restore", "reload", "help")
                    : Arrays.asList("status", "help"));
        } else if (args.length == 2 && admin && args[0].equalsIgnoreCase("restore")) {
            for (File file : plugin.getBackupManager().listBackups()) {
                options.add(baseName(file));
            }
        } else if (args.length == 3 && admin && args[0].equalsIgnoreCase("restore")) {
            return null; // 玩家名
        }
        String typed = args[args.length - 1].toLowerCase();
        options.removeIf(option -> !option.toLowerCase().startsWith(typed));
        return options.isEmpty() ? Collections.emptyList() : options;
    }

    private static String baseName(File file) {
        return file.getName().substring(0, file.getName().length() - 4);
    }
}
