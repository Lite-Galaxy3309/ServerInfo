package com.minecraftwork.serverinfo.gui;

import com.minecraftwork.serverinfo.ServerInfoPlugin;
import com.minecraftwork.serverinfo.util.FormatUtil;
import com.minecraftwork.serverinfo.util.HardwareInfo;
import com.minecraftwork.serverinfo.util.ServerStats;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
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
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 箱子菜单的构建与打开逻辑。
 *
 * <p>结构为三级:主菜单 → 分类菜单 → 具体条目详情。每个菜单都是 6 行箱子,
 * 四周为边框,中间 28 个格子放内容,最后一行放返回/刷新/翻页/关闭按钮。</p>
 *
 * <p>所有物品名称、lore 与箱子标题都会按「打开菜单的那名玩家」的语言渲染。</p>
 */
public final class MenuManager {

    private static final int SIZE = 54;

    /** 内容区槽位(避开边框)。 */
    private static final int[] CONTENT = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    /** 边框槽位。 */
    private static final int[] BORDER = {
            0, 1, 2, 3, 4, 5, 6, 7, 8,
            9, 17, 18, 26, 27, 35, 36, 44,
            45, 46, 47, 48, 49, 50, 51, 52, 53
    };

    private static final int SLOT_BACK = 45;
    private static final int SLOT_PREV = 48;
    private static final int SLOT_REFRESH = 49;
    private static final int SLOT_NEXT = 50;
    private static final int SLOT_CLOSE = 53;
    private static final int SLOT_PAGE_INFO = 4;

    private final ServerInfoPlugin plugin;

    /** 构建界面期间正在为哪名玩家渲染;构建是主线程同步完成的。 */
    private Player viewer;

    public MenuManager(ServerInfoPlugin plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------- 打开 / 构建

    /** 打开某个菜单;权限不足或功能关闭时给出提示。 */
    public void open(Player player, MenuType type, int page, String context) {
        if (!plugin.setting("gui.enabled", true)) {
            plugin.messages().sendPrefixed(player, "messages.gui-disabled");
            return;
        }
        String node = permissionFor(type);
        if (node != null && !player.hasPermission(node)) {
            plugin.messages().sendPrefixed(player, "messages.no-permission");
            return;
        }
        this.viewer = player;
        Inventory inventory = build(type, page, context, player);
        if (inventory != null) {
            player.openInventory(inventory);
        }
    }

    /** 构建菜单但不开给任何人;viewer 为 null 时按拥有全部权限处理(便于自检)。 */
    public Inventory build(MenuType type, int page, String context, Player viewer) {
        this.viewer = viewer;
        return switch (type) {
            case MAIN -> buildMain(viewer);
            case OVERVIEW -> buildOverview(viewer);
            case TPS -> buildTps(viewer);
            case MEMORY -> buildMemory(viewer);
            case HARDWARE -> buildHardware(viewer);
            case DISK -> buildDisk(viewer, context);
            case WORLDS -> buildWorlds(viewer, page);
            case WORLD -> buildWorld(viewer, context);
            case PLAYERS -> buildPlayers(viewer, page);
            case PLAYER -> buildPlayer(viewer, context);
            case PLUGINS -> buildPlugins(viewer, page);
            case PLUGIN -> buildPlugin(viewer, context);
            case UPTIME -> buildUptime(viewer);
            case INFO -> buildInfo(viewer);
        };
    }

    private String permissionFor(MenuType type) {
        return switch (type) {
            case MEMORY, HARDWARE, DISK, TPS -> "serverinfo.hardware";
            default -> "serverinfo.gui";
        };
    }

    // ------------------------------------------------------------------ 一级菜单

    private Inventory buildMain(Player viewer) {
        ServerMenuHolder holder = holder(MenuType.MAIN, 0, null, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        double[] tps = ServerStats.tps();
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        long max = runtime.maxMemory();
        long[] totals = ServerStats.worldTotals();
        double system = plugin.sampler().systemCpuLoad();

        add(items, slots, item(Material.COMPASS, "&b服务器总览", List.of(
                "&7服务器整体运行状况",
                "",
                tr("&7服务端 &8» &f{} &7{}", Bukkit.getName(), ServerStats.minecraftVersion()),
                tr("&7在线玩家 &8» &a{}&7/&f{}", ServerStats.onlineCount(), Bukkit.getMaxPlayers()),
                tr("&7TPS &8» {}", ServerStats.tpsText(tps)),
                tr("&7负载评估 &8» {}", ServerStats.tpsStatus(tps)),
                "",
                "&e点击查看总览")),
                (player, h) -> open(player, MenuType.OVERVIEW, 0, null));

        add(items, slots, item(Material.COMPARATOR, "&bTPS 与负载", List.of(
                "&7TPS、Tick 耗时与系统负载",
                "",
                tr("&71 分钟 &8» {}", tpsLine(tps, 0)),
                tr("&7平均 Tick &8» {}", tickLine()),
                tr("&7整机 CPU &8» {}{}", FormatUtil.ratioColor(system), FormatUtil.percent(system)),
                "",
                "&e点击查看详情")),
                (player, h) -> open(player, MenuType.TPS, 0, null));

        if (has(viewer, "serverinfo.hardware")) {
            add(items, slots, item(Material.PAPER, "&b内存与 JVM", List.of(
                    "&7堆内存、GC、线程与类加载",
                    "",
                    tr("&7堆内存 &8» &f{} &7/ &f{}", FormatUtil.bytes(used), FormatUtil.bytes(max)),
                    tr("&7使用率 &8» {}{}",
                            FormatUtil.ratioColor(max > 0 ? used / (double) max : -1.0D),
                            FormatUtil.percent(max > 0 ? used / (double) max : -1.0D)),
                    "",
                    "&e点击查看详情")),
                    (player, h) -> open(player, MenuType.MEMORY, 0, null));

            add(items, slots, item(Material.IRON_BLOCK, "&b硬件与系统", List.of(
                    "&7CPU、内存、磁盘等硬件信息",
                    "",
                    tr("&7处理器 &8» &f{}", HardwareInfo.cpuModel()),
                    tr("&7逻辑核心 &8» &f{}", Runtime.getRuntime().availableProcessors()),
                    tr("&7物理内存 &8» {}", physicalMemoryLine()),
                    tr("&7磁盘 &8» {}", HardwareInfo.diskSummary()),
                    "",
                    "&e点击查看详情")),
                    (player, h) -> open(player, MenuType.HARDWARE, 0, null));
        }

        add(items, slots, item(Material.FILLED_MAP, "&b世界信息", List.of(
                "&7世界、区块、实体与时间",
                "",
                tr("&7世界数量 &8» &f{}", Bukkit.getWorlds().size()),
                tr("&7已加载区块 &8» &f{}", FormatUtil.count(totals[0])),
                tr("&7实体数量 &8» &f{}", FormatUtil.count(totals[1])),
                "",
                "&e点击查看世界列表")),
                (player, h) -> open(player, MenuType.WORLDS, 0, null));

        add(items, slots, item(Material.PLAYER_HEAD, "&b在线玩家", List.of(
                "&7在线玩家列表与个人详情",
                "",
                tr("&7在线 &8» &a{}&7/&f{}", ServerStats.onlineCount(), Bukkit.getMaxPlayers()),
                tr("&7平均延迟 &8» {}{}",
                        FormatUtil.pingColor((int) ServerStats.averagePing(Bukkit.getOnlinePlayers())),
                        String.format(Locale.ROOT, "%.0f ms", ServerStats.averagePing(Bukkit.getOnlinePlayers()))),
                "",
                "&e点击查看玩家列表")),
                (player, h) -> open(player, MenuType.PLAYERS, 0, null));

        add(items, slots, item(Material.CHEST, "&b插件列表", List.of(
                "&7已安装插件及其详情",
                "",
                tr("&7插件数量 &8» &f{}", Bukkit.getPluginManager().getPlugins().length),
                "",
                "&e点击查看插件列表")),
                (player, h) -> open(player, MenuType.PLUGINS, 0, null));

        add(items, slots, item(Material.CLOCK, "&b运行时间", List.of(
                "&7服务端启动时间与运行时长",
                "",
                tr("&7已运行 &8» &a{}", FormatUtil.duration(viewer, ManagementFactory.getRuntimeMXBean().getUptime())),
                tr("&7启动于 &8» &f{}", FormatUtil.dateTime(ManagementFactory.getRuntimeMXBean().getStartTime(),
                        dateFormat(), timeZone())),
                "",
                "&e点击查看详情")),
                (player, h) -> open(player, MenuType.UPTIME, 0, null));

        add(items, slots, item(Material.KNOWLEDGE_BOOK, "&b服务端信息", List.of(
                "&7版本、端口、视距等配置信息",
                "",
                tr("&7Minecraft &8» &f{}", ServerStats.minecraftVersion()),
                tr("&7Bukkit &8» &f{}", ServerStats.bukkitVersion()),
                tr("&7监听地址 &8» &f{}:{}", Bukkit.getIp().isEmpty() ? "0.0.0.0" : Bukkit.getIp(), Bukkit.getPort()),
                "",
                "&e点击查看详情")),
                (player, h) -> open(player, MenuType.INFO, 0, null));

        if (has(viewer, "serverinfo.reload")) {
            add(items, slots, item(Material.ANVIL, "&e重载配置", List.of(
                    "&7重新读取 config.yml",
                    "",
                    "&c点击立即重载")),
                    (player, h) -> {
                        plugin.reloadEverything();
                        plugin.messages().sendPrefixed(player, "messages.reloaded");
                        open(player, MenuType.MAIN, 0, null);
                    });
        }

        add(items, slots, item(Material.BARRIER, "&c关闭菜单", List.of("&7点击关闭")),
                (player, h) -> player.closeInventory());

        controls(items, MenuType.MAIN, 0, 1, null);
        return finish(holder, items);
    }

    // ------------------------------------------------------------------ 总览

    private Inventory buildOverview(Player viewer) {
        ServerMenuHolder holder = holder(MenuType.OVERVIEW, 0, null, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        double[] tps = ServerStats.tps();
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        long max = runtime.maxMemory();
        double memoryRatio = max > 0L ? used / (double) max : -1.0D;
        double system = plugin.sampler().systemCpuLoad();
        double process = plugin.sampler().processCpuLoad();
        long uptime = ManagementFactory.getRuntimeMXBean().getUptime();
        long[] totals = ServerStats.worldTotals();

        add(items, slots, item(Material.COMPASS, "&b服务端", List.of(
                tr("&7名称 &8» &f{}", Bukkit.getName()),
                tr("&7Minecraft &8» &f{}", ServerStats.minecraftVersion()),
                tr("&7Bukkit &8» &f{}", ServerStats.bukkitVersion()))));

        add(items, slots, item(Material.PLAYER_HEAD, "&b在线玩家", List.of(
                tr("&7在线 &8» &a{}&7/&f{}", ServerStats.onlineCount(), Bukkit.getMaxPlayers()),
                tr("&7平均延迟 &8» {}{}",
                        FormatUtil.pingColor((int) ServerStats.averagePing(Bukkit.getOnlinePlayers())),
                        String.format(Locale.ROOT, "%.0f ms", ServerStats.averagePing(Bukkit.getOnlinePlayers()))),
                "",
                "&e点击查看玩家列表")),
                (player, h) -> open(player, MenuType.PLAYERS, 0, null));

        add(items, slots, item(Material.COMPARATOR, "&bTPS 与 Tick", List.of(
                tr("&71 分钟 &8» {}", tpsLine(tps, 0)),
                tr("&75 分钟 &8» {}", tpsLine(tps, 1)),
                tr("&715 分钟 &8» {}", tpsLine(tps, 2)),
                tr("&7平均 Tick &8» {}", tickLine()),
                "",
                "&e点击查看详情")),
                (player, h) -> open(player, MenuType.TPS, 0, null));

        ItemStack memoryCard = item(Material.PAPER, "&b内存", List.of(
                tr("&7已使用 &8» &f{}", FormatUtil.bytes(used)),
                tr("&7最大 &8» &f{}", FormatUtil.bytes(max)),
                tr("&7使用率 &8» {}{}", FormatUtil.ratioColor(memoryRatio), FormatUtil.percent(memoryRatio))));
        if (has(viewer, "serverinfo.hardware")) {
            add(items, slots, memoryCard, (player, h) -> open(player, MenuType.MEMORY, 0, null));
        } else {
            add(items, slots, memoryCard);
        }

        ItemStack cpuCard = item(Material.IRON_BLOCK, "&bCPU", List.of(
                tr("&7整机 &8» {}{}", FormatUtil.ratioColor(system), FormatUtil.percent(system)),
                tr("&7服务端进程 &8» {}{}", FormatUtil.ratioColor(process), FormatUtil.percent(process)),
                tr("&7逻辑核心 &8» &f{}", Runtime.getRuntime().availableProcessors())));
        if (has(viewer, "serverinfo.hardware")) {
            add(items, slots, cpuCard, (player, h) -> open(player, MenuType.HARDWARE, 0, null));
        } else {
            add(items, slots, cpuCard);
        }

        add(items, slots, item(Material.CLOCK, "&b运行时间", List.of(
                tr("&7已运行 &8» &a{}", FormatUtil.duration(viewer, uptime)),
                tr("&7启动于 &8» &f{}", FormatUtil.dateTime(System.currentTimeMillis() - uptime, dateFormat(), timeZone())))),
                (player, h) -> open(player, MenuType.UPTIME, 0, null));

        add(items, slots, item(Material.GRASS_BLOCK, "&b世界概况", List.of(
                tr("&7世界 &8» &f{}", Bukkit.getWorlds().size()),
                tr("&7区块 &8» &f{}", FormatUtil.count(totals[0])),
                tr("&7实体 &8» &f{} &7(生物 &f{}&7)", FormatUtil.count(totals[1]), FormatUtil.count(totals[2])))),
                (player, h) -> open(player, MenuType.WORLDS, 0, null));

        add(items, slots, item(Material.CHEST, "&b插件", List.of(
                tr("&7已安装 &8» &f{} &7个", Bukkit.getPluginManager().getPlugins().length))),
                (player, h) -> open(player, MenuType.PLUGINS, 0, null));

        add(items, slots, item(Material.LIME_DYE, "&b负载评估", List.of(
                tr("&7状态 &8» {}", ServerStats.tpsStatus(tps)),
                tr("&7TPS &8» {}", ServerStats.tpsText(tps)))));

        controls(items, MenuType.OVERVIEW, 0, 1, null);
        return finish(holder, items);
    }

    // ------------------------------------------------------------------ TPS

    private Inventory buildTps(Player viewer) {
        ServerMenuHolder holder = holder(MenuType.TPS, 0, null, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        double[] tps = ServerStats.tps();
        double system = plugin.sampler().systemCpuLoad();
        double process = plugin.sampler().processCpuLoad();
        long[] totals = ServerStats.worldTotals();

        if (tps == null || tps.length < 3) {
            add(items, slots, item(Material.GRAY_DYE, "&7TPS 不可用", List.of(
                    "&7当前服务端不支持 TPS 查询",
                    "&7TPS 查询需要 Paper 服务端")));
        } else {
            add(items, slots, item(tpsIcon(tps[0]), "&b1 分钟 TPS", List.of(
                    tr("&7当前值 &8» {}", FormatUtil.tps(tps[0])),
                    tr("&7进度条 &8» {}", bar(tps[0] / 20.0D)))));
            add(items, slots, item(tpsIcon(tps[1]), "&b5 分钟 TPS", List.of(
                    tr("&7当前值 &8» {}", FormatUtil.tps(tps[1])),
                    tr("&7进度条 &8» {}", bar(tps[1] / 20.0D)))));
            add(items, slots, item(tpsIcon(tps[2]), "&b15 分钟 TPS", List.of(
                    tr("&7当前值 &8» {}", FormatUtil.tps(tps[2])),
                    tr("&7进度条 &8» {}", bar(tps[2] / 20.0D)))));
        }

        double tickTime = ServerStats.averageTickTime();
        add(items, slots, item(Material.CLOCK, "&b平均 Tick 耗时", tickTime < 0.0D
                ? List.of("&7当前服务端不支持该数据")
                : List.of(tr("&7耗时 &8» {}{}", FormatUtil.tickColor(tickTime),
                String.format(Locale.ROOT, "%.2f ms", tickTime)),
                "&7目标 &8» &f50.00 ms",
                tr("&7进度条 &8» {}", bar(tickTime / 50.0D)))));

        add(items, slots, item(Material.IRON_BLOCK, "&bCPU 占用", List.of(
                tr("&7整机 &8» {}{}", FormatUtil.ratioColor(system), FormatUtil.percent(system)),
                tr("&7服务端进程 &8» {}{}", FormatUtil.ratioColor(process), FormatUtil.percent(process)))));

        add(items, slots, item(Material.COMPARATOR, "&b负载均值", List.of(
                tr("&7数值 &8» &f{}", loadText()),
                tr("&7逻辑核心 &8» &f{}", Runtime.getRuntime().availableProcessors()))));

        add(items, slots, item(Material.GRASS_BLOCK, "&b区块 / 实体", List.of(
                tr("&7已加载区块 &8» &f{}", FormatUtil.count(totals[0])),
                tr("&7实体 &8» &f{}", FormatUtil.count(totals[1])),
                tr("&7其中生物 &8» &f{}", FormatUtil.count(totals[2])))));

        add(items, slots, item(Material.PLAYER_HEAD, "&b玩家延迟", List.of(
                tr("&7在线 &8» &f{}", ServerStats.onlineCount()),
                tr("&7平均延迟 &8» {}{}",
                        FormatUtil.pingColor((int) ServerStats.averagePing(Bukkit.getOnlinePlayers())),
                        String.format(Locale.ROOT, "%.0f ms", ServerStats.averagePing(Bukkit.getOnlinePlayers()))),
                tr("&7最高延迟 &8» {}{} ms", FormatUtil.pingColor(ServerStats.worstPing(Bukkit.getOnlinePlayers())),
                        ServerStats.worstPing(Bukkit.getOnlinePlayers())))));

        controls(items, MenuType.TPS, 0, 1, null);
        return finish(holder, items);
    }

    // ------------------------------------------------------------------ 内存

    private Inventory buildMemory(Player viewer) {
        ServerMenuHolder holder = holder(MenuType.MEMORY, 0, null, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        MemoryUsage heap = memory.getHeapMemoryUsage();
        long used = heap.getUsed();
        long max = heap.getMax() > 0L ? heap.getMax() : heap.getCommitted();
        double ratio = max > 0L ? used / (double) max : -1.0D;

        add(items, slots, item(Material.PAPER, "&b堆内存", List.of(
                tr("&7已使用 &8» &f{}", FormatUtil.bytes(used)),
                tr("&7上限 &8» &f{}", FormatUtil.bytes(max)),
                tr("&7进度条 &8» {} {}{}", bar(ratio),
                        FormatUtil.ratioColor(ratio), FormatUtil.percent(ratio)))));

        add(items, slots, item(Material.BOOK, "&b已提交 / 初始", List.of(
                tr("&7已提交 &8» &f{}", FormatUtil.bytes(heap.getCommitted())),
                tr("&7初始 &8» &f{}", FormatUtil.bytes(heap.getInit())))));

        MemoryUsage nonHeap = memory.getNonHeapMemoryUsage();
        add(items, slots, item(Material.GLASS_BOTTLE, "&b非堆内存", List.of(
                tr("&7已使用 &8» &f{}", FormatUtil.bytes(nonHeap.getUsed())),
                "&7含元空间、代码缓存等")));

        add(items, slots, item(Material.HOPPER, "&b待回收对象", List.of(
                tr("&7数量 &8» &f{}", FormatUtil.count(memory.getObjectPendingFinalizationCount())))));

        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (pool.getType() != MemoryType.HEAP || !slots.hasNext()) {
                continue;
            }
            MemoryUsage usage = pool.getUsage();
            if (usage == null) {
                continue;
            }
            long poolMax = usage.getMax() > 0L ? usage.getMax() : usage.getCommitted();
            double poolRatio = poolMax > 0L ? usage.getUsed() / (double) poolMax : -1.0D;
            add(items, slots, item(Material.EXPERIENCE_BOTTLE, tr("&b内存池 &f{}", pool.getName()), List.of(
                    tr("&7已使用 &8» &f{}", FormatUtil.bytes(usage.getUsed())),
                    tr("&7上限 &8» &f{}", FormatUtil.bytes(poolMax)),
                    tr("&7进度条 &8» {} {}{}", bar(poolRatio),
                            FormatUtil.ratioColor(poolRatio), FormatUtil.percent(poolRatio)))));
        }

        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (!slots.hasNext()) {
                break;
            }
            long count = gc.getCollectionCount();
            long time = gc.getCollectionTime();
            String timeText = time < 0L ? "N/A" : FormatUtil.duration(viewer, time);
            String countLine = count < 0L
                    ? tr("&7回收次数 &8» &fN/A")
                    : tr("&7回收次数 &8» &f{} 次", FormatUtil.count(count));
            add(items, slots, item(Material.FIRE_CHARGE, tr("&bGC &f{}", gc.getName()), List.of(
                    countLine,
                    tr("&7累计耗时 &8» &f{}", timeText))));
        }

        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        add(items, slots, item(Material.REDSTONE, "&b线程", List.of(
                tr("&7当前 &8» &f{}", threads.getThreadCount()),
                tr("&7峰值 &8» &f{}", threads.getPeakThreadCount()),
                tr("&7守护线程 &8» &f{}", threads.getDaemonThreadCount()))));

        ClassLoadingMXBean classes = ManagementFactory.getClassLoadingMXBean();
        add(items, slots, item(Material.NAME_TAG, "&b类加载", List.of(
                tr("&7已加载 &8» &f{}", FormatUtil.count(classes.getLoadedClassCount())),
                tr("&7累计加载 &8» &f{}", FormatUtil.count(classes.getTotalLoadedClassCount())),
                tr("&7已卸载 &8» &f{}", FormatUtil.count(classes.getUnloadedClassCount())))));

        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        add(items, slots, item(Material.KNOWLEDGE_BOOK, "&bJVM", List.of(
                tr("&7名称 &8» &f{}", property("java.vm.name")),
                tr("&7版本 &8» &f{}", property("java.vm.version")),
                tr("&7Java &8» &f{}", property("java.version")),
                tr("&7运行时间 &8» &f{}", FormatUtil.duration(viewer, runtime.getUptime())))));

        controls(items, MenuType.MEMORY, 0, 1, null);
        return finish(holder, items);
    }

    // ------------------------------------------------------------------ 硬件

    private Inventory buildHardware(Player viewer) {
        ServerMenuHolder holder = holder(MenuType.HARDWARE, 0, null, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        double system = plugin.sampler().systemCpuLoad();
        double process = plugin.sampler().processCpuLoad();
        long[] memory = HardwareInfo.physicalMemory();
        long[] swap = HardwareInfo.swapMemory();
        long systemUptime = HardwareInfo.systemUptime();

        add(items, slots, item(Material.COMPASS, "&b操作系统", List.of(
                tr("&7名称 &8» &f{}", HardwareInfo.osName()),
                tr("&7版本 &8» &f{}", HardwareInfo.osVersion()),
                tr("&7架构 &8» &f{}", HardwareInfo.osArch()))));

        List<String> cpuLore = new ArrayList<>();
        cpuLore.add(tr("&7型号 &8» &f{}", HardwareInfo.cpuModel()));
        cpuLore.add(tr("&7厂商 &8» &f{}", HardwareInfo.cpuVendor() == null ? "N/A" : HardwareInfo.cpuVendor()));
        cpuLore.add(tr("&7逻辑核心 &8» &f{}", Runtime.getRuntime().availableProcessors()));
        String device = HardwareInfo.deviceModel();
        if (device != null && !device.isEmpty()) {
            cpuLore.add(tr("&7设备型号 &8» &f{}", device));
        }
        add(items, slots, item(Material.IRON_PICKAXE, "&b处理器", cpuLore));

        add(items, slots, item(Material.REDSTONE_BLOCK, "&bCPU 占用", List.of(
                tr("&7整机 &8» {}{}", FormatUtil.ratioColor(system), FormatUtil.percent(system)),
                tr("&7服务端进程 &8» {}{}", FormatUtil.ratioColor(process), FormatUtil.percent(process)),
                tr("&7进度条 &8» {}", bar(system)))));

        add(items, slots, item(Material.COMPARATOR, "&b负载均值", List.of(
                tr("&7数值 &8» &f{}", loadText()))));

        if (memory != null) {
            double ratio = memory[1] / (double) memory[0];
            add(items, slots, item(Material.PAPER, "&b物理内存", List.of(
                    tr("&7已使用 &8» &f{}", FormatUtil.bytes(memory[1])),
                    tr("&7总容量 &8» &f{}", FormatUtil.bytes(memory[0])),
                    tr("&7进度条 &8» {} {}{}", bar(ratio),
                            FormatUtil.ratioColor(ratio), FormatUtil.percent(ratio)))));
        } else {
            add(items, slots, item(Material.PAPER, "&b物理内存", List.of("&7数据不可用")));
        }

        if (swap != null) {
            double ratio = swap[1] / (double) swap[0];
            add(items, slots, item(Material.LAVA_BUCKET, "&b交换空间", List.of(
                    tr("&7已使用 &8» &f{}", FormatUtil.bytes(swap[1])),
                    tr("&7总容量 &8» &f{}", FormatUtil.bytes(swap[0])),
                    tr("&7使用率 &8» {}{}", FormatUtil.ratioColor(ratio), FormatUtil.percent(ratio)))));
        }

        long committed = HardwareInfo.committedVirtualMemory();
        if (committed > 0L) {
            add(items, slots, item(Material.WATER_BUCKET, "&b虚拟内存提交", List.of(
                    tr("&7大小 &8» &f{}", FormatUtil.bytes(committed)))));
        }

        if (systemUptime >= 0L) {
            add(items, slots, item(Material.CLOCK, "&b系统开机时长", List.of(
                    tr("&7已运行 &8» &f{}", FormatUtil.duration(viewer, systemUptime)))));
        }

        add(items, slots, item(Material.SLIME_BALL, "&bJava 运行时", List.of(
                tr("&7版本 &8» &f{}", property("java.version")),
                tr("&7厂商 &8» &f{}", property("java.vendor")),
                tr("&7路径 &8» &f{}", property("java.home")))));

        List<String> arguments = ManagementFactory.getRuntimeMXBean().getInputArguments();
        if (!arguments.isEmpty()) {
            List<String> lore = new ArrayList<>();
            for (String argument : arguments) {
                lore.add("&7" + argument);
            }
            add(items, slots, item(Material.COMMAND_BLOCK, "&bJVM 参数", lore));
        }

        for (HardwareInfo.DiskInfo disk : HardwareInfo.disks()) {
            if (!slots.hasNext()) {
                break;
            }
            double ratio = disk.usedRatio();
            add(items, slots, item(Material.BARREL, tr("&b磁盘 &f{}", disk.name()), List.of(
                    tr("&7已使用 &8» &f{}", FormatUtil.bytes(disk.used())),
                    tr("&7总容量 &8» &f{}", FormatUtil.bytes(disk.total())),
                    tr("&7可用 &8» &f{}", FormatUtil.bytes(disk.usable())),
                    tr("&7进度条 &8» {} {}{}", bar(ratio),
                            FormatUtil.ratioColor(ratio), FormatUtil.percent(ratio)),
                    "",
                    "&e点击查看该磁盘详情")),
                    (player, h) -> open(player, MenuType.DISK, 0, disk.name()));
        }

        controls(items, MenuType.HARDWARE, 0, 1, null);
        return finish(holder, items);
    }

    /** 磁盘详情(page 参数复用为磁盘在列表中的下标,避免名称含特殊字符时匹配失败)。 */
    private Inventory buildDisk(Player viewer, String context) {
        ServerMenuHolder holder = holder(MenuType.DISK, 0, context, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        HardwareInfo.DiskInfo disk = null;
        for (HardwareInfo.DiskInfo candidate : HardwareInfo.disks()) {
            if (candidate.name().equals(context) || candidate.path().equals(context)) {
                disk = candidate;
                break;
            }
        }

        if (disk == null) {
            add(items, slots, item(Material.BARRIER, "&c磁盘不存在", List.of(
                    "&7该磁盘可能已被移除",
                    tr("&7目标 &8» &f{}", context))));
            controls(items, MenuType.DISK, 0, 1, context);
            return finish(holder, items);
        }

        double ratio = disk.usedRatio();
        add(items, slots, item(Material.BARREL, "&b" + disk.name(), List.of(
                tr("&7挂载路径 &8» &f{}", disk.path()))));
        add(items, slots, item(Material.CHEST, "&b总容量", List.of(
                tr("&7大小 &8» &f{}", FormatUtil.bytes(disk.total())))));
        add(items, slots, item(Material.RED_STAINED_GLASS_PANE, "&c已使用", List.of(
                tr("&7大小 &8» &f{}", FormatUtil.bytes(disk.used())))));
        add(items, slots, item(Material.LIME_STAINED_GLASS_PANE, "&a可用", List.of(
                tr("&7可用 &8» &f{}", FormatUtil.bytes(disk.usable())),
                tr("&7空闲 &8» &f{}", FormatUtil.bytes(disk.free())))));
        add(items, slots, item(Material.COMPARATOR, "&b使用率", List.of(
                tr("&7百分比 &8» {}{}", FormatUtil.ratioColor(ratio), FormatUtil.percent(ratio)),
                tr("&7进度条 &8» {}", bar(ratio)))));

        controls(items, MenuType.DISK, 0, 1, context);
        return finish(holder, items);
    }

    // ------------------------------------------------------------------ 世界

    private Inventory buildWorlds(Player viewer, int page) {
        List<World> worlds = new ArrayList<>(Bukkit.getWorlds());
        int maxPage = Math.max(1, (int) Math.ceil(worlds.size() / (double) CONTENT.length));
        int current = clamp(page, maxPage);

        ServerMenuHolder holder = holder(MenuType.WORLDS, current, null, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        int from = current * CONTENT.length;
        for (int i = from; i < Math.min(from + CONTENT.length, worlds.size()); i++) {
            World world = worlds.get(i);
            int chunks = world.getLoadedChunks().length;
            int entities = world.getEntities().size();
            add(items, slots, item(environmentIcon(world), "&b" + world.getName(), List.of(
                    tr("&7环境 &8» &f{}", ServerStats.environmentName(world.getEnvironment())),
                    tr("&7难度 &8» &f{}", ServerStats.difficultyName(world.getDifficulty().name())),
                    tr("&7玩家 &8» &f{} &7实体 &8» &f{}", world.getPlayers().size(), FormatUtil.count(entities)),
                    tr("&7区块 &8» &f{}", FormatUtil.count(chunks)),
                    tr("&7时间 &8» &f{}", ServerStats.clock(viewer, world.getTime())),
                    tr("&7天气 &8» &f{}", ServerStats.weather(world)),
                    "",
                    "&e点击查看该世界详情")),
                    (player, h) -> open(player, MenuType.WORLD, 0, world.getName()));
        }

        controls(items, MenuType.WORLDS, current, maxPage, null);
        return finish(holder, items);
    }

    private Inventory buildWorld(Player viewer, String context) {
        ServerMenuHolder holder = holder(MenuType.WORLD, 0, context, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        World world = context == null ? null : Bukkit.getWorld(context);
        if (world == null) {
            add(items, slots, item(Material.BARRIER, "&c世界未加载", List.of(
                    tr("&7目标 &8» &f{}", context))));
            controls(items, MenuType.WORLD, 0, 1, context);
            return finish(holder, items);
        }

        Location spawn = world.getSpawnLocation();
        List<String> playerNames = new ArrayList<>();
        for (Player player : world.getPlayers()) {
            playerNames.add(player.getName());
        }

        add(items, slots, item(environmentIcon(world), "&b基本信息", List.of(
                tr("&7名称 &8» &f{}", world.getName()),
                tr("&7环境 &8» &f{}", ServerStats.environmentName(world.getEnvironment())),
                tr("&7难度 &8» &f{}", ServerStats.difficultyName(world.getDifficulty().name())),
                tr("&7种子 &8» &f{}", world.getSeed()))));

        add(items, slots, item(Material.GRASS_BLOCK, "&b区块与实体", List.of(
                tr("&7已加载区块 &8» &f{}", FormatUtil.count(world.getLoadedChunks().length)),
                tr("&7实体 &8» &f{}", FormatUtil.count(world.getEntities().size())),
                tr("&7生物 &8» &f{}", FormatUtil.count(world.getLivingEntities().size())))));

        add(items, slots, item(Material.PLAYER_HEAD, "&b世界内玩家", playerNames.isEmpty()
                ? List.of("&7当前没有玩家")
                : playerNames.stream().map(name -> "&7- &f" + name).toList()));

        add(items, slots, item(Material.CLOCK, "&b时间", List.of(
                tr("&7当前 &8» &f{}", ServerStats.clock(viewer, world.getTime())),
                tr("&7刻 &8» &f{}", world.getTime()),
                tr("&7总刻数 &8» &f{}", FormatUtil.count(world.getFullTime())))));

        add(items, slots, item(Material.WATER_BUCKET, "&b天气", List.of(
                tr("&7状态 &8» &f{}", ServerStats.weather(world)),
                tr("&7雷暴剩余 &8» &f{} 刻", world.getWeatherDuration()))));

        add(items, slots, item(Material.STRUCTURE_VOID, "&b世界边界", List.of(
                tr("&7大小 &8» &f{}", String.format(Locale.ROOT, "%.0f", world.getWorldBorder().getSize())),
                tr("&7中心 &8» &f{}", (int) world.getWorldBorder().getCenter().getX()
                        + ", " + (int) world.getWorldBorder().getCenter().getZ()))));

        add(items, slots, item(Material.RED_BED, "&b出生点", List.of(
                tr("&7坐标 &8» &f{}", spawn.getBlockX() + ", " + spawn.getBlockY() + ", " + spawn.getBlockZ()))));

        add(items, slots, item(Material.HOPPER, "&b世界文件夹", List.of(
                tr("&7路径 &8» &f{}", world.getWorldFolder().getAbsolutePath()))));

        controls(items, MenuType.WORLD, 0, 1, context);
        return finish(holder, items);
    }

    // ------------------------------------------------------------------ 玩家

    private Inventory buildPlayers(Player viewer, int page) {
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        players.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        int maxPage = Math.max(1, (int) Math.ceil(players.size() / (double) CONTENT.length));
        int current = clamp(page, maxPage);

        ServerMenuHolder holder = holder(MenuType.PLAYERS, current, null, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        if (players.isEmpty()) {
            add(items, slots, item(Material.GRAY_DYE, "&7当前没有玩家在线", List.of()));
        }

        int from = current * CONTENT.length;
        int limit = Math.min(from + CONTENT.length, players.size());
        for (int i = from; i < limit; i++) {
            Player target = players.get(i);
            double health = target.getHealth();
            add(items, slots, head(target, "&b" + target.getName(), List.of(
                    tr("&7世界 &8» &f{}", target.getWorld().getName()),
                    tr("&7模式 &8» &f{}", ServerStats.gameModeName(target.getGameMode())),
                    tr("&7延迟 &8» {} ms", FormatUtil.pingColor(target.getPing()) + target.getPing()),
                    tr("&7血量 &8» {}", FormatUtil.healthColor(health, 20.0D) + String.format(Locale.ROOT, "%.1f", health)),
                    target.isOp() ? "&7身份 &8» &cOP" : "&7身份 &8» &f普通玩家",
                    "",
                    "&e点击查看该玩家详情")),
                    (player, h) -> open(player, MenuType.PLAYER, 0, target.getName()));
        }

        controls(items, MenuType.PLAYERS, current, maxPage, null);
        return finish(holder, items);
    }

    private Inventory buildPlayer(Player viewer, String context) {
        ServerMenuHolder holder = holder(MenuType.PLAYER, 0, context, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        Player target = context == null ? null : Bukkit.getPlayerExact(context);
        if (target == null) {
            add(items, slots, item(Material.BARRIER, "&c玩家已离线", List.of(
                    tr("&7目标 &8» &f{}", context))));
            controls(items, MenuType.PLAYER, 0, 1, context);
            return finish(holder, items);
        }

        Location location = target.getLocation();
        double health = target.getHealth();

        add(items, slots, head(target, "&b" + target.getName(), List.of(
                tr("&7UUID &8» &f{}", target.getUniqueId()),
                tr("&7身份 &8» &f{}", target.isOp() ? "&cOP" : "普通玩家"))));

        add(items, slots, item(Material.COMPASS, "&b位置", List.of(
                tr("&7世界 &8» &f{}", location.getWorld().getName()),
                tr("&7坐标 &8» &f{}", location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ()),
                tr("&7朝向 &8» &f{} &7/ &f{}", String.format(Locale.ROOT, "%.1f", location.getYaw()),
                        String.format(Locale.ROOT, "%.1f", location.getPitch())))));

        add(items, slots, item(Material.DIAMOND_SWORD, "&b游戏状态", List.of(
                tr("&7模式 &8» &f{}", ServerStats.gameModeName(target.getGameMode())),
                tr("&7飞行 &8» &f{}", target.getAllowFlight() ? (target.isFlying() ? "飞行中" : "允许") : "不允许"))));

        add(items, slots, item(Material.GOLDEN_APPLE, "&b生存状态", List.of(
                tr("&7血量 &8» {} &7/ 20.0",
                        FormatUtil.healthColor(health, 20.0D) + String.format(Locale.ROOT, "%.1f", health)),
                tr("&7饥饿 &8» &f{} &7/ 20", target.getFoodLevel()),
                tr("&7等级 &8» &f{} &7经验 &f{}", target.getLevel(),
                        String.format(Locale.ROOT, "%.2f", target.getExp())))));

        add(items, slots, item(Material.CLOCK, "&b连接状态", List.of(
                tr("&7延迟 &8» {} ms", FormatUtil.pingColor(target.getPing()) + target.getPing()),
                tr("&7显示名 &8» &f{}", target.getDisplayName()))));

        if (plugin.setting("settings.show-player-ip", false) && has(viewer, "serverinfo.playerip")) {
            String address = target.getAddress() == null ? "N/A" : target.getAddress().getAddress().getHostAddress();
            add(items, slots, item(Material.NAME_TAG, "&b网络地址", List.of(tr("&7IP &8» &f{}", address))));
        }

        try {
            long ticks = target.getStatistic(Statistic.PLAY_ONE_MINUTE);
            add(items, slots, item(Material.EXPERIENCE_BOTTLE, "&b游戏时长", List.of(
                    tr("&7本服务器累计 &8» &f{}", FormatUtil.duration(viewer, ticks * 50L)))));
        } catch (Throwable ignored) {
            // 统计不可用时跳过
        }

        controls(items, MenuType.PLAYER, 0, 1, context);
        return finish(holder, items);
    }

    // ------------------------------------------------------------------ 插件

    private Inventory buildPlugins(Player viewer, int page) {
        List<Plugin> plugins = new ArrayList<>(List.of(Bukkit.getPluginManager().getPlugins()));
        plugins.sort(Comparator.comparing(Plugin::getName, String.CASE_INSENSITIVE_ORDER));
        int maxPage = Math.max(1, (int) Math.ceil(plugins.size() / (double) CONTENT.length));
        int current = clamp(page, maxPage);

        ServerMenuHolder holder = holder(MenuType.PLUGINS, current, null, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        int from = current * CONTENT.length;
        int limit = Math.min(from + CONTENT.length, plugins.size());
        for (int i = from; i < limit; i++) {
            Plugin target = plugins.get(i);
            List<String> lore = new ArrayList<>();
            lore.add(tr("&7版本 &8» &f{}", version(target)));
            lore.add(tr("&7状态 &8» {}", target.isEnabled() ? "&a已启用" : "&c已禁用"));
            List<String> authors = authors(target);
            if (!authors.isEmpty()) {
                lore.add(tr("&7作者 &8» &f{}", String.join(", ", authors)));
            }
            lore.add("");
            lore.add("&e点击查看插件详情");
            add(items, slots, item(target.isEnabled() ? Material.BOOK : Material.WRITABLE_BOOK,
                    "&b" + target.getName(), lore),
                    (player, h) -> open(player, MenuType.PLUGIN, 0, target.getName()));
        }

        controls(items, MenuType.PLUGINS, current, maxPage, null);
        return finish(holder, items);
    }

    private Inventory buildPlugin(Player viewer, String context) {
        ServerMenuHolder holder = holder(MenuType.PLUGIN, 0, context, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        Plugin target = context == null ? null : Bukkit.getPluginManager().getPlugin(context);
        if (target == null) {
            add(items, slots, item(Material.BARRIER, "&c插件不存在", List.of(
                    tr("&7目标 &8» &f{}", context))));
            controls(items, MenuType.PLUGIN, 0, 1, context);
            return finish(holder, items);
        }

        add(items, slots, item(target.isEnabled() ? Material.BOOK : Material.WRITABLE_BOOK,
                "&b" + target.getName(), List.of(
                        tr("&7完整名称 &8» &f{}", target.getDescription().getFullName()),
                        tr("&7版本 &8» &f{}", version(target)),
                        tr("&7状态 &8» {}", target.isEnabled() ? "&a已启用" : "&c已禁用"))));

        List<String> authors = authors(target);
        add(items, slots, item(Material.NAME_TAG, "&b作者", authors.isEmpty()
                ? List.of("&7未注明")
                : authors.stream().map(author -> "&7- &f" + author).toList()));

        List<String> description = new ArrayList<>();
        String text = target.getDescription().getDescription();
        if (text == null || text.isBlank()) {
            description.add("&7未注明");
        } else {
            for (String line : text.split("\\R")) {
                description.add("&7" + line);
            }
        }
        add(items, slots, item(Material.PAPER, "&b描述", description));

        String website = target.getDescription().getWebsite();
        if (website != null && !website.isBlank()) {
            add(items, slots, item(Material.FILLED_MAP, "&b网站", List.of("&7" + website)));
        }

        String apiVersion = target.getDescription().getAPIVersion();
        add(items, slots, item(Material.COMMAND_BLOCK, "&bAPI 版本", List.of(
                tr("&7版本 &8» &f{}", apiVersion == null ? "未注明" : apiVersion))));

        List<String> depend = target.getDescription().getDepend();
        List<String> softDepend = target.getDescription().getSoftDepend();
        List<String> dependencies = new ArrayList<>();
        dependencies.add(tr("&7前置依赖 &8» &f{}", depend.isEmpty() ? "无" : String.join(", ", depend)));
        dependencies.add(tr("&7软依赖 &8» &f{}", softDepend.isEmpty() ? "无" : String.join(", ", softDepend)));
        add(items, slots, item(Material.CHAIN, "&b依赖关系", dependencies));

        add(items, slots, item(Material.CHEST, "&b插件文件", List.of(
                tr("&7路径 &8» &f{}", pluginFile(target)))));

        controls(items, MenuType.PLUGIN, 0, 1, context);
        return finish(holder, items);
    }

    // ------------------------------------------------------------------ 运行时间

    private Inventory buildUptime(Player viewer) {
        ServerMenuHolder holder = holder(MenuType.UPTIME, 0, null, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        long uptime = runtime.getUptime();

        add(items, slots, item(Material.CLOCK, "&b服务端运行时间", List.of(
                tr("&7已运行 &8» &a{}", FormatUtil.duration(viewer, uptime)))));

        add(items, slots, item(Material.RED_BED, "&b启动时间", List.of(
                tr("&7时刻 &8» &f{}", FormatUtil.dateTime(runtime.getStartTime(), dateFormat(), timeZone())))));

        add(items, slots, item(Material.SUNFLOWER, "&b当前时间", List.of(
                tr("&7时刻 &8» &f{}", FormatUtil.dateTime(System.currentTimeMillis(), dateFormat(), timeZone())))));

        add(items, slots, item(Material.EXPERIENCE_BOTTLE, "&bJVM 运行时间", List.of(
                tr("&7已运行 &8» &f{}", FormatUtil.duration(viewer, runtime.getUptime())))));

        long systemUptime = HardwareInfo.systemUptime();
        if (systemUptime >= 0L) {
            add(items, slots, item(Material.IRON_BLOCK, "&b系统开机时长", List.of(
                    tr("&7已运行 &8» &f{}", FormatUtil.duration(viewer, systemUptime)))));
        }

        add(items, slots, item(Material.KNOWLEDGE_BOOK, "&bJVM", List.of(
                tr("&7名称 &8» &f{}", property("java.vm.name")),
                tr("&7版本 &8» &f{}", property("java.vm.version")))));

        controls(items, MenuType.UPTIME, 0, 1, null);
        return finish(holder, items);
    }

    // ------------------------------------------------------------------ 服务端信息

    private Inventory buildInfo(Player viewer) {
        ServerMenuHolder holder = holder(MenuType.INFO, 0, null, viewer);
        List<MenuItem> items = new ArrayList<>();
        Slots slots = new Slots();

        add(items, slots, item(Material.COMPASS, "&b服务端", List.of(
                tr("&7名称 &8» &f{}", Bukkit.getName()),
                tr("&7完整版本 &8» &f{}", Bukkit.getVersion()),
                tr("&7Bukkit &8» &f{}", ServerStats.bukkitVersion()),
                tr("&7Minecraft &8» &f{}", ServerStats.minecraftVersion()))));

        add(items, slots, item(Material.OAK_SIGN, "&bMOTD", List.of(
                tr("&7内容 &8» &f{}", Bukkit.getMotd()))));

        add(items, slots, item(Material.ENDER_PEARL, "&b监听地址", List.of(
                tr("&7IP &8» &f{}", Bukkit.getIp().isEmpty() ? "0.0.0.0" : Bukkit.getIp()),
                tr("&7端口 &8» &f{}", Bukkit.getPort()),
                tr("&7正版验证 &8» {}", Bukkit.getOnlineMode() ? "&a已开启" : "&c已关闭"))));

        add(items, slots, item(Material.PLAYER_HEAD, "&b玩家设置", List.of(
                tr("&7最大玩家数 &8» &f{}", Bukkit.getMaxPlayers()),
                tr("&7当前在线 &8» &f{}", ServerStats.onlineCount()))));

        add(items, slots, item(Material.SPYGLASS, "&b视距", List.of(
                tr("&7视距 &8» &f{} &7区块", Bukkit.getViewDistance()),
                tr("&7模拟距离 &8» &f{} &7区块", Bukkit.getSimulationDistance()))));

        add(items, slots, item(Material.HOPPER, "&b世界容器", List.of(
                tr("&7路径 &8» &f{}", Bukkit.getWorldContainer().getAbsolutePath()))));

        add(items, slots, item(Material.CHEST, "&b插件数量", List.of(
                tr("&7已安装 &8» &f{} &7个", Bukkit.getPluginManager().getPlugins().length))));

        add(items, slots, item(Material.SLIME_BALL, "&bJava", List.of(
                tr("&7版本 &8» &f{}", property("java.version")),
                tr("&7虚拟机 &8» &f{}", property("java.vm.name")),
                tr("&7厂商 &8» &f{}", property("java.vendor")))));

        add(items, slots, item(Material.IRON_BLOCK, "&b操作系统", List.of(
                tr("&7名称 &8» &f{} {}", HardwareInfo.osName(), HardwareInfo.osVersion()),
                tr("&7架构 &8» &f{}", HardwareInfo.osArch()))));

        add(items, slots, item(Material.BARREL, "&b硬盘占用", List.of(
                tr("&7分区 &8» {}", HardwareInfo.diskSummary()))));

        controls(items, MenuType.INFO, 0, 1, null);
        return finish(holder, items);
    }

    // ---------------------------------------------------------------- 公共部件

    /** 底部按钮行:返回 / 刷新 / 翻页 / 关闭。 */
    private void controls(List<MenuItem> items, MenuType type, int page, int maxPage, String context) {
        MenuType parent = type.parent();
        if (parent != null) {
            items.add(MenuItem.of(SLOT_BACK, item(Material.ARROW, "&e返回上级", List.of(
                    tr("&7返回 {}", title(parent, null)),
                    "&7或直接按 ESC 关闭")),
                    (player, h) -> open(player, parent, 0, null)));
        }

        items.add(MenuItem.of(SLOT_REFRESH, item(Material.CLOCK, "&b刷新", List.of(
                "&7重新读取当前页面数据")),
                (player, h) -> open(player, type, h.page(), h.context())));

        items.add(MenuItem.of(SLOT_CLOSE, item(Material.BARRIER, "&c关闭", List.of(
                "&7关闭菜单")),
                (player, h) -> player.closeInventory()));

        if (maxPage > 1) {
            if (page > 0) {
                items.add(MenuItem.of(SLOT_PREV, item(Material.SPECTRAL_ARROW, "&e上一页", List.of(
                        tr("&7第 &f{} &7/ {} 页", page, maxPage))),
                        (player, h) -> open(player, type, h.page() - 1, h.context())));
            }
            if (page + 1 < maxPage) {
                items.add(MenuItem.of(SLOT_NEXT, item(Material.SPECTRAL_ARROW, "&e下一页", List.of(
                        tr("&7第 &f{} &7/ {} 页", page + 2, maxPage))),
                        (player, h) -> open(player, type, h.page() + 1, h.context())));
            }
            items.add(MenuItem.of(SLOT_PAGE_INFO, item(Material.PAPER, tr("&f第 {} / {} 页", page + 1, maxPage),
                    List.of())));
        }
    }

    private ServerMenuHolder holder(MenuType type, int page, String context, Player viewer) {
        this.viewer = viewer;
        ServerMenuHolder holder = new ServerMenuHolder(type, page, context);
        Inventory inventory = Bukkit.createInventory(holder, SIZE,
                plugin.messages().component(this.viewer, title(type, context)));
        holder.attach(inventory);

        ItemStack border = item(material(plugin.setting("gui.border", "BLACK_STAINED_GLASS_PANE"),
                Material.BLACK_STAINED_GLASS_PANE), "&r", List.of());
        for (int slot : BORDER) {
            inventory.setItem(slot, border);
        }
        return holder;
    }

    /** 放置内容物品,再把剩下的空格填满。 */
    private Inventory finish(ServerMenuHolder holder, List<MenuItem> items) {
        Inventory inventory = holder.getInventory();
        for (MenuItem menuItem : items) {
            int slot = menuItem.slot();
            if (slot < 0 || slot >= inventory.getSize()) {
                continue;
            }
            inventory.setItem(slot, menuItem.item());
            holder.action(slot, menuItem.action());
        }

        ItemStack filler = item(material(plugin.setting("gui.filler", "GRAY_STAINED_GLASS_PANE"),
                Material.GRAY_STAINED_GLASS_PANE), "&r", List.of());
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (inventory.getItem(slot) == null) {
                inventory.setItem(slot, filler);
            }
        }
        return inventory;
    }

    private boolean add(List<MenuItem> items, Slots slots, ItemStack item) {
        return add(items, slots, item, null);
    }

    private boolean add(List<MenuItem> items, Slots slots, ItemStack item, MenuAction action) {
        int slot = slots.next();
        if (slot < 0) {
            return false;
        }
        items.add(action == null ? MenuItem.of(slot, item) : MenuItem.of(slot, item, action));
        return true;
    }

    private String title(MenuType type, String context) {
        if (context != null) {
            String template = switch (type) {
                case WORLD -> "&8世界: &f{}";
                case PLAYER -> "&8玩家: &f{}";
                case PLUGIN -> "&8插件: &f{}";
                case DISK -> "&8磁盘: &f{}";
                default -> null;
            };
            if (template != null) {
                return tr(template, context);
            }
        }
        return tr(plugin.setting("gui.titles." + type.titleKey(), "&8服务器面板"));
    }

    // ------------------------------------------------------------------ 物品

    private ItemStack item(Material material, String name, List<String> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(plugin.messages().component(this.viewer, name));
            meta.lore(lore.stream().map(line -> plugin.messages().component(this.viewer, line)).toList());
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** 带皮肤头颅;皮肤获取失败时退化为普通头颅,不影响菜单。 */
    private ItemStack head(Player owner, String name, List<String> lore) {
        ItemStack stack = item(Material.PLAYER_HEAD, name, lore);
        ItemMeta meta = stack.getItemMeta();
        if (meta instanceof SkullMeta skull) {
            try {
                skull.setOwningPlayer(owner);
                stack.setItemMeta(skull);
            } catch (Throwable ignored) {
                // 保持默认头颅
            }
        }
        return stack;
    }

    private static Material material(String name, Material fallback) {
        if (name == null || name.isBlank()) {
            return fallback;
        }
        Material material = Material.matchMaterial(name);
        return material == null ? fallback : material;
    }

    // ------------------------------------------------------------------ 文本

    /** 按当前 viewer 的语言渲染模板,{@code {}} 依次填入 {@code args}。 */
    private String tr(String template, Object... args) {
        return plugin.lang().get(this.viewer, template, args);
    }

    private String bar(double ratio) {
        return FormatUtil.ratioBar(ratio,
                plugin.setting("settings.bar-width", 10),
                plugin.setting("settings.unicode-bar", true));
    }

    private String dateFormat() {
        return plugin.setting("settings.date-format", "yyyy-MM-dd HH:mm:ss");
    }

    /** "已用 / 总量",数值不可信时显示 N/A(32 位平台 JDK 会返回负的空闲内存)。 */
    private static String physicalMemoryLine() {
        long[] memory = HardwareInfo.physicalMemory();
        return memory == null
                ? "&7N/A"
                : "&f" + FormatUtil.bytes(memory[1]) + " &7/ &f" + FormatUtil.bytes(memory[0]);
    }

    private String timeZone() {
        return plugin.setting("settings.time-zone", "Asia/Shanghai");
    }

    private String tpsLine(double[] tps, int index) {
        if (tps == null || tps.length <= index) {
            return "&7N/A";
        }
        return FormatUtil.tps(tps[index]);
    }

    private String tickLine() {
        double tickTime = ServerStats.averageTickTime();
        return tickTime < 0.0D
                ? "&7N/A"
                : FormatUtil.tickColor(tickTime) + String.format(Locale.ROOT, "%.2f ms", tickTime);
    }

    private String loadText() {
        double[] averages = plugin.sampler().loadAverages();
        if (averages == null || averages.length == 0) {
            return "N/A";
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < averages.length; i++) {
            if (i > 0) {
                text.append(" / ");
            }
            text.append(String.format(Locale.ROOT, "%.2f", averages[i]));
        }
        if (plugin.sampler().loadEstimated()) {
            text.append(' ').append(tr("&7(由 CPU 占用估算)"));
        }
        return text.toString();
    }

    private static String property(String key) {
        return System.getProperty(key, "N/A");
    }

    private static String version(Plugin plugin) {
        try {
            return plugin.getDescription().getVersion();
        } catch (Throwable ignored) {
            return "?";
        }
    }

    private static List<String> authors(Plugin plugin) {
        try {
            return plugin.getDescription().getAuthors();
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    private static String pluginFile(Plugin plugin) {
        try {
            return new java.io.File(plugin.getClass().getProtectionDomain().getCodeSource().getLocation().toURI())
                    .getAbsolutePath();
        } catch (Throwable ignored) {
            return "N/A";
        }
    }

    private static Material environmentIcon(World world) {
        return switch (world.getEnvironment()) {
            case NETHER -> Material.NETHERRACK;
            case THE_END -> Material.END_STONE;
            default -> Material.GRASS_BLOCK;
        };
    }

    private static Material tpsIcon(double tps) {
        if (tps >= 19.0D) {
            return Material.LIME_DYE;
        }
        if (tps >= 16.0D) {
            return Material.YELLOW_DYE;
        }
        return Material.RED_DYE;
    }

    private boolean has(Player viewer, String node) {
        return viewer == null || viewer.hasPermission(node);
    }

    private static int clamp(int page, int maxPage) {
        return Math.min(Math.max(page, 0), Math.max(0, maxPage - 1));
    }

    /** 顺序分配内容区槽位的游标。 */
    private static final class Slots {

        private int index;

        int next() {
            return index < CONTENT.length ? CONTENT[index++] : -1;
        }

        boolean hasNext() {
            return index < CONTENT.length;
        }
    }
}
