package com.Jinkra.ServerSync.Data;

import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;

/**
 * 物品与字节互转。Paper 用自带的完整序列化（保留全部数据，旧版本物品可以升级），Spigot 用 Bukkit 序列化。
 * 任何物品读不出来都会抛出异常，由调用方中止加载，不会悄悄丢掉。
 */
final class ItemCodec {

    private static final int EMPTY = 0;
    private static final int PAPER = 1;
    private static final int BUKKIT = 2;

    private static final Method SERIALIZE = find("serializeAsBytes");
    private static final Method DESERIALIZE = find("deserializeBytes", byte[].class);

    private ItemCodec() {
    }

    private static Method find(String name, Class<?>... parameters) {
        try {
            return ItemStack.class.getMethod(name, parameters);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    static boolean isEmpty(ItemStack item) {
        return item == null || item.getAmount() <= 0 || item.getType().name().endsWith("AIR");
    }

    static void write(DataOutputStream out, ItemStack[] items) throws IOException {
        out.writeInt(items.length);
        for (ItemStack item : items) {
            if (isEmpty(item)) {
                out.writeByte(EMPTY);
                continue;
            }
            byte[] bytes;
            if (SERIALIZE != null) {
                out.writeByte(PAPER);
                try {
                    bytes = (byte[]) SERIALIZE.invoke(item);
                } catch (ReflectiveOperationException e) {
                    throw new IOException("无法保存物品 " + item.getType(), e);
                }
            } else {
                out.writeByte(BUKKIT);
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                try (BukkitObjectOutputStream objects = new BukkitObjectOutputStream(buffer)) {
                    objects.writeObject(item);
                }
                bytes = buffer.toByteArray();
            }
            out.writeInt(bytes.length);
            out.write(bytes);
        }
    }

    static ItemStack[] read(DataInputStream in) throws IOException {
        ItemStack[] items = new ItemStack[in.readInt()];
        for (int i = 0; i < items.length; i++) {
            int kind = in.readByte();
            if (kind == EMPTY) {
                continue;
            }
            byte[] bytes = new byte[in.readInt()];
            in.readFully(bytes);
            try {
                if (kind == PAPER) {
                    if (DESERIALIZE == null) {
                        throw new IOException("物品由 Paper 保存，当前服务端无法读取，请让所有子服都使用 Paper");
                    }
                    items[i] = (ItemStack) DESERIALIZE.invoke(null, (Object) bytes);
                } else {
                    try (BukkitObjectInputStream objects = new BukkitObjectInputStream(new ByteArrayInputStream(bytes))) {
                        items[i] = (ItemStack) objects.readObject();
                    }
                }
            } catch (ReflectiveOperationException e) {
                throw new IOException("无法读取物品，请确认各子服的 Minecraft 版本一致", e);
            }
            if (isEmpty(items[i])) {
                throw new IOException("读取到无法识别的物品，请确认各子服的 Minecraft 版本一致");
            }
        }
        return items;
    }
}
