package com.Jinkra.ServerSync.Hook;

import com.Jinkra.ServerSync.ServerSync;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.UUID;

/**
 * Vault 经济与 PlayerPoints 点数。没有安装对应插件或没有启用时返回 null。
 */
public class CurrencyHook {

    private final ServerSync plugin;

    public CurrencyHook(ServerSync plugin) {
        this.plugin = plugin;
    }

    public Double getMoney(Player player) {
        Object economy = economy();
        return economy == null ? null : ((Economy) economy).getBalance(player);
    }

    public void setMoney(Player player, double target) {
        Object provider = economy();
        if (provider == null) {
            return;
        }
        Economy economy = (Economy) provider;
        double difference = target - economy.getBalance(player);
        if (Math.abs(difference) < 0.000001) {
            return;
        }
        EconomyResponse response = difference > 0
                ? economy.depositPlayer(player, difference)
                : economy.withdrawPlayer(player, -difference);
        if (!response.transactionSuccess()) {
            throw new IllegalStateException("经济插件拒绝设置余额: " + response.errorMessage);
        }
    }

    // 返回 Object，未安装 Vault 时不会加载 Economy 类
    private Object economy() {
        if (!plugin.getConfig().getBoolean("sync.economy", false) || !Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            return null;
        }
        RegisteredServiceProvider<Economy> provider = Bukkit.getServicesManager().getRegistration(Economy.class);
        return provider == null ? null : provider.getProvider();
    }

    public Integer getPoints(Player player) {
        Object api = pointsApi();
        if (api == null) {
            return null;
        }
        try {
            return (Integer) api.getClass().getMethod("look", UUID.class).invoke(api, player.getUniqueId());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("读取 PlayerPoints 点数失败", e);
        }
    }

    public void setPoints(Player player, int target) {
        Object api = pointsApi();
        if (api == null) {
            return;
        }
        try {
            api.getClass().getMethod("set", UUID.class, int.class).invoke(api, player.getUniqueId(), target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("设置 PlayerPoints 点数失败", e);
        }
    }

    private Object pointsApi() {
        Plugin points = Bukkit.getPluginManager().getPlugin("PlayerPoints");
        if (!plugin.getConfig().getBoolean("sync.points", false) || points == null || !points.isEnabled()) {
            return null;
        }
        try {
            return points.getClass().getMethod("getAPI").invoke(points);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("无法使用 PlayerPoints 接口", e);
        }
    }
}
