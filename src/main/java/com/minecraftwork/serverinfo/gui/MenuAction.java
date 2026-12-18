package com.minecraftwork.serverinfo.gui;

import org.bukkit.entity.Player;

/** 一次菜单点击要执行的动作。 */
@FunctionalInterface
public interface MenuAction {

    void click(Player player, ServerMenuHolder holder);
}
