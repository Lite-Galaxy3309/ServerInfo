package com.minecraftwork.serverinfo.command;

import com.minecraftwork.serverinfo.ServerInfoPlugin;
import com.minecraftwork.serverinfo.gui.MenuType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * {@code /servergui} 指令:玩家直接进入箱子菜单。
 *
 * <p>可带一个参数直接跳到某个分类,例如 {@code /servergui hardware}。</p>
 */
public final class ServerGuiCommand implements CommandExecutor, TabCompleter {

    private final ServerInfoPlugin plugin;

    public ServerGuiCommand(ServerInfoPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().sendPrefixed(sender, "messages.player-only");
            return true;
        }
        if (!player.hasPermission("serverinfo.gui")) {
            plugin.messages().sendPrefixed(player, "messages.no-permission");
            return true;
        }

        MenuType type = MenuType.MAIN;
        if (args.length > 0) {
            MenuType parsed = MenuType.byName(args[0]);
            if (parsed == null) {
                plugin.messages().sendPrefixed(player, "messages.unknown-subcommand", "input", args[0]);
                return true;
            }
            type = parsed;
        }
        plugin.menuManager().open(player, type, 0, null);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length != 1) {
            return Collections.emptyList();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (MenuType type : MenuType.values()) {
            if (type.needsContext() || !type.titleKey().startsWith(prefix)) {
                continue;
            }
            result.add(type.titleKey());
        }
        Collections.sort(result);
        return result;
    }
}
