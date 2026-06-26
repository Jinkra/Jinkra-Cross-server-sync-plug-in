package com.Jinkra.ServerSync.Bungee;

import org.bukkit.plugin.java.JavaPlugin;

/**
 * Bungee 关联管理器
 */
public class BungeeAssociation {

    private JavaPlugin plugin;

    public BungeeAssociation(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void shutdown() {
        plugin.getLogger().info("Bungee 关联已断开");
    }
}
