package com.minecraftwork.serverinfo;

import com.minecraftwork.serverinfo.command.ServerCommand;
import com.minecraftwork.serverinfo.command.ServerGuiCommand;
import com.minecraftwork.serverinfo.gui.MenuListener;
import com.minecraftwork.serverinfo.gui.MenuManager;
import com.minecraftwork.serverinfo.util.HardwareSampler;
import com.minecraftwork.serverinfo.util.Lang;
import com.minecraftwork.serverinfo.util.Messages;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * ServerInfo 主类。
 *
 * <p>以 {@code /server} 为指令主体,提供服务器状态、TPS、内存、世界、
 * 玩家以及宿主机硬件信息的查询。</p>
 */
public final class ServerInfoPlugin extends JavaPlugin {

    private Lang lang;
    private Messages messages;
    private HardwareSampler sampler;
    private MenuManager menuManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        // 多语言必须在 Messages 之前就绪:消息发送时要按 player 的语言渲染
        this.lang = new Lang(this);
        this.lang.load();

        this.messages = new Messages(this);
        this.sampler = new HardwareSampler(this);
        this.sampler.start();
        this.menuManager = new MenuManager(this);

        ServerCommand executor = new ServerCommand(this);
        PluginCommand command = getCommand("server");
        if (command == null) {
            getLogger().severe("无法注册 /server 指令,插件将被禁用。");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        command.setExecutor(executor);
        command.setTabCompleter(executor);

        ServerGuiCommand guiExecutor = new ServerGuiCommand(this);
        PluginCommand guiCommand = getCommand("servergui");
        if (guiCommand != null) {
            guiCommand.setExecutor(guiExecutor);
            guiCommand.setTabCompleter(guiExecutor);
        }

        getServer().getPluginManager().registerEvents(new MenuListener(this), this);

        getLogger().info("ServerInfo v" + getDescription().getVersion()
                + " 已启用,/server help 查看指令,/servergui 打开菜单。");
    }

    @Override
    public void onDisable() {
        if (sampler != null) {
            sampler.stop();
        }
        if (lang != null) {
            lang.save();
        }
    }

    public Messages messages() {
        return messages;
    }

    public Lang lang() {
        return lang;
    }

    public HardwareSampler sampler() {
        return sampler;
    }

    public MenuManager menuManager() {
        return menuManager;
    }

    /** 重载配置与采样任务。 */
    public void reloadEverything() {
        reloadConfig();
        if (lang != null) {
            lang.load();
        }
        if (sampler != null) {
            sampler.restart();
        }
    }

    /** 配置中的字符串参数。 */
    public String setting(String path, String fallback) {
        return getConfig().getString(path, fallback);
    }

    public boolean setting(String path, boolean fallback) {
        return getConfig().getBoolean(path, fallback);
    }

    public int setting(String path, int fallback) {
        return getConfig().getInt(path, fallback);
    }
}
