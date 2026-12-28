package com.Jinkra.ServerSync.Data;

import com.Jinkra.ServerSync.Hook.CurrencyHook;
import org.bukkit.GameMode;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 一名玩家的全部同步数据。字段为 null 表示没有这项数据。
 */
public final class PlayerData {

    private static final int FORMAT = 1;

    private ItemStack[] inventory;
    private int heldSlot;
    /** 保存时在光标和合成格里的物品，加载时放回背包 */
    private ItemStack[] loose = new ItemStack[0];
    private ItemStack[] enderChest;
    private Experience experience;
    private Health health;
    private List<Effect> effects;
    private String gameMode;
    private Double money;
    private Integer points;

    /** 死亡后、重生前的经验：玩家身上仍是旧值，必须按重生后的值保存 */
    public static final class Experience {
        final int level;
        final float progress;
        final int total;

        public Experience(int level, float progress, int total) {
            this.level = level;
            this.progress = progress;
            this.total = total;
        }
    }

    private static final class Health {
        /** 小于 0 表示满血 */
        double health;
        int food;
        float saturation;
        float exhaustion;
    }

    private static final class Effect {
        String type;
        int duration;
        int amplifier;
        boolean ambient;
        boolean particles;
        boolean icon;
    }

    /**
     * 读取玩家当前数据。
     *
     * @param previous 上次加载的数据，没有启用同步的项目沿用其中的值
     */
    public static PlayerData capture(Player player, ConfigurationSection sync, CurrencyHook currency,
                                     PlayerData previous, Experience afterDeath) {
        PlayerData old = previous == null ? new PlayerData() : previous;
        PlayerData data = new PlayerData();
        boolean dead = player.isDead();

        if (sync.getBoolean("inventory", true)) {
            data.inventory = player.getInventory().getContents();
            data.heldSlot = player.getInventory().getHeldItemSlot();
            data.loose = looseItems(player, false);
        } else {
            data.inventory = old.inventory;
            data.heldSlot = old.heldSlot;
            data.loose = old.loose;
        }
        data.enderChest = sync.getBoolean("ender-chest", true) ? player.getEnderChest().getContents() : old.enderChest;
        if (!sync.getBoolean("experience", true)) {
            data.experience = old.experience;
        } else if (dead && afterDeath != null) {
            data.experience = afterDeath;
        } else {
            data.experience = new Experience(player.getLevel(), player.getExp(), player.getTotalExperience());
        }
        if (sync.getBoolean("health", true)) {
            data.health = new Health();
            data.health.health = dead ? -1 : player.getHealth();
            data.health.food = dead ? 20 : player.getFoodLevel();
            data.health.saturation = dead ? 5 : player.getSaturation();
            data.health.exhaustion = dead ? 0 : player.getExhaustion();
        } else {
            data.health = old.health;
        }
        if (sync.getBoolean("potion-effects", true)) {
            data.effects = new ArrayList<>();
            if (!dead) {
                for (PotionEffect potion : player.getActivePotionEffects()) {
                    Effect effect = new Effect();
                    effect.type = potion.getType().getName();
                    effect.duration = potion.getDuration();
                    effect.amplifier = potion.getAmplifier();
                    effect.ambient = potion.isAmbient();
                    effect.particles = potion.hasParticles();
                    effect.icon = potion.hasIcon();
                    data.effects.add(effect);
                }
            }
        } else {
            data.effects = old.effects;
        }
        data.gameMode = sync.getBoolean("game-mode", false) ? player.getGameMode().name() : old.gameMode;
        Double balance = currency.getMoney(player);
        data.money = balance == null ? old.money : balance;
        Integer amount = currency.getPoints(player);
        data.points = amount == null ? old.points : amount;
        return data;
    }

    /** 退出前把光标和合成格里的物品收回背包，放不下的掉在脚下。 */
    public static void collectLooseItems(Player player) {
        for (ItemStack item : looseItems(player, true)) {
            give(player, item);
        }
    }

    private static ItemStack[] looseItems(Player player, boolean take) {
        List<ItemStack> items = new ArrayList<>();
        ItemStack cursor = player.getItemOnCursor();
        // 创造模式的光标由客户端决定，不是真实存在的物品
        if (!ItemCodec.isEmpty(cursor) && player.getGameMode() != GameMode.CREATIVE) {
            items.add(cursor.clone());
            if (take) {
                player.setItemOnCursor(null);
            }
        }
        InventoryView view = player.getOpenInventory();
        Inventory top = view.getTopInventory();
        if (holdsPlayerItems(top.getType())) {
            for (int slot = 0; slot < top.getSize(); slot++) {
                ItemStack item = view.getSlotType(slot) == InventoryType.SlotType.RESULT ? null : top.getItem(slot);
                if (!ItemCodec.isEmpty(item)) {
                    items.add(item.clone());
                    if (take) {
                        top.setItem(slot, null);
                    }
                }
            }
        }
        return items.toArray(new ItemStack[0]);
    }

    /** 关闭界面时会把物品还给玩家的界面 */
    private static boolean holdsPlayerItems(InventoryType type) {
        switch (type.name()) {
            case "CRAFTING":
            case "WORKBENCH":
            case "ANVIL":
            case "ENCHANTING":
            case "GRINDSTONE":
            case "SMITHING":
            case "SMITHING_NEW":
            case "LOOM":
            case "CARTOGRAPHY":
            case "STONECUTTER":
            case "MERCHANT":
                return true;
            default:
                return false;
        }
    }

    /** 覆盖到玩家身上，没有启用同步的项目不动。 */
    public void apply(Player player, ConfigurationSection sync, CurrencyHook currency) {
        if (player.isDead()) {
            player.spigot().respawn();
        }
        if (inventory != null && sync.getBoolean("inventory", true)) {
            looseItems(player, true); // 光标和合成格里的旧物品也属于被覆盖的内容
        }
        player.closeInventory();

        // 先改经济：这一步可能被经济插件拒绝，失败时还没有动过物品
        if (money != null) {
            currency.setMoney(player, money);
        }
        if (points != null) {
            currency.setPoints(player, points);
        }

        List<ItemStack> overflow = new ArrayList<>();
        if (inventory != null && sync.getBoolean("inventory", true)) {
            fill(player.getInventory(), inventory, overflow);
            player.getInventory().setHeldItemSlot(heldSlot);
            for (ItemStack item : loose) {
                overflow.add(item);
            }
        }
        if (enderChest != null && sync.getBoolean("ender-chest", true)) {
            fill(player.getEnderChest(), enderChest, overflow);
        }
        for (ItemStack item : overflow) {
            give(player, item);
        }

        if (gameMode != null && sync.getBoolean("game-mode", false)) {
            player.setGameMode(GameMode.valueOf(gameMode));
        }
        if (experience != null && sync.getBoolean("experience", true)) {
            player.setTotalExperience(experience.total);
            player.setLevel(experience.level);
            player.setExp(Math.max(0, Math.min(1, experience.progress)));
        }
        if (effects != null && sync.getBoolean("potion-effects", true)) {
            for (PotionEffect current : player.getActivePotionEffects()) {
                player.removePotionEffect(current.getType());
            }
            for (Effect effect : effects) {
                PotionEffectType type = PotionEffectType.getByName(effect.type);
                if (type != null) {
                    player.addPotionEffect(new PotionEffect(type, effect.duration, effect.amplifier,
                            effect.ambient, effect.particles, effect.icon));
                }
            }
        }
        if (health != null && sync.getBoolean("health", true)) {
            double max = player.getMaxHealth();
            player.setHealth(health.health < 0 ? max : Math.max(1, Math.min(max, health.health)));
            player.setFoodLevel(health.food);
            player.setSaturation(health.saturation);
            player.setExhaustion(health.exhaustion);
        }
        player.updateInventory();
    }

    private static void fill(Inventory target, ItemStack[] items, List<ItemStack> overflow) {
        target.clear();
        for (int slot = 0; slot < items.length; slot++) {
            if (ItemCodec.isEmpty(items[slot])) {
                continue;
            }
            if (slot < target.getSize()) {
                target.setItem(slot, items[slot]);
            } else {
                overflow.add(items[slot]);
            }
        }
    }

    private static void give(Player player, ItemStack item) {
        for (ItemStack rest : player.getInventory().addItem(item).values()) {
            player.getWorld().dropItem(player.getLocation(), rest);
        }
    }

    public boolean hasItems() {
        return any(inventory) || any(enderChest) || any(loose);
    }

    private static boolean any(ItemStack[] items) {
        if (items != null) {
            for (ItemStack item : items) {
                if (!ItemCodec.isEmpty(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    public byte[] encode() throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(buffer))) {
            out.writeByte(FORMAT);
            if (present(out, inventory)) {
                ItemCodec.write(out, inventory);
                out.writeByte(heldSlot);
                ItemCodec.write(out, loose);
            }
            if (present(out, enderChest)) {
                ItemCodec.write(out, enderChest);
            }
            if (present(out, experience)) {
                out.writeInt(experience.level);
                out.writeFloat(experience.progress);
                out.writeInt(experience.total);
            }
            if (present(out, health)) {
                out.writeDouble(health.health);
                out.writeInt(health.food);
                out.writeFloat(health.saturation);
                out.writeFloat(health.exhaustion);
            }
            if (present(out, effects)) {
                out.writeInt(effects.size());
                for (Effect effect : effects) {
                    out.writeUTF(effect.type);
                    out.writeInt(effect.duration);
                    out.writeInt(effect.amplifier);
                    out.writeBoolean(effect.ambient);
                    out.writeBoolean(effect.particles);
                    out.writeBoolean(effect.icon);
                }
            }
            if (present(out, gameMode)) {
                out.writeUTF(gameMode);
            }
            if (present(out, money)) {
                out.writeDouble(money);
            }
            if (present(out, points)) {
                out.writeInt(points);
            }
        }
        return buffer.toByteArray();
    }

    private static boolean present(DataOutputStream out, Object value) throws IOException {
        out.writeBoolean(value != null);
        return value != null;
    }

    public static PlayerData decode(byte[] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(bytes)))) {
            int format = in.readByte();
            if (format != FORMAT) {
                throw new IOException("数据格式 " + format + " 比当前插件新，请更新这台子服的插件");
            }
            PlayerData data = new PlayerData();
            if (in.readBoolean()) {
                data.inventory = ItemCodec.read(in);
                data.heldSlot = in.readByte();
                data.loose = ItemCodec.read(in);
            }
            if (in.readBoolean()) {
                data.enderChest = ItemCodec.read(in);
            }
            if (in.readBoolean()) {
                data.experience = new Experience(in.readInt(), in.readFloat(), in.readInt());
            }
            if (in.readBoolean()) {
                data.health = new Health();
                data.health.health = in.readDouble();
                data.health.food = in.readInt();
                data.health.saturation = in.readFloat();
                data.health.exhaustion = in.readFloat();
            }
            if (in.readBoolean()) {
                int count = in.readInt();
                data.effects = new ArrayList<>();
                for (int i = 0; i < count; i++) {
                    Effect effect = new Effect();
                    effect.type = in.readUTF();
                    effect.duration = in.readInt();
                    effect.amplifier = in.readInt();
                    effect.ambient = in.readBoolean();
                    effect.particles = in.readBoolean();
                    effect.icon = in.readBoolean();
                    data.effects.add(effect);
                }
            }
            if (in.readBoolean()) {
                data.gameMode = in.readUTF();
            }
            if (in.readBoolean()) {
                data.money = in.readDouble();
            }
            if (in.readBoolean()) {
                data.points = in.readInt();
            }
            return data;
        }
    }
}
