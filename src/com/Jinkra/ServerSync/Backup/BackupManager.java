package com.Jinkra.ServerSync.Backup;

import org.bukkit.plugin.java.JavaPlugin;
import java.io.*;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.zip.*;

/**
 * 备份管理器 - 自动备份和恢复玩家数据
 */
public class BackupManager {

    private JavaPlugin plugin;
    private File backupDir;
    private int backupInterval; // 分钟
    private int maxBackups;
    private Timer backupTimer;

    public BackupManager(JavaPlugin plugin) throws Exception {
        this.plugin = plugin;
        backupDir = new File(plugin.getDataFolder(), "backups");
        if (!backupDir.exists()) {
            backupDir.mkdirs();
        }

        backupInterval = plugin.getConfig().getInt("backup.interval", 60); // 默认60分钟
        maxBackups = plugin.getConfig().getInt("backup.max-backups", 10);

        if (plugin.getConfig().getBoolean("backup.enabled", true)) {
            startAutoBackup();
        }
    }

    /**
     * 启动自动备份任务
     */
    private void startAutoBackup() {
        backupTimer = new Timer("Jinkra-ServiceSyncEnhanced-Backup-Timer");
        backupTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                try {
                    createBackup("auto-" + System.currentTimeMillis());
                } catch (Exception e) {
                    plugin.getLogger().warning("自动备份失败: " + e.getMessage());
                }
            }
        }, backupInterval * 60 * 1000L, backupInterval * 60 * 1000L);

        plugin.getLogger().info("自动备份任务已启动 (间隔: " + backupInterval + " 分钟)");
    }

    /**
     * 创建备份
     */
    public String createBackup(String backupName) throws Exception {
        if (backupName == null || backupName.isEmpty()) {
            backupName = "backup-" + System.currentTimeMillis();
        }

        File backupFile = new File(backupDir, backupName + ".zip");
        File dataFolder = plugin.getDataFolder();

        plugin.getLogger().info("开始备份: " + backupName);

        // 压缩数据文件夹
        zipDirectory(dataFolder, backupFile);

        // 清理过多的备份
        cleanOldBackups();

        plugin.getLogger().info("备份完成: " + backupFile.getAbsolutePath() + " (" + formatFileSize(backupFile.length()) + ")");

        // 记录备份到数据库
        try {
            if (plugin.getName().equals("Jinkra-ServiceSyncEnhanced") && plugin.getConfig().getBoolean("backup.log-to-database", true)) {
                // 后续通过反射或接口调用数据库记录
            }
        } catch (Exception e) {
            plugin.getLogger().warning("无法记录备份到数据库: " + e.getMessage());
        }

        return backupFile.getAbsolutePath();
    }

    /**
     * 恢复备份
     */
    public void restoreBackup(String backupName) throws Exception {
        File backupFile = new File(backupDir, backupName + ".zip");

        if (!backupFile.exists()) {
            throw new FileNotFoundException("备份文件不存在: " + backupFile.getAbsolutePath());
        }

        plugin.getLogger().warning("========== 开始恢复备份 ==========");
        plugin.getLogger().warning("备份文件: " + backupName);
        plugin.getLogger().warning("警告: 此操作将覆盖现有数据!");
        plugin.getLogger().warning("=====================================");

        // 备份当前数据
        createBackup("pre-restore-" + System.currentTimeMillis());

        // 解压备份文件
        File dataFolder = plugin.getDataFolder();
        unzipDirectory(backupFile, dataFolder);

        plugin.getLogger().info("备份恢复完成!");
    }

    /**
     * 列出所有备份
     */
    public File[] listBackups() {
        File[] backups = backupDir.listFiles((dir, name) -> name.endsWith(".zip"));
        if (backups != null) {
            Arrays.sort(backups, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        }
        return backups;
    }

    /**
     * 删除备份
     */
    public boolean deleteBackup(String backupName) {
        File backupFile = new File(backupDir, backupName + ".zip");
        if (backupFile.exists() && backupFile.delete()) {
            plugin.getLogger().info("已删除备份: " + backupName);
            return true;
        }
        return false;
    }

    /**
     * 压缩目录
     */
    private void zipDirectory(File sourceDir, File zipFile) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(zipFile);
             ZipOutputStream zos = new ZipOutputStream(fos)) {
            zipDirectoryRecursive(sourceDir, sourceDir.getName(), zos);
        }
    }

    private void zipDirectoryRecursive(File file, String fileName, ZipOutputStream zos) throws IOException {
        if (file.isDirectory()) {
            File[] files = file.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!f.getName().equals("backups")) { // 不备份备份文件夹
                        zipDirectoryRecursive(f, fileName + "/" + f.getName(), zos);
                    }
                }
            }
        } else {
            ZipEntry zipEntry = new ZipEntry(fileName);
            zos.putNextEntry(zipEntry);
            try (FileInputStream fis = new FileInputStream(file)) {
                byte[] buffer = new byte[1024];
                int length;
                while ((length = fis.read(buffer)) > 0) {
                    zos.write(buffer, 0, length);
                }
            }
            zos.closeEntry();
        }
    }

    /**
     * 解压目录
     */
    private void unzipDirectory(File zipFile, File destDir) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                File file = new File(destDir, entry.getName());
                if (entry.isDirectory()) {
                    file.mkdirs();
                } else {
                    file.getParentFile().mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(file)) {
                        byte[] buffer = new byte[1024];
                        int length;
                        while ((length = zis.read(buffer)) > 0) {
                            fos.write(buffer, 0, length);
                        }
                    }
                }
            }
        }
    }

    /**
     * 清理过多的备份
     */
    private void cleanOldBackups() {
        File[] backups = listBackups();
        if (backups != null && backups.length > maxBackups) {
            for (int i = maxBackups; i < backups.length; i++) {
                if (backups[i].delete()) {
                    plugin.getLogger().info("已删除旧备份: " + backups[i].getName());
                }
            }
        }
    }

    /**
     * 格式化文件大小
     */
    private String formatFileSize(long size) {
        if (size <= 0) return "0 B";
        final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
        return String.format("%.2f %s", size / Math.pow(1024, digitGroups), units[digitGroups]);
    }

    /**
     * 关闭管理器
     */
    public void shutdown() {
        if (backupTimer != null) {
            backupTimer.cancel();
            plugin.getLogger().info("备份任务已停止");
        }
    }
}
