package com.Jinkra.ServerSync.Backup;

import com.Jinkra.ServerSync.ServerSync;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 备份与恢复。备份是数据库里全部玩家数据的一份导出，每名玩家一个 zip 条目。
 */
public class BackupManager {

    private static final String AUTO = "auto-";

    private final ServerSync plugin;
    private final Path folder;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> new Thread(task, "ServiceSync-Backup"));
    private BukkitTask timer;

    public interface Callback {
        /** 在主线程调用，成功时 error 为 null */
        void done(String result, Exception error);
    }

    public BackupManager(ServerSync plugin) {
        this.plugin = plugin;
        this.folder = plugin.getDataFolder().toPath().resolve("backups");
    }

    public void startTimer() {
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
        if (!plugin.getConfig().getBoolean("backup.enabled", true)) {
            return;
        }
        long interval = Math.max(1, plugin.getConfig().getInt("backup.interval", 60)) * 60L * 20L;
        timer = Bukkit.getScheduler().runTaskTimer(plugin, () -> create(AUTO + timestamp(), (name, error) -> {
            if (error == null) {
                plugin.getLogger().info("自动备份完成: " + name);
                clean();
            } else {
                plugin.getLogger().log(Level.SEVERE, "自动备份失败", error);
            }
        }), interval, interval);
    }

    /** 先保存本服在线玩家，再导出数据库。 */
    public void create(String name, Callback callback) {
        plugin.getSyncManager().saveAll();
        plugin.getSyncManager().afterPendingWrites(() -> worker.execute(() -> {
            try {
                export(name);
                finish(callback, name, null);
            } catch (Exception e) {
                finish(callback, null, e);
            }
        }));
    }

    /**
     * 恢复备份。执行前自动再备份一次当前数据。
     *
     * @param player 玩家名或 UUID，null 表示备份里的全部玩家
     */
    public void restore(String name, String player, Callback callback) {
        plugin.getSyncManager().saveAll();
        plugin.getSyncManager().afterPendingWrites(() -> worker.execute(() -> {
            try {
                Path file = file(name);
                if (!Files.isRegularFile(file)) {
                    throw new FileNotFoundException("没有名为 " + name + " 的备份");
                }
                List<Row> rows = read(file, player); // 先完整读出，文件损坏时不会只恢复一半
                if (rows.isEmpty()) {
                    throw new FileNotFoundException(player == null ? "备份里没有玩家数据" : "备份里没有玩家 " + player);
                }
                String before = "before-restore-" + timestamp();
                export(before);
                String restoreId = UUID.randomUUID().toString();
                try (Connection connection = plugin.getDatabaseManager().openConnection()) {
                    connection.setAutoCommit(false);
                    int count = 0;
                    for (Row row : rows) {
                        plugin.getDatabaseManager().queueRestore(connection, row.uuid, row.name, row.data, restoreId);
                        if (++count % 100 == 0) {
                            connection.commit(); // 分批提交，不长时间占用锁
                        }
                    }
                    connection.commit();
                }
                finish(callback, rows.size() + " 名玩家，恢复前的数据保存在 " + before, null);
            } catch (Exception e) {
                finish(callback, null, e);
            }
        }));
    }

    private void export(String name) throws Exception {
        Path target = file(name);
        if (Files.exists(target)) {
            throw new IOException("已有同名备份 " + name);
        }
        Files.createDirectories(folder);
        Path temporary = folder.resolve(name + ".tmp");
        try {
            try (Connection connection = plugin.getDatabaseManager().openConnection();
                 ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
                plugin.getDatabaseManager().readAll(connection, (uuid, player, data) -> put(zip, uuid, player, data));
            }
            Files.move(temporary, target); // 写完整才改名，中途断电不会留下看似可用的备份
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** 把一名玩家的数据单独存成备份，返回备份名。 */
    public synchronized String writeSingle(String prefix, UUID uuid, String player, byte[] data) throws IOException {
        Files.createDirectories(folder);
        String name = prefix.replaceAll("[^\\p{L}\\p{N}_-]", "_") + "-" + timestamp();
        for (int i = 2; Files.exists(file(name)); i++) {
            name = name.replaceAll("_\\d+$", "") + "_" + i;
        }
        Path temporary = folder.resolve(name + ".tmp");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
            put(zip, uuid, player, data);
        }
        Files.move(temporary, file(name), StandardCopyOption.ATOMIC_MOVE);
        return name;
    }

    private static final class Row {
        UUID uuid;
        String name;
        byte[] data;
    }

    private static void put(ZipOutputStream zip, UUID uuid, String player, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(uuid.toString()));
        DataOutputStream out = new DataOutputStream(zip);
        out.writeUTF(player);
        out.write(data);
        out.flush();
        zip.closeEntry();
    }

    private static List<Row> read(Path file, String player) throws IOException {
        List<Row> rows = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(file))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                Row row = new Row();
                try {
                    row.uuid = UUID.fromString(entry.getName());
                } catch (IllegalArgumentException e) {
                    throw new IOException("这不是 2.1.0 及以上版本创建的备份");
                }
                DataInputStream in = new DataInputStream(zip);
                row.name = in.readUTF();
                if (player != null && !player.equalsIgnoreCase(row.name) && !player.equalsIgnoreCase(entry.getName())) {
                    continue;
                }
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                for (int n; (n = in.read(chunk)) > 0; ) {
                    buffer.write(chunk, 0, n);
                }
                row.data = buffer.toByteArray();
                rows.add(row);
            }
        }
        return rows;
    }

    public File[] listBackups() {
        File[] files = folder.toFile().listFiles((dir, name) -> name.endsWith(".zip"));
        if (files == null) {
            return new File[0];
        }
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        return files;
    }

    /** 只清理自动备份。 */
    private void clean() {
        int keep = Math.max(1, plugin.getConfig().getInt("backup.max-backups", 10));
        int seen = 0;
        for (File file : listBackups()) {
            if (file.getName().startsWith(AUTO) && ++seen > keep && !file.delete()) {
                plugin.getLogger().warning("无法删除旧备份 " + file);
            }
        }
    }

    public static boolean isValidName(String name) {
        return name.matches("[\\p{L}\\p{N}_-]{1,64}");
    }

    private Path file(String name) {
        return folder.resolve(name + ".zip");
    }

    public static String timestamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
    }

    private void finish(Callback callback, String result, Exception error) {
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, () -> callback.done(result, error));
        }
    }

    public void shutdown() {
        if (timer != null) {
            timer.cancel();
        }
        worker.shutdown();
        try {
            if (!worker.awaitTermination(60, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("备份没有在 60 秒内完成，已中止");
                worker.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
