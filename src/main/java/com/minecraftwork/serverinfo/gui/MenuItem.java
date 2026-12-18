package com.minecraftwork.serverinfo.gui;

import org.bukkit.inventory.ItemStack;

/**
 * 菜单中的一个格子。
 *
 * @param slot   所在槽位
 * @param item   展示的物品
 * @param action 点击动作,为 null 表示只是展示、点不动
 */
public record MenuItem(int slot, ItemStack item, MenuAction action) {

    public static MenuItem of(int slot, ItemStack item) {
        return new MenuItem(slot, item, null);
    }

    public static MenuItem of(int slot, ItemStack item, MenuAction action) {
        return new MenuItem(slot, item, action);
    }
}
