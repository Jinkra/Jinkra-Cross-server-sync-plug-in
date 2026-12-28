package com.Jinkra.ServerSync.Sync;

import com.Jinkra.ServerSync.ServerSync;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 数据库不可用时，把退出玩家的数据暂存到本地 unsaved 文件夹，之后自动补写。
 */
class UnsavedStore {

    static final class Entry {
        final UUID uuid;
        final String name;
        final String session;
        final String restoreId;
        final byte[] data;

        Entry(UUID uuid, String name, String session, String restoreId, byte[] data) {
            this.uuid = uuid;
            this.name = name;
            this.session = session;
            this.restoreId = restoreId;
            this.data = data;
        }
    }

    private final ServerSync plugin;
    private final Path folder;

    UnsavedStore(ServerSync plugin) {
        this.plugin = plugin;
        this.folder = plugin.getDataFolder().toPath().resolve("unsaved");
    }

    private Path file(Entry entry) {
        return folder.resolve(entry.session + ".dat");
    }

    void store(Entry entry) {
        try {
            Files.createDirectories(folder);
            Path temporary = folder.resolve(entry.session + ".tmp");
            try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(temporary))) {
                out.writeUTF(entry.uuid.toString());
                out.writeUTF(entry.name);
                out.writeUTF(entry.session);
                out.writeUTF(entry.restoreId == null ? "" : entry.restoreId);
                out.writeInt(entry.data.length);
                out.write(entry.data);
            }
            Files.move(temporary, file(entry), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            plugin.getLogger().severe("无法把 " + entry.name + " 的数据暂存到本地: " + e.getMessage());
        }
    }

    void delete(Entry entry) {
        try {
            Files.deleteIfExists(file(entry));
        } catch (IOException e) {
            plugin.getLogger().warning("无法删除 " + file(entry) + ": " + e.getMessage());
        }
    }

    /** 其他子服已经接管并可能写入了更新的数据：不覆盖，另存为备份供管理员决定。 */
    void conflict(Entry entry) {
        try {
            String name = plugin.getBackupManager().writeSingle("conflict-" + entry.name, entry.uuid, entry.name, entry.data);
            plugin.getLogger().severe(entry.name + " 的数据已被其他子服接管，为防止覆盖没有写入，已另存为备份 " + name);
            delete(entry);
        } catch (IOException e) {
            plugin.getLogger().severe(entry.name + " 的数据未能写入，也无法另存: " + e.getMessage());
            store(entry);
        }
    }

    List<Entry> loadAll() {
        List<Entry> entries = new ArrayList<>();
        File[] files = folder.toFile().listFiles((dir, name) -> name.endsWith(".dat"));
        if (files == null) {
            return entries;
        }
        for (File file : files) {
            try (DataInputStream in = new DataInputStream(Files.newInputStream(file.toPath()))) {
                UUID uuid = UUID.fromString(in.readUTF());
                String name = in.readUTF();
                String session = in.readUTF();
                String restoreId = in.readUTF();
                byte[] data = new byte[in.readInt()];
                in.readFully(data);
                entries.add(new Entry(uuid, name, session, restoreId.isEmpty() ? null : restoreId, data));
            } catch (IOException | RuntimeException e) {
                plugin.getLogger().severe("无法读取 " + file + ": " + e.getMessage());
            }
        }
        return entries;
    }
}
