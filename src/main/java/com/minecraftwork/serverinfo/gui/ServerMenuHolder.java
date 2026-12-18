package com.minecraftwork.serverinfo.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;

/**
 * 箱子菜单的 InventoryHolder。
 *
 * <p>用它来识别 "这个箱子是本插件的菜单" 以及它属于哪一级、哪一页、哪个条目,
 * 比比较标题字符串可靠得多。</p>
 */
public final class ServerMenuHolder implements InventoryHolder {

    private final MenuType type;
    private final int page;
    private final String context;
    private final Map<Integer, MenuAction> actions = new HashMap<>();

    private Inventory inventory;

    public ServerMenuHolder(MenuType type, int page, String context) {
        this.type = type;
        this.page = page;
        this.context = context;
    }

    void attach(Inventory inventory) {
        this.inventory = inventory;
    }

    public MenuType type() {
        return type;
    }

    public int page() {
        return page;
    }

    /** 三级详情页的对象名(世界名/玩家名/插件名/磁盘名),其余为 null。 */
    public String context() {
        return context;
    }

    void action(int slot, MenuAction action) {
        if (action != null) {
            actions.put(slot, action);
        }
    }

    public MenuAction action(int slot) {
        return actions.get(slot);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
