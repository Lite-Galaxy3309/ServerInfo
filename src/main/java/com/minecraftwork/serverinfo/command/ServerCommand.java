package com.minecraftwork.serverinfo.command;

import com.minecraftwork.serverinfo.ServerInfoPlugin;
import com.minecraftwork.serverinfo.util.FormatUtil;
import com.minecraftwork.serverinfo.util.HardwareInfo;
import com.minecraftwork.serverinfo.gui.MenuType;
import com.minecraftwork.serverinfo.util.Messages;
import com.minecraftwork.serverinfo.util.ServerStats;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.management.ClassLoadingMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * {@code /server} 指令实现。
 *
 * <p>子指令: status / tps / memory / hardware / worlds / players / plugins /
 * uptime / info / lang / reload / help。</p>
 *
 * <p>所有输出都先按发送者(sender)的语言翻译再发送,所以控制台与每名玩家
 * 可以各自看到自己选择的语言。</p>
 */
public final class ServerCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of(
            "help", "status", "tps", "memory", "hardware",
            "worlds", "players", "plugins", "uptime", "info", "gui", "lang", "reload");

    private final ServerInfoPlugin plugin;

    public ServerCommand(ServerInfoPlugin plugin) {
        this.plugin = plugin;
    }

    private Messages msg() {
        return plugin.messages();
    }

    // ------------------------------------------------------------- 指令分发

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "status" : normalize(args[0]);
        String node = permissionFor(sub);
        if (sub == null || node == null) {
            msg().sendPrefixed(sender, "messages.unknown-subcommand", "input", args.length == 0 ? "" : args[0]);
            return true;
        }
        if (!sender.hasPermission(node)) {
            msg().sendPrefixed(sender, "messages.no-permission");
            return true;
        }

        String target = args.length > 1 ? args[1] : null;
        switch (sub) {
            case "status" -> sendOverview(sender);
            case "tps" -> sendTps(sender);
            case "memory" -> sendMemory(sender);
            case "hardware" -> sendHardware(sender);
            case "worlds" -> sendWorlds(sender, target);
            case "players" -> sendPlayers(sender, target);
            case "plugins" -> sendPlugins(sender);
            case "uptime" -> sendUptime(sender);
            case "info" -> sendInfo(sender);
            case "gui" -> openGui(sender);
            case "lang" -> language(sender, args);
            case "reload" -> reload(sender);
            default -> sendHelp(sender, label);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> result = new ArrayList<>();
            for (String sub : SUBCOMMANDS) {
                String node = permissionFor(sub);
                if (node != null && sender.hasPermission(node) && sub.startsWith(prefix)) {
                    result.add(sub);
                }
            }
            Collections.sort(result);
            return result;
        }
        if (args.length == 2) {
            String sub = normalize(args[0]);
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> result = new ArrayList<>();
            if ("worlds".equals(sub)) {
                for (World world : Bukkit.getWorlds()) {
                    if (world.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                        result.add(world.getName());
                    }
                }
            } else if ("players".equals(sub)) {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                        result.add(player.getName());
                    }
                }
            } else if ("lang".equals(sub)) {
                for (String mode : List.of("zh", "en", "both")) {
                    if (mode.startsWith(prefix)) {
                        result.add(mode);
                    }
                }
            }
            Collections.sort(result);
            return result;
        }
        return Collections.emptyList();
    }

    private static String normalize(String input) {
        if (input == null) {
            return null;
        }
        return switch (input.toLowerCase(Locale.ROOT)) {
            case "status", "overview", "st", "s", "info2" -> "status";
            case "tps", "tick", "ticks" -> "tps";
            case "memory", "mem", "ram", "jvm" -> "memory";
            case "hardware", "hw", "system", "sys", "cpu", "machine" -> "hardware";
            case "worlds", "world", "chunk", "chunks" -> "worlds";
            case "players", "player", "list", "who", "online" -> "players";
            case "plugins", "plugin", "pl", "plist" -> "plugins";
            case "uptime", "up", "runtime" -> "uptime";
            case "info", "about", "version", "ver" -> "info";
            case "gui", "menu", "panel", "chest", "box" -> "gui";
            case "lang", "language" -> "lang";
            case "reload", "rl" -> "reload";
            case "help", "?", "h" -> "help";
            default -> null;
        };
    }

    private static String permissionFor(String sub) {
        if (sub == null) {
            return null;
        }
        return switch (sub) {
            case "hardware", "memory" -> "serverinfo.hardware";
            case "gui" -> "serverinfo.gui";
            case "reload" -> "serverinfo.reload";
            default -> "serverinfo.use";
        };
    }

    // ------------------------------------------------------------- 输出工具

    /** 板块标题;{@code title} 里可以带 {} 占位符。 */
    private void header(CommandSender sender, String title, Object... args) {
        // 标题是一个「中文标签」,先单独翻译再拼进 header 模板 ——
        // 拼完再查表的话键里会混进标题,永远查不到。
        String template = msg().raw("messages.header")
                .replace("{title}", plugin.lang().get(sender, title));
        msg().send(sender, plugin.lang().get(sender, template, args));
    }

    private void footer(CommandSender sender) {
        msg().send(sender, msg().raw("messages.footer"));
    }

    /** 输出一行;模板里的 {} 按顺序填参。 */
    private void line(CommandSender sender, String template, Object... args) {
        msg().send(sender, plugin.lang().get(sender, template, args));
    }

    /**
     * 输出 "名称 » 数值" 一行。
     *
     * <p>先用 config 的 {@code messages.line-format} 拼出整行模板,再按发送者的
     * 语言整行翻译 —— 这样双语模式下中英文各自完整,而不是把标签和数值拆开翻。</p>
     *
     * <p>{@code key} 与 {@code valueTemplate} 都可以带 {} 占位符,参数按出现顺序填。</p>
     */
    private void kv(CommandSender sender, String key, String valueTemplate, Object... args) {
        // key 与 value 都是中文标签/中文模板,各自先翻译再拼进 line-format。
        // 词典里的键是「标签 + &8» + 值模板」同时带 {} 的形式,所以两边都要先翻。
        String template = msg().raw("messages.line-format")
                .replace("{key}", plugin.lang().get(sender, key))
                .replace("{value}", plugin.lang().get(sender, valueTemplate));
        msg().send(sender, plugin.lang().get(sender, template, args));
    }

    private String bar(double ratio) {
        return FormatUtil.ratioBar(ratio,
                plugin.setting("settings.bar-width", 10),
                plugin.setting("settings.unicode-bar", true));
    }

    private String dateFormat() {
        return plugin.setting("settings.date-format", "yyyy-MM-dd HH:mm:ss");
    }

    private String timeZone() {
        return plugin.setting("settings.time-zone", "Asia/Shanghai");
    }

    private static String property(String key) {
        return System.getProperty(key, "N/A");
    }

    // ------------------------------------------------------- 1. 服务器总览

    private void sendOverview(CommandSender sender) {
        header(sender, "服务器状态");

        String bukkitVersion = Bukkit.getBukkitVersion();
        kv(sender, "服务端", "{} &7(&f{}&7)", Bukkit.getName(), ServerStats.minecraftVersion());
        kv(sender, "版本", "{}", bukkitVersion);
        kv(sender, "在线玩家", "&a{}&7/&f{}", Bukkit.getOnlinePlayers().size(), Bukkit.getMaxPlayers());
        kv(sender, "TPS", "{} &8(1/5/15 分钟)", ServerStats.tpsText(ServerStats.tps()));

        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        long max = runtime.maxMemory();
        double memoryRatio = max > 0L ? used / (double) max : -1.0D;
        kv(sender, "堆内存", "{} &7/ &f{} &8{} {}{}", FormatUtil.bytes(used), FormatUtil.bytes(max),
                bar(memoryRatio), FormatUtil.ratioColor(memoryRatio), FormatUtil.percent(memoryRatio));

        double system = plugin.sampler().systemCpuLoad();
        double process = plugin.sampler().processCpuLoad();
        kv(sender, "CPU 占用", "&7系统 {}{} &7进程 {}{} &8({} 核心)",
                FormatUtil.ratioColor(system), FormatUtil.percent(system),
                FormatUtil.ratioColor(process), FormatUtil.percent(process),
                Runtime.getRuntime().availableProcessors());

        long uptime = ManagementFactory.getRuntimeMXBean().getUptime();
        kv(sender, "运行时间", "{} &7(启动于 &f{}&7)", FormatUtil.duration(sender, uptime),
                FormatUtil.dateTime(System.currentTimeMillis() - uptime, dateFormat(), timeZone()));

        long[] totals = ServerStats.worldTotals();
        kv(sender, "世界概况", "{} &7个世界 &8| &7区块 &f{} &8| &7实体 &f{} &8| &7插件 &f{}",
                Bukkit.getWorlds().size(), FormatUtil.count(totals[0]), FormatUtil.count(totals[1]),
                Bukkit.getPluginManager().getPlugins().length);

        kv(sender, "负载评估", "{}", ServerStats.tpsStatus(ServerStats.tps()));
        footer(sender);
    }

    // ----------------------------------------------------------- 2. TPS 负载

    private void sendTps(CommandSender sender) {
        header(sender, "TPS 与服务器负载");

        double[] tps = ServerStats.tps();
        if (tps == null || tps.length < 3) {
            kv(sender, "TPS", "&7当前服务端不支持 TPS 查询 (需要 Paper)");
        } else {
            kv(sender, "1 分钟", "{} &8{}", FormatUtil.tps(tps[0]), bar(tps[0] / 20.0D));
            kv(sender, "5 分钟", "{} &8{}", FormatUtil.tps(tps[1]), bar(tps[1] / 20.0D));
            kv(sender, "15 分钟", "{} &8{}", FormatUtil.tps(tps[2]), bar(tps[2] / 20.0D));
        }

        double tickTime = ServerStats.averageTickTime();
        if (tickTime < 0.0D) {
            kv(sender, "平均 Tick 耗时", "&7N/A");
        } else {
            kv(sender, "平均 Tick 耗时", "{} &8(目标 50.00 ms)",
                    FormatUtil.tickColor(tickTime) + String.format(Locale.ROOT, "%.2f ms", tickTime));
        }

        double system = plugin.sampler().systemCpuLoad();
        double process = plugin.sampler().processCpuLoad();
        kv(sender, "CPU 占用", "&7系统 {}{} &8| &7进程 {}{}",
                FormatUtil.ratioColor(system), FormatUtil.percent(system),
                FormatUtil.ratioColor(process), FormatUtil.percent(process));
        kv(sender, "负载均值", "{}", loadText(sender));

        long[] totals = ServerStats.worldTotals();
        kv(sender, "区块 / 实体", "{} &7区块 &8| &f{} &7实体 (其中生物 &f{}&7)",
                FormatUtil.count(totals[0]), FormatUtil.count(totals[1]), FormatUtil.count(totals[2]));

        Collection<? extends Player> players = Bukkit.getOnlinePlayers();
        if (!players.isEmpty()) {
            double averagePing = players.stream().mapToInt(Player::getPing).average().orElse(0.0D);
            int worst = players.stream().mapToInt(Player::getPing).max().orElse(0);
            kv(sender, "在线玩家", "{} &7平均延迟 {}{} &7最高 {}{} ms",
                    players.size(),
                    FormatUtil.pingColor((int) averagePing), String.format(Locale.ROOT, "%.0f ms", averagePing),
                    FormatUtil.pingColor(worst), worst);
        } else {
            kv(sender, "在线玩家", "&70 人");
        }
        kv(sender, "状态评估", "{}", ServerStats.tpsStatus(tps));
        footer(sender);
    }

    // --------------------------------------------------------- 3. 内存与 JVM

    private void sendMemory(CommandSender sender) {
        header(sender, "内存与 JVM");

        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        MemoryUsage heap = memory.getHeapMemoryUsage();
        long used = heap.getUsed();
        long max = heap.getMax() > 0L ? heap.getMax() : heap.getCommitted();
        double ratio = max > 0L ? used / (double) max : -1.0D;
        kv(sender, "堆内存", "{} &7/ &f{} &8{} {}{}", FormatUtil.bytes(used), FormatUtil.bytes(max),
                bar(ratio), FormatUtil.ratioColor(ratio), FormatUtil.percent(ratio));
        kv(sender, "已提交 / 初始", "{} &7/ &f{}",
                FormatUtil.bytes(heap.getCommitted()), FormatUtil.bytes(heap.getInit()));

        MemoryUsage nonHeap = memory.getNonHeapMemoryUsage();
        kv(sender, "非堆内存", "{} &7(元空间、代码缓存等)", FormatUtil.bytes(nonHeap.getUsed()));
        kv(sender, "待回收对象", "{}", FormatUtil.count(memory.getObjectPendingFinalizationCount()));

        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() != MemoryType.HEAP) {
                continue;
            }
            MemoryUsage usage = pool.getUsage();
            if (usage == null) {
                continue;
            }
            long poolMax = usage.getMax() > 0L ? usage.getMax() : usage.getCommitted();
            double poolRatio = poolMax > 0L ? usage.getUsed() / (double) poolMax : -1.0D;
            line(sender, "&7内存池 {} &8» &f{} &7/ &f{} {}{}", pool.getName(),
                    FormatUtil.bytes(usage.getUsed()), FormatUtil.bytes(poolMax),
                    FormatUtil.ratioColor(poolRatio), FormatUtil.percent(poolRatio));
        }

        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            long count = gc.getCollectionCount();
            long time = gc.getCollectionTime();
            String timeText = time < 0L ? "N/A" : FormatUtil.duration(sender, time);
            if (count < 0L) {
                line(sender, "&7GC {} &8» &fN/A &7累计耗时 &f{}", gc.getName(), timeText);
            } else {
                line(sender, "&7GC {} &8» &f{} 次 &7累计耗时 &f{}", gc.getName(),
                        FormatUtil.count(count), timeText);
            }
        }

        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        kv(sender, "线程", "{} &7当前 &8| &f{} &7峰值 &8| &f{} &7守护",
                threads.getThreadCount(), threads.getPeakThreadCount(), threads.getDaemonThreadCount());

        ClassLoadingMXBean classes = ManagementFactory.getClassLoadingMXBean();
        kv(sender, "类加载", "{} &7已加载 &8| &f{} &7累计 &8| &f{} &7卸载",
                FormatUtil.count(classes.getLoadedClassCount()),
                FormatUtil.count(classes.getTotalLoadedClassCount()),
                FormatUtil.count(classes.getUnloadedClassCount()));

        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        kv(sender, "JVM", "{} &7{} &8({})",
                property("java.vm.name"), property("java.vm.version"), property("java.version"));
        kv(sender, "JVM 运行时间", "{}", FormatUtil.duration(sender, runtime.getUptime()));
        footer(sender);
    }

    // ------------------------------------------------------------ 4. 硬件信息

    private void sendHardware(CommandSender sender) {
        header(sender, "硬件与系统信息");

        kv(sender, "操作系统", "{} {} &8({})",
                HardwareInfo.osName(), HardwareInfo.osVersion(), HardwareInfo.osArch());
        kv(sender, "处理器", "{}", HardwareInfo.cpuModel());
        String vendor = HardwareInfo.cpuVendor();
        if (vendor != null && !vendor.isEmpty()) {
            kv(sender, "CPU 厂商", "{}", vendor);
        }
        String device = HardwareInfo.deviceModel();
        if (device != null && !device.isEmpty()) {
            kv(sender, "设备型号", "{}", device);
        }
        kv(sender, "逻辑核心", "{} &7个", Runtime.getRuntime().availableProcessors());

        double system = plugin.sampler().systemCpuLoad();
        double process = plugin.sampler().processCpuLoad();
        kv(sender, "CPU 占用", "{}{} &7整机 &8| {}{} &7服务端进程 &8{}",
                FormatUtil.ratioColor(system), FormatUtil.percent(system),
                FormatUtil.ratioColor(process), FormatUtil.percent(process), bar(system));
        kv(sender, "负载均值", "{}", loadText(sender));

        long[] memory = HardwareInfo.physicalMemory();
        if (memory != null) {
            double ratio = memory[1] / (double) memory[0];
            kv(sender, "物理内存", "{} &7/ &f{} &8{} {}{}",
                    FormatUtil.bytes(memory[1]), FormatUtil.bytes(memory[0]),
                    bar(ratio), FormatUtil.ratioColor(ratio), FormatUtil.percent(ratio));
        } else {
            kv(sender, "物理内存", "&7N/A");
        }

        long[] swap = HardwareInfo.swapMemory();
        if (swap != null) {
            double ratio = swap[1] / (double) swap[0];
            kv(sender, "交换空间", "{} &7/ &f{} {}{}",
                    FormatUtil.bytes(swap[1]), FormatUtil.bytes(swap[0]),
                    FormatUtil.ratioColor(ratio), FormatUtil.percent(ratio));
        }

        long committed = HardwareInfo.committedVirtualMemory();
        if (committed > 0L) {
            kv(sender, "虚拟内存提交", "{}", FormatUtil.bytes(committed));
        }

        List<HardwareInfo.DiskInfo> disks = HardwareInfo.disks();
        if (disks.isEmpty()) {
            kv(sender, "磁盘", "&7N/A");
        }
        for (HardwareInfo.DiskInfo disk : disks) {
            double ratio = disk.usedRatio();
            line(sender, "&7磁盘 {} &8» &f{} &7/ &f{} &8{} {}{} &7可用 &f{}", disk.name(),
                    FormatUtil.bytes(disk.used()), FormatUtil.bytes(disk.total()),
                    bar(ratio), FormatUtil.ratioColor(ratio), FormatUtil.percent(ratio),
                    FormatUtil.bytes(disk.usable()));
        }

        long systemUptime = HardwareInfo.systemUptime();
        if (systemUptime >= 0L) {
            kv(sender, "系统开机时长", "{}", FormatUtil.duration(sender, systemUptime));
        }

        kv(sender, "Java 运行时", "{} &7{}", property("java.version"), property("java.vendor"));
        kv(sender, "Java 路径", "{}", property("java.home"));
        List<String> arguments = ManagementFactory.getRuntimeMXBean().getInputArguments();
        if (!arguments.isEmpty()) {
            kv(sender, "JVM 参数", "&7{}", String.join(" ", arguments));
        }
        footer(sender);
    }

    // -------------------------------------------------------------- 5. 世界

    private void sendWorlds(CommandSender sender, String filter) {
        header(sender, "世界信息");

        List<World> worlds;
        if (filter != null) {
            World world = Bukkit.getWorld(filter);
            if (world == null) {
                msg().sendPrefixed(sender, "messages.world-not-found", "world", filter);
                return;
            }
            worlds = List.of(world);
        } else {
            worlds = Bukkit.getWorlds();
        }

        int totalChunks = 0;
        int totalEntities = 0;
        int totalPlayers = 0;
        for (World world : worlds) {
            int chunks = world.getLoadedChunks().length;
            int entities = world.getEntities().size();
            int players = world.getPlayers().size();
            totalChunks += chunks;
            totalEntities += entities;
            totalPlayers += players;

            line(sender, "&7{} &8» &f{} &7难度 &f{} &7玩家 &f{} &7实体 &f{}",
                    world.getName(),
                    ServerStats.environmentName(world.getEnvironment()),
                    ServerStats.difficultyName(world.getDifficulty().name()),
                    players, FormatUtil.count(entities));
            line(sender, "  &7区块 &f{} &7时间 &f{} &7天气 &f{}",
                    FormatUtil.count(chunks),
                    ServerStats.clock(sender, world.getTime()),
                    ServerStats.weather(world));
            line(sender, "  &7边界 &f{} &7出生点 &f{} &7种子 &f{}",
                    String.format(Locale.ROOT, "%.0f", world.getWorldBorder().getSize()),
                    world.getSpawnLocation().getBlockX() + ", "
                            + world.getSpawnLocation().getBlockY() + ", "
                            + world.getSpawnLocation().getBlockZ(),
                    world.getSeed());
        }

        if (worlds.size() > 1) {
            kv(sender, "合计", "{} &7个世界 &8| &7区块 &f{} &8| &7实体 &f{} &8| &7玩家 &f{}",
                    worlds.size(), FormatUtil.count(totalChunks),
                    FormatUtil.count(totalEntities), totalPlayers);
        }
        footer(sender);
    }

    // -------------------------------------------------------------- 6. 玩家

    private void sendPlayers(CommandSender sender, String filter) {
        Collection<? extends Player> online = Bukkit.getOnlinePlayers();
        List<Player> players = new ArrayList<>();
        for (Player player : online) {
            if (filter == null || player.getName().equalsIgnoreCase(filter)) {
                players.add(player);
            }
        }
        if (filter != null && players.isEmpty()) {
            msg().sendPrefixed(sender, "messages.player-not-found", "player", filter);
            return;
        }
        players.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));

        header(sender, "在线玩家 {}/{}", players.size(), Bukkit.getMaxPlayers());

        boolean showIp = plugin.setting("settings.show-player-ip", false)
                && sender.hasPermission("serverinfo.playerip");

        for (Player player : players) {
            double health = player.getHealth();
            line(sender, "&8» &f{} &7世界 &f{} &7模式 &f{} &7延迟 {}{}ms &7血量 {}{}{}{}",
                    player.getName(),
                    player.getWorld().getName(),
                    ServerStats.gameModeName(player.getGameMode()),
                    FormatUtil.pingColor(player.getPing()), player.getPing(),
                    FormatUtil.healthColor(health, 20.0D), String.format(Locale.ROOT, "%.1f", health),
                    player.isOp() ? " &7[&cOP&7]" : "",
                    showIp && player.getAddress() != null
                            ? " &7IP &f" + player.getAddress().getAddress().getHostAddress()
                            : "");
        }

        if (players.size() > 1) {
            double average = players.stream().mapToInt(Player::getPing).average().orElse(0.0D);
            kv(sender, "平均延迟", "{}{}",
                    FormatUtil.pingColor((int) average), String.format(Locale.ROOT, "%.0f ms", average));
        }
        footer(sender);
    }

    // -------------------------------------------------------------- 7. 插件

    private void sendPlugins(CommandSender sender) {
        Plugin[] installed = Bukkit.getPluginManager().getPlugins();
        header(sender, "插件列表 ({})", installed.length);

        List<Plugin> sorted = new ArrayList<>(List.of(installed));
        sorted.sort(Comparator.comparing(Plugin::getName, String.CASE_INSENSITIVE_ORDER));
        for (Plugin installedPlugin : sorted) {
            String version;
            try {
                version = installedPlugin.getDescription().getVersion();
            } catch (Throwable ignored) {
                version = "?";
            }
            line(sender, installedPlugin.isEnabled() ? "&a[启用] &f{} &7v{}" : "&c[禁用] &f{} &7v{}",
                    installedPlugin.getName(), version);
        }
        footer(sender);
    }

    // ------------------------------------------------------------ 8. 运行时间

    private void sendUptime(CommandSender sender) {
        header(sender, "运行时间");
        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        long uptime = runtime.getUptime();
        kv(sender, "服务端运行时间", "&a{}", FormatUtil.duration(sender, uptime));
        kv(sender, "启动时间", "{}", FormatUtil.dateTime(runtime.getStartTime(), dateFormat(), timeZone()));
        kv(sender, "当前时间", "{}", FormatUtil.dateTime(System.currentTimeMillis(), dateFormat(), timeZone()));
        kv(sender, "JVM 运行时间", "{}", FormatUtil.duration(sender, runtime.getUptime()));
        long systemUptime = HardwareInfo.systemUptime();
        if (systemUptime >= 0L) {
            kv(sender, "系统开机时长", "{}", FormatUtil.duration(sender, systemUptime));
        }
        footer(sender);
    }

    // ------------------------------------------------------------ 9. 服务端信息

    private void sendInfo(CommandSender sender) {
        header(sender, "服务端信息");

        String bukkitVersion = Bukkit.getBukkitVersion();
        kv(sender, "服务端", "{} &7({})", Bukkit.getName(), Bukkit.getVersion());
        kv(sender, "Minecraft", "{} &7Bukkit &f{}", ServerStats.minecraftVersion(), bukkitVersion);
        kv(sender, "MOTD", "{}", Bukkit.getMotd());
        kv(sender, "监听地址", "{}:{}", Bukkit.getIp().isEmpty() ? "0.0.0.0" : Bukkit.getIp(), Bukkit.getPort());
        kv(sender, "正版验证", "{}", Bukkit.getOnlineMode() ? "&a已开启" : "&c已关闭");
        kv(sender, "最大玩家数", "{}", Bukkit.getMaxPlayers());
        kv(sender, "视距", "{} &7区块 &8| &7模拟距离 &f{}",
                Bukkit.getViewDistance(), Bukkit.getSimulationDistance());
        kv(sender, "世界容器", "{}", Bukkit.getWorldContainer().getAbsolutePath());
        kv(sender, "插件数量", "{}", Bukkit.getPluginManager().getPlugins().length);
        kv(sender, "Java", "{} &7{} &8({})", property("java.version"), property("java.vm.name"),
                property("java.vendor"));
        kv(sender, "操作系统", "{} {} &8({})",
                HardwareInfo.osName(), HardwareInfo.osVersion(), HardwareInfo.osArch());
        kv(sender, "硬盘占用", "{}", HardwareInfo.diskSummary());
        footer(sender);
    }

    // ------------------------------------------------------------ 10. 重载

    private void reload(CommandSender sender) {
        plugin.reloadEverything();
        msg().sendPrefixed(sender, "messages.reloaded");
    }

    // ------------------------------------------------------------ 11. 帮助

    private void sendHelp(CommandSender sender, String label) {
        header(sender, "指令帮助");
        help(sender, label, "status", "serverinfo.use", "服务器总览状态");
        help(sender, label, "tps", "serverinfo.use", "TPS、Tick 耗时与负载");
        help(sender, label, "memory", "serverinfo.hardware", "堆内存、GC、线程与类加载");
        help(sender, label, "hardware", "serverinfo.hardware", "CPU、内存、磁盘等硬件信息");
        help(sender, label, "worlds [世界]", "serverinfo.use", "世界、区块、实体与时间");
        help(sender, label, "players [玩家]", "serverinfo.use", "在线玩家列表与延迟");
        help(sender, label, "plugins", "serverinfo.use", "已安装插件列表");
        help(sender, label, "uptime", "serverinfo.use", "运行时间与启动时间");
        help(sender, label, "info", "serverinfo.use", "服务端版本与配置信息");
        help(sender, label, "gui", "serverinfo.gui", "打开箱子菜单(与 /servergui 相同)");
        help(sender, label, "lang <zh|en|both>", "serverinfo.use", "切换语言(中/英/双语)");
        help(sender, label, "reload", "serverinfo.reload", "重新加载配置文件");
        line(sender, "&7提示: 参数支持简写,例如 &f/{} hw&7、&f/{} mem&7。", label, label);
        footer(sender);
    }

    private void help(CommandSender sender, String label, String usage, String node, String description) {
        if (!sender.hasPermission(node)) {
            return;
        }
        line(sender, "&8» &f/{} {} &8- &7{}", label, usage, description);
    }

    // ------------------------------------------------------------- GUI 入口

    /** {@code /server gui}:玩家直接打开箱子菜单。 */
    private void openGui(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            msg().sendPrefixed(sender, "messages.player-only");
            return;
        }
        plugin.menuManager().open(player, MenuType.MAIN, 0, null);
    }

    // ------------------------------------------------------------- 语言切换

    /** {@code /server lang <zh|en|both>}:玩家单独切换自己看到的语言。 */
    private void language(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            msg().sendPrefixed(sender, "messages.player-only");
            return;
        }
        if (args.length < 2) {
            line(player, "&7当前语言: &f{}", plugin.lang().languageOf(player));
            line(player, "&7用法: &f/server lang <zh|en|both>");
            return;
        }
        plugin.lang().setLanguage(player, args[1]);
        line(player, "&a语言已切换为 &f{}", plugin.lang().languageOf(player));
    }

    // ------------------------------------------------------------- 数据读取

    private String loadText(CommandSender sender) {
        double[] averages = plugin.sampler().loadAverages();
        if (averages == null || averages.length == 0) {
            return "&7N/A";
        }
        int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < averages.length; i++) {
            if (i > 0) {
                text.append(" &7| ");
            }
            text.append(FormatUtil.ratioColor(averages[i] / cores))
                    .append(String.format(Locale.ROOT, "%.2f", averages[i]));
        }
        if (averages.length == 1) {
            text.append(' ').append(plugin.lang().get(sender,
                    plugin.sampler().loadEstimated() ? "&7(由 CPU 占用估算)" : "&7(1 分钟)"));
        } else {
            text.append(' ').append(plugin.lang().get(sender, "&7(1/5/15 分钟)"));
        }
        return text.toString();
    }

}
