package com.minecraftwork.serverinfo.gui;

import com.minecraftwork.serverinfo.ServerInfoPlugin;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

/** 菜单点击处理:拦截一切拿取/移动物品的行为,只让我们自己的按钮生效。 */
public final class MenuListener implements Listener {

    private final ServerInfoPlugin plugin;

    public MenuListener(ServerInfoPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onInventoryClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof ServerMenuHolder holder)) {
            return;
        }
        // 菜单里的任何物品都不允许被拿走(包括 Shift 点击、数字键换位)
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= top.getSize()) {
            // 点击的是自己背包,直接忽略
            return;
        }
        MenuAction action = holder.action(slot);
        if (action == null) {
            return;
        }
        if (plugin.setting("gui.play-sounds", true)) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6F, 1.5F);
        }
        try {
            action.click(player, holder);
        } catch (Throwable throwable) {
            plugin.getLogger().warning("处理菜单点击时出错: " + throwable);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ServerMenuHolder) {
            event.setCancelled(true);
        }
    }
}
