package com.minecraftwork.serverinfo.util;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.Locale;

/**
 * 指令与箱子菜单共用的服务端数据读取与文本格式化。
 *
 * <p>把 TPS 反射调用、世界/实体统计、名称本地化等逻辑集中在这里,
 * 保证聊天栏与 GUI 两种展示方式的数据与措辞完全一致。</p>
 */
public final class ServerStats {

    private ServerStats() {
    }

    // ------------------------------------------------------------------ TPS

    /**
     * 读取 Paper 的 TPS 数据 (1/5/15 分钟)。
     *
     * <p>使用反射调用,以便在非 Paper 服务端上优雅降级而不是抛错。</p>
     */
    public static double[] tps() {
        try {
            Object value = Bukkit.getServer().getClass().getMethod("getTPS").invoke(Bukkit.getServer());
            if (value instanceof double[] array) {
                return array;
            }
        } catch (Throwable ignored) {
            // 非 Paper 端
        }
        return null;
    }

    /** 读取 Paper 的平均 Tick 耗时(毫秒),不支持时返回 -1。 */
    public static double averageTickTime() {
        try {
            Object value = Bukkit.getServer().getClass().getMethod("getAverageTickTime").invoke(Bukkit.getServer());
            if (value instanceof Double average) {
                return average;
            }
        } catch (Throwable ignored) {
            // 非 Paper 端
        }
        return -1.0D;
    }

    public static String tpsText(double[] tps) {
        if (tps == null || tps.length < 3) {
            return "&7N/A";
        }
        return FormatUtil.tps(tps[0]) + " &7/ " + FormatUtil.tps(tps[1]) + " &7/ " + FormatUtil.tps(tps[2]);
    }

    public static String tpsStatus(double[] tps) {
        if (tps == null || tps.length < 1) {
            return "&7无法评估";
        }
        double current = tps[0];
        if (current >= 19.5D) {
            return "&a流畅";
        }
        if (current >= 18.0D) {
            return "&a良好";
        }
        if (current >= 15.0D) {
            return "&e轻微卡顿";
        }
        if (current >= 10.0D) {
            return "&6明显卡顿";
        }
        return "&c严重卡顿";
    }

    // ------------------------------------------------------------- 服务端信息

    public static String bukkitVersion() {
        return Bukkit.getBukkitVersion();
    }

    public static String minecraftVersion() {
        String bukkit = Bukkit.getBukkitVersion();
        int dash = bukkit.indexOf('-');
        return dash > 0 ? bukkit.substring(0, dash) : bukkit;
    }

    public static int onlineCount() {
        return Bukkit.getOnlinePlayers().size();
    }

    public static double averagePing(Collection<? extends Player> players) {
        if (players == null || players.isEmpty()) {
            return 0.0D;
        }
        return players.stream().mapToInt(Player::getPing).average().orElse(0.0D);
    }

    public static int worstPing(Collection<? extends Player> players) {
        if (players == null || players.isEmpty()) {
            return 0;
        }
        return players.stream().mapToInt(Player::getPing).max().orElse(0);
    }

    /** @return {@code [区块数, 实体数, 生物数]} */
    public static long[] worldTotals() {
        long chunks = 0L;
        long entities = 0L;
        long living = 0L;
        for (World world : Bukkit.getWorlds()) {
            chunks += world.getLoadedChunks().length;
            entities += world.getEntities().size();
            living += world.getLivingEntities().size();
        }
        return new long[]{chunks, entities, living};
    }

    // --------------------------------------------------------------- 名称本地化

    public static String environmentName(World.Environment environment) {
        return switch (environment) {
            case NORMAL -> "主世界";
            case NETHER -> "下界";
            case THE_END -> "末地";
            default -> environment.name();
        };
    }

    public static String difficultyName(String difficulty) {
        return switch (difficulty.toUpperCase(Locale.ROOT)) {
            case "PEACEFUL" -> "和平";
            case "EASY" -> "简单";
            case "NORMAL" -> "普通";
            case "HARD" -> "困难";
            default -> difficulty;
        };
    }

    public static String gameModeName(GameMode gameMode) {
        return switch (gameMode) {
            case SURVIVAL -> "生存";
            case CREATIVE -> "创造";
            case ADVENTURE -> "冒险";
            case SPECTATOR -> "旁观";
        };
    }

    /** 游戏内时间 → "13:30 夜晚"(按 who 的语言显示昼夜,who 可为 null)。 */
    public static String clock(long time) {
        return clock(null, time);
    }

    /** 游戏内时间,昼夜词按看的人的语言渲染。 */
    public static String clock(org.bukkit.command.CommandSender who, long time) {
        long ticks = ((time % 24000L) + 24000L) % 24000L;
        long hours = (ticks / 1000L + 6L) % 24L;
        long minutes = (ticks % 1000L) * 60L / 1000L;
        String period = ticks < 12000L
                ? Lang.translate(who, "&e白天")
                : Lang.translate(who, "&9夜晚");
        return String.format(Locale.ROOT, "%02d:%02d ", hours, minutes) + period;
    }

    public static String weather(World world) {
        if (world.isThundering()) {
            return "&9雷暴";
        }
        if (world.hasStorm()) {
            return "&b降雨";
        }
        return "&e晴朗";
    }
}
