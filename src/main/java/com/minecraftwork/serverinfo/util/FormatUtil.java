package com.minecraftwork.serverinfo.util;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** 数值、容量、时间与颜色的格式化工具。 */
public final class FormatUtil {

    private static final long KB = 1024L;
    private static final long MB = KB * 1024L;
    private static final long GB = MB * 1024L;
    private static final long TB = GB * 1024L;

    private static final String DEFAULT_PATTERN = "yyyy-MM-dd HH:mm:ss";

    private FormatUtil() {
    }

    /** 字节数 → 人类可读容量。 */
    public static String bytes(long value) {
        if (value < 0) {
            return "N/A";
        }
        if (value >= TB) {
            return String.format(Locale.ROOT, "%.2f TB", value / (double) TB);
        }
        if (value >= GB) {
            return String.format(Locale.ROOT, "%.2f GB", value / (double) GB);
        }
        if (value >= MB) {
            return String.format(Locale.ROOT, "%.1f MB", value / (double) MB);
        }
        if (value >= KB) {
            return String.format(Locale.ROOT, "%.1f KB", value / (double) KB);
        }
        return value + " B";
    }

    /** 千位分隔的大数字。 */
    public static String count(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    /** 0.0 ~ 1.0 的比例 → 百分比文本,负数视为不可用。 */
    public static String percent(double ratio) {
        if (ratio < 0 || Double.isNaN(ratio) || Double.isInfinite(ratio)) {
            return "N/A";
        }
        return String.format(Locale.ROOT, "%.1f%%", ratio * 100.0D);
    }

    /** 生成带颜色的进度条。 */
    public static String ratioBar(double ratio, int width, boolean unicode) {
        double safe = (Double.isNaN(ratio) || ratio < 0) ? 0.0D : Math.min(1.0D, ratio);
        int cells = Math.max(1, width);
        int filled = (int) Math.round(safe * cells);
        char solid = unicode ? '\u2588' : '#';
        char empty = unicode ? '\u2591' : '-';
        StringBuilder builder = new StringBuilder("&8[");
        builder.append(ratioColor(safe));
        for (int i = 0; i < filled; i++) {
            builder.append(solid);
        }
        builder.append("&7");
        for (int i = filled; i < cells; i++) {
            builder.append(empty);
        }
        builder.append("&8]");
        return builder.toString();
    }

    /** 时间差 → "3天 4小时 12分 5秒"。 */
    public static String duration(long millis) {
        return duration(null, millis);
    }

    /** 时间差,单位词按看的人的语言渲染({@code who} 可为 null,回退服务器默认语言)。 */
    public static String duration(org.bukkit.command.CommandSender who, long millis) {
        if (millis < 0) {
            return "N/A";
        }
        long seconds = millis / 1000L;
        long days = seconds / 86400L;
        seconds %= 86400L;
        long hours = seconds / 3600L;
        seconds %= 3600L;
        long minutes = seconds / 60L;
        seconds %= 60L;

        if (days > 0) {
            return Lang.translate(who, "{} 天 {} 小时 {} 分 {} 秒", days, hours, minutes, seconds);
        }
        if (hours > 0) {
            return Lang.translate(who, "{} 小时 {} 分 {} 秒", hours, minutes, seconds);
        }
        if (minutes > 0) {
            return Lang.translate(who, "{} 分 {} 秒", minutes, seconds);
        }
        return Lang.translate(who, "{} 秒", seconds);
    }

    /** 时间戳 → 指定格式与时区的文本。 */
    public static String dateTime(long epochMillis, String pattern, String zoneId) {
        if (epochMillis <= 0L) {
            return "N/A";
        }
        String safePattern = (pattern == null || pattern.isEmpty()) ? DEFAULT_PATTERN : pattern;
        try {
            ZoneId zone = (zoneId == null || zoneId.isEmpty()) ? ZoneId.systemDefault() : ZoneId.of(zoneId);
            return DateTimeFormatter.ofPattern(safePattern, Locale.ROOT)
                    .withZone(zone)
                    .format(Instant.ofEpochMilli(epochMillis));
        } catch (Throwable ignored) {
            try {
                return DateTimeFormatter.ofPattern(DEFAULT_PATTERN, Locale.ROOT)
                        .withZone(ZoneId.systemDefault())
                        .format(Instant.ofEpochMilli(epochMillis));
            } catch (Throwable ignoredToo) {
                return "N/A";
            }
        }
    }

    // ------------------------------------------------------------------ 颜色

    public static String ratioColor(double ratio) {
        if (ratio < 0 || Double.isNaN(ratio)) {
            return "&7";
        }
        if (ratio < 0.60D) {
            return "&a";
        }
        if (ratio < 0.85D) {
            return "&e";
        }
        return "&c";
    }

    public static String tpsColor(double tps) {
        if (tps >= 19.0D) {
            return "&a";
        }
        if (tps >= 16.0D) {
            return "&e";
        }
        if (tps >= 10.0D) {
            return "&6";
        }
        return "&c";
    }

    public static String tps(double tps) {
        double clamped = Math.min(Math.max(tps, 0.0D), 20.0D);
        return tpsColor(clamped) + String.format(Locale.ROOT, "%.2f", clamped);
    }

    public static String tickColor(double millis) {
        if (millis <= 50.0D) {
            return "&a";
        }
        if (millis <= 65.0D) {
            return "&e";
        }
        if (millis <= 100.0D) {
            return "&6";
        }
        return "&c";
    }

    public static String pingColor(int ping) {
        if (ping < 0) {
            return "&7";
        }
        if (ping < 60) {
            return "&a";
        }
        if (ping < 150) {
            return "&e";
        }
        if (ping < 300) {
            return "&6";
        }
        return "&c";
    }

    public static String healthColor(double health, double max) {
        if (max <= 0) {
            return "&7";
        }
        double ratio = health / max;
        if (ratio > 0.60D) {
            return "&a";
        }
        if (ratio > 0.30D) {
            return "&e";
        }
        return "&c";
    }
}
