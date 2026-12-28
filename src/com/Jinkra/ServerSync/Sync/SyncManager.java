package com.Jinkra.ServerSync.Sync;

import com.Jinkra.ServerSync.Data.PlayerData;
import com.Jinkra.ServerSync.Database.DatabaseManager;
import com.Jinkra.ServerSync.Hook.CurrencyHook;
import com.Jinkra.ServerSync.ServerSync;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * 玩家数据的加载、保存和锁。
 *
 * 进服：冻结玩家 → 等上一个子服保存并放开锁 → 取得锁 → 覆盖到玩家身上 → 解除冻结。
 * 退出：保存并放开锁（同一条 SQL）。
 * 任何一步出错都不会放玩家带着旧数据游玩，也不会写入没有加载成功的数据。
 *
 * 数据库操作都排在同一条线程上，保证同一名玩家的保存与加载按顺序执行。
 */
public class SyncManager {

    private static final long RETRY_MILLIS = 200;
    private static final long WAIT_MILLIS = 20_000;
    private static final long HEARTBEAT_SECONDS = 5;

    private final ServerSync plugin;
    private final CurrencyHook currency;
    private final DatabaseManager database;
    private final UnsavedStore unsaved;
    private final NamespacedKey syncedKey;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final ScheduledThreadPoolExecutor worker;
    private final Queue<Session> saveQueue = new ArrayDeque<>();
    private final String serverName;
    private BukkitTask timer;
    /** 只在数据库线程上使用 */
    private final List<UnsavedStore.Entry> retries = new ArrayList<>();
    private boolean databaseDown;

    /** 一次进服。id 就是数据库里的锁。 */
    private static final class Session {
        final UUID uuid;
        final String name;
        final String id = UUID.randomUUID().toString();
        final long deadline = System.currentTimeMillis() + WAIT_MILLIS;
        volatile boolean acquired;
        volatile boolean closed;
        volatile boolean loaded;
        PlayerData base;
        String appliedRestore;
        PlayerData.Experience afterDeath;

        Session(Player player) {
            uuid = player.getUniqueId();
            name = player.getName();
        }
    }

    public SyncManager(ServerSync plugin, CurrencyHook currency) {
        this.plugin = plugin;
        this.currency = currency;
        this.database = plugin.getDatabaseManager();
        this.serverName = plugin.getServerName();
        this.syncedKey = new NamespacedKey(plugin, "synced");
        this.unsaved = new UnsavedStore(plugin);
        worker = new ScheduledThreadPoolExecutor(1, task -> new Thread(task, "ServiceSync-Database"));
        worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        worker.execute(() -> retries.addAll(unsaved.loadAll()));
        worker.scheduleWithFixedDelay(this::heartbeat, 0, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
    }

    // ---------------------------------------------------------------- 进服

    public void join(Player player) {
        Session session = new Session(player);
        sessions.put(session.uuid, session);
        worker.execute(() -> acquire(session, false));
    }

    /** 数据还没有加载完成，玩家不能做任何会改变数据的事。 */
    public boolean isFrozen(Player player) {
        Session session = sessions.get(player.getUniqueId());
        return session == null || !session.loaded;
    }

    private void acquire(Session session, boolean waiting) {
        if (session.closed) {
            return;
        }
        DatabaseManager.Row row = null;
        SQLException error = null;
        try {
            row = database.acquire(session.uuid, session.name, session.id, serverName);
        } catch (SQLException e) {
            error = e;
        }
        if (row != null) {
            session.acquired = true;
            DatabaseManager.Row loaded = row;
            onMain(() -> load(session, loaded));
            return;
        }
        if (System.currentTimeMillis() < session.deadline) {
            if (!waiting && error == null) {
                message(session, "§e正在等待上一个子服保存你的数据，请稍候…");
            }
            worker.schedule(() -> acquire(session, true), RETRY_MILLIS, TimeUnit.MILLISECONDS);
            return;
        }
        if (error != null) {
            plugin.getLogger().severe("读取 " + session.name + " 的数据失败: " + error.getMessage());
            kick(session, "§c同步数据库暂时无法使用，请稍后再试。");
            return;
        }
        String holder = null;
        try {
            holder = database.lockHolder(session.uuid);
        } catch (SQLException ignored) {
            // 只影响提示文字
        }
        kick(session, "§c你的数据仍在" + (holder == null ? "其他子服" : "子服“" + holder + "”") + "使用，请稍后再试。");
    }

    private void load(Session session, DatabaseManager.Row row) {
        if (session.closed) {
            return; // 玩家已离开，leave 已经安排放开锁
        }
        Player player = Bukkit.getPlayer(session.uuid);
        if (player == null) {
            abandon(session);
            return;
        }
        ConfigurationSection sync = settings();
        try {
            if (row.data != null) {
                PlayerData data = PlayerData.decode(row.data);
                keepLocalData(player, sync);
                data.apply(player, sync, currency);
                session.base = data;
                session.appliedRestore = row.restoreId;
            }
        } catch (Exception | LinkageError e) {
            plugin.getLogger().log(Level.SEVERE, "无法加载 " + session.name + " 的数据，数据库内容没有改动", e);
            abandon(session);
            player.kickPlayer("§c你的数据无法在这台子服加载，请联系管理员。\n§7数据没有丢失。");
            return;
        }
        player.getPersistentDataContainer().set(syncedKey, PersistentDataType.BYTE, (byte) 1);
        session.loaded = true;
        log(session.name + (row.data == null ? " 首次同步，以当前数据为准" : row.restoreId != null ? " 已应用恢复的备份" : " 数据已加载"));
        save(player, session, false);
    }

    /** 这名玩家在本服留有安装插件之前的物品时，覆盖前先存成一份备份，管理员可以找回。 */
    private void keepLocalData(Player player, ConfigurationSection sync) throws Exception {
        if (player.getPersistentDataContainer().has(syncedKey, PersistentDataType.BYTE)) {
            return;
        }
        PlayerData local = PlayerData.capture(player, sync, currency, null, null);
        if (local.hasItems()) {
            String name = plugin.getBackupManager().writeSingle("first-" + player.getName(), player.getUniqueId(), player.getName(), local.encode());
            plugin.getLogger().info(player.getName() + " 在本服原有的物品已被同步数据替换，原数据保存在备份 " + name);
        }
    }

    // ---------------------------------------------------------------- 保存

    public void leave(Player player) {
        Session session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }
        if (!session.loaded) {
            abandon(session);
            return;
        }
        PlayerData.collectLooseItems(player);
        save(player, session, true);
    }

    /** 放开锁但不写数据。 */
    private void abandon(Session session) {
        session.closed = true;
        session.loaded = false;
        sessions.remove(session.uuid, session);
        worker.execute(() -> {
            try {
                database.release(session.uuid, session.id);
            } catch (SQLException e) {
                // 锁会在超时后自动失效
                plugin.getLogger().warning("放开 " + session.name + " 的锁失败: " + e.getMessage());
            }
        });
    }

    private void save(Player player, Session session, boolean leaving) {
        UnsavedStore.Entry entry = snapshot(player, session);
        if (leaving) {
            session.closed = true;
            session.loaded = false;
        }
        if (entry == null) {
            if (leaving) {
                abandon(session);
            }
            return;
        }
        worker.execute(() -> write(session, entry, leaving));
    }

    private UnsavedStore.Entry snapshot(Player player, Session session) {
        try {
            byte[] data = PlayerData.capture(player, settings(), currency, session.base, session.afterDeath).encode();
            return new UnsavedStore.Entry(session.uuid, session.name, session.id, session.appliedRestore, data);
        } catch (Exception | LinkageError e) {
            plugin.getLogger().log(Level.SEVERE, "无法读取 " + session.name + " 的当前数据，本次没有保存", e);
            return null;
        }
    }

    private void write(Session session, UnsavedStore.Entry entry, boolean leaving) {
        try {
            if (database.save(entry.uuid, entry.session, entry.data, entry.restoreId, leaving)) {
                log(entry.name + (leaving ? " 数据已保存，可以进入其他子服" : " 数据已保存"));
            } else if (leaving) {
                unsaved.conflict(entry);
            } else {
                lockLost(session);
            }
        } catch (SQLException e) {
            if (leaving) {
                plugin.getLogger().severe("保存 " + entry.name + " 的数据失败，将自动重试: " + e.getMessage());
                unsaved.store(entry);
                retries.add(entry);
            } else {
                plugin.getLogger().warning("定时保存 " + entry.name + " 失败，稍后再试: " + e.getMessage());
            }
        }
    }

    /** 数据库长时间中断后锁被其他子服接管：本服的数据已经作废，不能再写入。 */
    private void lockLost(Session session) {
        if (session.closed) {
            return;
        }
        plugin.getLogger().severe(session.name + " 的数据已被其他子服接管，本服不再保存");
        kick(session, "§c你的数据已在其他子服加载，请重新进入。");
    }

    /** 立即保存本服全部在线玩家，返回人数。 */
    public int saveAll() {
        int count = 0;
        for (Session session : sessions.values()) {
            Player player = Bukkit.getPlayer(session.uuid);
            if (player != null && session.loaded) {
                save(player, session, false);
                count++;
            }
        }
        return count;
    }

    /** 在之前提交的数据库操作全部完成后运行。 */
    public void afterPendingWrites(Runnable action) {
        worker.execute(action);
    }

    // ---------------------------------------------------------------- 定时

    public void startTimer() {
        if (timer != null) {
            timer.cancel();
        }
        saveQueue.clear();
        int interval = Math.max(5, settings().getInt("interval", 30)) * 20;
        int[] tick = {0};
        int[] perTick = {1};
        // 分摊到多个 tick，避免在线人数多时卡顿
        timer = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (++tick[0] % interval == 0) {
                saveQueue.clear();
                saveQueue.addAll(sessions.values());
                perTick[0] = 1 + saveQueue.size() * 2 / interval;
            }
            for (int i = 0; i < perTick[0] && !saveQueue.isEmpty(); i++) {
                Session session = saveQueue.poll();
                Player player = Bukkit.getPlayer(session.uuid);
                if (session.loaded && player != null) {
                    save(player, session, false);
                }
            }
        }, 1, 1);
    }

    private void heartbeat() {
        try {
            for (Iterator<UnsavedStore.Entry> it = retries.iterator(); it.hasNext(); ) {
                UnsavedStore.Entry entry = it.next();
                if (database.save(entry.uuid, entry.session, entry.data, entry.restoreId, true)) {
                    unsaved.delete(entry);
                    plugin.getLogger().info(entry.name + " 之前没有保存成功的数据已写入数据库");
                } else {
                    unsaved.conflict(entry);
                }
                it.remove();
            }
            for (Session session : sessions.values()) {
                if (session.acquired && !session.closed && !database.touch(session.uuid, session.id)) {
                    lockLost(session);
                }
            }
            for (Map.Entry<String, String> pending : database.pendingRestores().entrySet()) {
                for (Session session : sessions.values()) {
                    if (session.id.equals(pending.getKey()) && session.loaded) {
                        byte[] data = database.restoreData(session.uuid, pending.getValue());
                        if (data != null) {
                            onMain(() -> restoreOnline(session, pending.getValue(), data));
                        }
                    }
                }
            }
            if (databaseDown) {
                databaseDown = false;
                plugin.getLogger().info("数据库连接已恢复");
            }
        } catch (SQLException e) {
            if (!databaseDown) {
                databaseDown = true;
                plugin.getLogger().severe("数据库连接中断，恢复前新玩家无法进服: " + e.getMessage());
            }
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "同步任务出错", e);
        }
    }

    private void restoreOnline(Session session, String restoreId, byte[] bytes) {
        Player player = Bukkit.getPlayer(session.uuid);
        if (player == null || !session.loaded || restoreId.equals(session.appliedRestore)) {
            return;
        }
        try {
            PlayerData data = PlayerData.decode(bytes);
            data.apply(player, settings(), currency);
            session.base = data;
            session.afterDeath = null;
            session.appliedRestore = restoreId;
        } catch (Exception | LinkageError e) {
            plugin.getLogger().log(Level.SEVERE, "无法把备份应用到 " + session.name, e);
            abandon(session);
            player.kickPlayer("§c恢复你的数据时出错，请联系管理员。");
            return;
        }
        save(player, session, false);
        player.sendMessage("§a你的数据已由管理员恢复。");
        plugin.getLogger().info(session.name + " 已应用恢复的备份");
    }

    // ---------------------------------------------------------------- 死亡

    public void died(Player player, PlayerData.Experience afterRespawn) {
        Session session = sessions.get(player.getUniqueId());
        if (session != null) {
            session.afterDeath = afterRespawn;
        }
    }

    public void respawned(Player player) {
        died(player, null);
    }

    // ---------------------------------------------------------------- 关闭

    public void shutdown() {
        if (timer != null) {
            timer.cancel();
        }
        for (Session session : new ArrayList<>(sessions.values())) {
            Player player = Bukkit.getPlayer(session.uuid);
            sessions.remove(session.uuid);
            if (player == null || !session.loaded) {
                abandon(session);
                continue;
            }
            PlayerData.collectLooseItems(player);
            UnsavedStore.Entry entry = snapshot(player, session);
            session.closed = true;
            session.loaded = false;
            if (entry == null) {
                abandon(session);
                continue;
            }
            // 先落到本地文件，数据库此时不可用也不会丢
            unsaved.store(entry);
            worker.execute(() -> {
                try {
                    if (database.save(entry.uuid, entry.session, entry.data, entry.restoreId, true)) {
                        unsaved.delete(entry);
                    } else {
                        unsaved.conflict(entry);
                    }
                } catch (SQLException e) {
                    plugin.getLogger().severe("保存 " + entry.name + " 失败，下次启动时重试: " + e.getMessage());
                }
            });
        }
        worker.shutdown();
        try {
            if (!worker.awaitTermination(30, TimeUnit.SECONDS)) {
                plugin.getLogger().severe("数据库没有及时响应，未写入的数据保存在 unsaved 文件夹，下次启动时重试");
                worker.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---------------------------------------------------------------- 工具

    private ConfigurationSection settings() {
        ConfigurationSection sync = plugin.getConfig().getConfigurationSection("sync");
        return sync == null ? plugin.getConfig().createSection("sync") : sync;
    }

    private void onMain(Runnable action) {
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTask(plugin, action);
        }
    }

    private void message(Session session, String text) {
        onMain(() -> {
            Player player = Bukkit.getPlayer(session.uuid);
            if (player != null && !session.closed) {
                player.sendMessage(text);
            }
        });
    }

    private void kick(Session session, String reason) {
        onMain(() -> {
            if (session.closed) {
                return;
            }
            abandon(session);
            Player player = Bukkit.getPlayer(session.uuid);
            if (player != null) {
                player.kickPlayer(reason);
            }
        });
    }

    private void log(String text) {
        if (plugin.getConfig().getBoolean("logging.log-player-actions", false)) {
            plugin.getLogger().info(text);
        }
    }
}
