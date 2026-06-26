package com.Jinkra.ServerSync.Listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 玩家事件监听器
 */
public class PlayerListener implements Listener {

    private JavaPlugin plugin;

    public PlayerListener(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        try {
            // 玩家加入时从数据库加载数据
            plugin.getLogger().fine("玩家加入: " + event.getPlayer().getName());
        } catch (Exception e) {
            plugin.getLogger().warning("玩家加入处理失败: " + e.getMessage());
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        try {
            // 玩家退出时保存数据
            plugin.getLogger().fine("玩家退出: " + event.getPlayer().getName());
        } catch (Exception e) {
            plugin.getLogger().warning("玩家退出处理失败: " + e.getMessage());
        }
    }
}
