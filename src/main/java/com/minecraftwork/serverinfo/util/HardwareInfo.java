package com.minecraftwork.serverinfo.util;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * 宿主机硬件与操作系统信息读取。
 *
 * <p>Linux 下优先直接解析 {@code /proc},因为部分平台(如 32 位树莓派系统)上
 * JDK 的 {@code com.sun.management} 会给出错误数值;其余平台回退到 JDK 接口。
 * 所有数值在返回前都做合理性校验,不可信时返回 {@code -1} / {@code null},
 * 由调用方显示 "N/A",而不是把错误数字展示给服主。</p>
 */
public final class HardwareInfo {

    private HardwareInfo() {
    }

    /** 一个磁盘分区的容量信息。 */
    public record DiskInfo(String name, String path, long total, long free, long usable) {

        public long used() {
            return Math.max(0L, total - usable);
        }

        public double usedRatio() {
            return total <= 0L ? -1.0D : used() / (double) total;
        }
    }

    private static String cachedCpuModel;
    private static String cachedCpuVendor;
    private static String cachedDeviceModel;
    private static boolean cpuLoaded;

    // ------------------------------------------------------------------ 系统

    public static String osName() {
        return System.getProperty("os.name", "Unknown");
    }

    public static String osVersion() {
        return System.getProperty("os.version", "Unknown");
    }

    public static String osArch() {
        return System.getProperty("os.arch", "Unknown");
    }

    public static int processors() {
        return Runtime.getRuntime().availableProcessors();
    }

    /** JDK 扩展接口,不可用时返回 null。 */
    public static com.sun.management.OperatingSystemMXBean bean() {
        OperatingSystemMXBean base = ManagementFactory.getOperatingSystemMXBean();
        return base instanceof com.sun.management.OperatingSystemMXBean sun ? sun : null;
    }

    // ------------------------------------------------------------------ 内存

    /**
     * 物理内存总量(字节)。
     *
     * <p>Linux 读 {@code /proc/meminfo} 的 MemTotal,其余平台用 JDK 接口。</p>
     */
    public static long totalPhysicalMemory() {
        long fromProc = memInfoBytes("MemTotal");
        if (fromProc > 0L) {
            return fromProc;
        }
        com.sun.management.OperatingSystemMXBean bean = bean();
        if (bean == null) {
            return -1L;
        }
        try {
            return bean.getTotalMemorySize();
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    /**
     * 可用物理内存(字节)。
     *
     * <p>优先 {@code MemAvailable}(内核估算的"还能拿来用"的内存,比 MemFree 更接近真实可用量),
     * 其次 MemFree,最后才用 JDK 接口。</p>
     */
    public static long availablePhysicalMemory() {
        long fromProc = memInfoBytes("MemAvailable");
        if (fromProc <= 0L) {
            fromProc = memInfoBytes("MemFree");
        }
        if (fromProc > 0L) {
            return fromProc;
        }
        com.sun.management.OperatingSystemMXBean bean = bean();
        if (bean == null) {
            return -1L;
        }
        try {
            return bean.getFreeMemorySize();
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    /** 兼容旧调用:等价于 {@link #availablePhysicalMemory()}。 */
    public static long freePhysicalMemory() {
        return availablePhysicalMemory();
    }

    /**
     * 物理内存用量。
     *
     * <p>做过合理性校验:空闲为负、或空闲大于总量时返回 null。
     * (32 位平台上 {@code getFreeMemorySize()} 会返回负数,直接用会出现
     * "已用 &gt; 总量" 这种不可能的结果。)</p>
     *
     * @return {@code [总量, 已用]} ,数值不可信时返回 null
     */
    public static long[] physicalMemory() {
        long total = totalPhysicalMemory();
        long available = availablePhysicalMemory();
        if (total <= 0L || available < 0L || available > total) {
            return null;
        }
        return new long[]{total, total - available};
    }

    /**
     * 交换空间用量。
     *
     * @return {@code [总量, 已用]} ,未启用交换或数值不可信时返回 null
     */
    public static long[] swapMemory() {
        long total = memInfoBytes("SwapTotal");
        long free = memInfoBytes("SwapFree");
        if (total <= 0L) {
            com.sun.management.OperatingSystemMXBean bean = bean();
            if (bean != null) {
                try {
                    total = bean.getTotalSwapSpaceSize();
                } catch (Throwable ignored) {
                    total = -1L;
                }
                try {
                    free = bean.getFreeSwapSpaceSize();
                } catch (Throwable ignored) {
                    free = -1L;
                }
            }
        }
        if (total <= 0L || free < 0L || free > total) {
            return null;
        }
        return new long[]{total, total - free};
    }

    public static long committedVirtualMemory() {
        com.sun.management.OperatingSystemMXBean bean = bean();
        if (bean == null) {
            return -1L;
        }
        try {
            return bean.getCommittedVirtualMemorySize();
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    private static long memInfoBytes(String key) {
        return memInfoBytes(readProcFile("/proc/meminfo"), key);
    }

    /**
     * 从 {@code /proc/meminfo} 文本中取某个键的值并换算成字节。
     *
     * <p>必须整键匹配:MemFree / MemAvailable / MemTotal、SwapFree / SwapCached
     * 彼此互为前缀,用 contains 之类的写法会取错值。抽成纯函数是为了能脱离
     * Linux 主机自检(和 {@link #parseCpu(String)} 同理)。</p>
     *
     * @param content /proc/meminfo 全文,可为 null
     * @return 字节数;键不存在或格式异常返回 -1
     */
    static long memInfoBytes(String content, String key) {
        if (content == null) {
            return -1L;
        }
        for (String line : content.split("\\R")) {
            int split = line.indexOf(':');
            if (split <= 0) {
                continue;
            }
            if (!line.substring(0, split).trim().equalsIgnoreCase(key)) {
                continue;
            }
            String value = line.substring(split + 1).trim();
            int space = value.indexOf(' ');
            if (space > 0) {
                value = value.substring(0, space);
            }
            try {
                return Long.parseLong(value.trim()) * 1024L;
            } catch (NumberFormatException ignored) {
                return -1L;
            }
        }
        return -1L;
    }

    // ------------------------------------------------------------------ CPU

    /** CPU 型号(核心),尽量给出可读名称。 */
    public static String cpuModel() {
        loadCpuOnce();
        return cachedCpuModel;
    }

    /** CPU 厂商 / 指令集实现者,未知时返回 null。 */
    public static String cpuVendor() {
        loadCpuOnce();
        return cachedCpuVendor;
    }

    /**
     * 整机型号(如树莓派的 "Raspberry Pi 4 Model B Rev 1.5"),非 ARM 单板机上通常为 null。
     *
     * <p>注意它与 {@link #cpuModel()} 是两回事:ARM 的 {@code /proc/cpuinfo} 里
     * {@code Model} 字段描述的是整块板子,不是 CPU。</p>
     */
    public static String deviceModel() {
        loadCpuOnce();
        return cachedDeviceModel;
    }

    private static synchronized void loadCpuOnce() {
        if (cpuLoaded) {
            return;
        }
        String[] parsed = parseCpu(readProcFile("/proc/cpuinfo"));
        String model = parsed[0];
        String vendor = parsed[1];
        String device = parsed[2];

        if (model == null && osName().toLowerCase(Locale.ROOT).startsWith("windows")) {
            // Windows 下从注册表读取真实 CPU 名称,PROCESSOR_IDENTIFIER 只有家族代号
            String[] fromRegistry = readWindowsCpu();
            if (fromRegistry != null) {
                model = fromRegistry[0];
                if (vendor == null) {
                    vendor = fromRegistry[1];
                }
            }
        }
        if (model == null) {
            String identifier = System.getenv("PROCESSOR_IDENTIFIER");
            if (identifier != null && !identifier.isBlank()) {
                model = identifier.trim();
                int comma = model.lastIndexOf(',');
                if (comma > 0) {
                    if (vendor == null) {
                        vendor = model.substring(comma + 1).trim();
                    }
                    model = model.substring(0, comma).trim();
                }
            }
        }
        if (model == null) {
            model = System.getProperty("os.arch", "Unknown");
        }

        cachedCpuModel = model;
        cachedCpuVendor = vendor;
        cachedDeviceModel = device;
        cpuLoaded = true;
    }

    /**
     * 解析 {@code /proc/cpuinfo} 文本。
     *
     * <p>字段优先级按平台差异设计:x86 与部分 arm64 有 "model name";
     * 32 位 ARM 只有 "Processor";树莓派一类单板机另有 "CPU part"(CPU 核心)、
     * "Hardware"(SoC) 与 "Model"(整机型号 —— 绝不能当成 CPU 型号)。</p>
     *
     * <p>抽成纯函数是为了能脱离真实硬件自检。</p>
     *
     * @param content /proc/cpuinfo 全文,可为 null
     * @return {@code [CPU 型号, 厂商, 整机型号]} ,共 3 项,缺失为 null
     */
    static String[] parseCpu(String content) {
        String model = field(content, "model name", false);
        if (model == null) {
            // 大小写敏感:否则会匹配到每个核心的 "processor : 0"
            model = field(content, "Processor", true);
        }
        String vendor = field(content, "vendor_id", false);
        if (vendor == null) {
            vendor = implementerName(field(content, "CPU implementer", false));
        }
        String soc = field(content, "Hardware", false);
        String part = armPartName(field(content, "CPU part", false));
        String architecture = field(content, "CPU architecture", false);
        String device = field(content, "Model", false);

        if (model == null) {
            model = part;
        }

        // 补充 SoC 与 ARM 架构版本,避免只显示一个代号
        StringBuilder suffix = new StringBuilder();
        if (soc != null && !soc.equalsIgnoreCase(model)) {
            suffix.append(soc);
        }
        if (architecture != null && (model == null || !model.startsWith("ARMv"))) {
            if (suffix.length() > 0) {
                suffix.append(' ');
            }
            suffix.append("ARMv").append(architecture);
        }
        if (model == null) {
            model = suffix.length() == 0 ? null : suffix.toString();
            suffix.setLength(0);
        } else if (suffix.length() > 0) {
            model = model + " (" + suffix + ")";
        }

        return new String[]{model, vendor, device};
    }

    /**
     * 取 /proc/cpuinfo 中某个字段的值。
     *
     * @param caseSensitive 是否区分大小写
     */
    private static String field(String content, String key, boolean caseSensitive) {
        if (content == null) {
            return null;
        }
        for (String line : content.split("\\R")) {
            int split = line.indexOf(':');
            if (split <= 0) {
                continue;
            }
            String name = line.substring(0, split).trim();
            boolean match = caseSensitive ? name.equals(key) : name.equalsIgnoreCase(key);
            if (!match) {
                continue;
            }
            String value = line.substring(split + 1).trim();
            // 跳过 "processor : 0" 这类纯数字值
            if (value.isEmpty() || value.chars().allMatch(Character::isDigit)) {
                continue;
            }
            return value;
        }
        return null;
    }

    /** ARM 的 CPU part 编号 → 核心名称。 */
    private static String armPartName(String part) {
        if (part == null) {
            return null;
        }
        return switch (part.trim().toLowerCase(Locale.ROOT)) {
            case "0xc05" -> "ARM Cortex-A5";
            case "0xc07" -> "ARM Cortex-A7";
            case "0xc08" -> "ARM Cortex-A8";
            case "0xc09" -> "ARM Cortex-A9";
            case "0xc0d" -> "ARM Cortex-A12";
            case "0xc0e" -> "ARM Cortex-A17";
            case "0xc0f" -> "ARM Cortex-A15";
            case "0xd01" -> "ARM Cortex-A32";
            case "0xd03" -> "ARM Cortex-A53";
            case "0xd04" -> "ARM Cortex-A35";
            case "0xd05" -> "ARM Cortex-A55";
            case "0xd07" -> "ARM Cortex-A57";
            case "0xd08" -> "ARM Cortex-A72";
            case "0xd09" -> "ARM Cortex-A73";
            case "0xd0a" -> "ARM Cortex-A75";
            case "0xd0b" -> "ARM Cortex-A76";
            case "0xd0c" -> "ARM Neoverse-N1";
            case "0xd0d" -> "ARM Cortex-A77";
            case "0xd40" -> "ARM Neoverse-V1";
            case "0xd41" -> "ARM Cortex-A78";
            case "0xd44" -> "ARM Cortex-X1";
            case "0xd46" -> "ARM Cortex-A510";
            case "0xd47" -> "ARM Cortex-A710";
            case "0xd48" -> "ARM Cortex-X2";
            case "0xd4d" -> "ARM Cortex-A715";
            case "0xd4e" -> "ARM Cortex-X3";
            default -> null;
        };
    }

    /** ARM implementer 编号 → 厂商名称。 */
    private static String implementerName(String implementer) {
        if (implementer == null) {
            return null;
        }
        return switch (implementer.trim().toLowerCase(Locale.ROOT)) {
            case "0x41" -> "ARM";
            case "0x42" -> "Broadcom";
            case "0x43" -> "Cavium";
            case "0x4e" -> "NVIDIA";
            case "0x51" -> "Qualcomm";
            case "0x53" -> "Samsung";
            case "0x61" -> "Apple";
            default -> null;
        };
    }

    /**
     * Windows: 通过 reg query 读取 CPU 名称与厂商。
     *
     * @return {@code [型号, 厂商]} ,读取失败返回 null
     */
    private static String[] readWindowsCpu() {
        Process process = null;
        try {
            process = new ProcessBuilder("reg", "query",
                    "HKLM\\HARDWARE\\DESCRIPTION\\System\\CentralProcessor\\0")
                    .redirectErrorStream(true)
                    .start();
            if (!process.waitFor(2L, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return null;
            }
            String output = new String(process.getInputStream().readAllBytes(), Charset.defaultCharset());
            String model = null;
            String vendor = null;
            for (String line : output.split("\\R")) {
                String trimmed = line.trim();
                int marker = trimmed.indexOf("REG_SZ");
                if (marker < 0) {
                    continue;
                }
                String name = trimmed.substring(0, marker).trim();
                String value = trimmed.substring(marker + "REG_SZ".length()).trim();
                if (name.equalsIgnoreCase("ProcessorNameString")) {
                    model = value;
                } else if (name.equalsIgnoreCase("VendorIdentifier")) {
                    vendor = value;
                }
            }
            if (model != null && !model.isEmpty()) {
                return new String[]{model, vendor};
            }
        } catch (Throwable ignored) {
            if (process != null) {
                process.destroyForcibly();
            }
        }
        return null;
    }

    private static String readProcFile(String path) {
        try {
            Path file = Paths.get(path);
            return Files.isReadable(file) ? Files.readString(file) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ------------------------------------------------------------- 负载与运行时间

    /**
     * 系统负载均值 [1分钟, 5分钟, 15分钟]。
     * Linux 下读取 /proc/loadavg;其余系统只能取到 1 分钟均值。
     */
    public static double[] loadAverages() {
        String content = readProcFile("/proc/loadavg");
        if (content != null) {
            String[] parts = content.trim().split("\\s+");
            if (parts.length >= 3) {
                try {
                    return new double[]{
                            Double.parseDouble(parts[0]),
                            Double.parseDouble(parts[1]),
                            Double.parseDouble(parts[2])
                    };
                } catch (NumberFormatException ignored) {
                    // 落到下面的通用实现
                }
            }
        }
        try {
            double average = ManagementFactory.getOperatingSystemMXBean().getSystemLoadAverage();
            return average < 0 ? new double[0] : new double[]{average};
        } catch (Throwable ignored) {
            return new double[0];
        }
    }

    /** 系统开机时长(毫秒),不可用时返回 -1。 */
    public static long systemUptime() {
        String content = readProcFile("/proc/uptime");
        if (content != null) {
            String[] parts = content.trim().split("\\s+");
            if (parts.length >= 1) {
                try {
                    return (long) (Double.parseDouble(parts[0]) * 1000.0D);
                } catch (NumberFormatException ignored) {
                    return -1L;
                }
            }
        }
        return -1L;
    }

    // ------------------------------------------------------------------ 磁盘

    /** 列出磁盘分区容量;此处不对文件树做递归统计,避免 IO 阻塞。 */
    public static List<DiskInfo> disks() {
        List<DiskInfo> result = new ArrayList<>();
        try {
            File[] roots = File.listRoots();
            if (roots == null) {
                return result;
            }
            for (File root : roots) {
                long total = root.getTotalSpace();
                if (total <= 0L) {
                    continue;
                }
                String path = root.getAbsolutePath();
                String name = path.endsWith(File.separator)
                        ? path.substring(0, path.length() - File.separator.length())
                        : path;
                if (name.isEmpty()) {
                    name = path;
                }
                result.add(new DiskInfo(name, path, total, root.getFreeSpace(), root.getUsableSpace()));
            }
        } catch (Throwable ignored) {
            // 忽略
        }
        result.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return result;
    }

    /** 硬盘使用率的简短描述,例如 "C: &a34.0%"。 */
    public static String diskSummary() {
        List<DiskInfo> disks = disks();
        if (disks.isEmpty()) {
            return "N/A";
        }
        StringBuilder builder = new StringBuilder();
        for (DiskInfo disk : disks) {
            if (builder.length() > 0) {
                builder.append(" &7| ");
            }
            builder.append("&f").append(disk.name()).append(' ')
                    .append(FormatUtil.ratioColor(disk.usedRatio()))
                    .append(FormatUtil.percent(disk.usedRatio()));
        }
        return builder.toString();
    }
}
