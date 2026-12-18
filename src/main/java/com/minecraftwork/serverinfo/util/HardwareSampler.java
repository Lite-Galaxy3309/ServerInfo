package com.minecraftwork.serverinfo.util;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * CPU 负载采样器。
 *
 * <p>{@code getCpuLoad()} 反映的是两次调用之间的平均占用,单次调用往往返回
 * {@code -1},因此这里异步定时采样并缓存结果,指令查询时直接读取缓存值,
 * 既准确又不会给主线程带来开销。</p>
 */
public final class HardwareSampler {

    private final Plugin plugin;

    private volatile double systemCpuLoad = -1.0D;
    private volatile double processCpuLoad = -1.0D;
    private volatile double[] loadAverages = new double[0];
    private volatile boolean loadEstimated;

    /** JDK 第一次调用 getCpuLoad / getProcessCpuLoad 时统计的是进程启动至今的数据,不可信。 */
    private volatile boolean primed;

    private BukkitTask task;

    public HardwareSampler(Plugin plugin) {
        this.plugin = plugin;
    }

    /** 启动采样(重复调用会先停止旧任务)。 */
    public void start() {
        stop();
        long interval = Math.max(20L, plugin.getConfig().getLong("settings.cpu-sample-interval-ticks", 40L));
        // 预热一次,让 JDK 建立内部基准
        sample();
        try {
            this.task = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::sample, interval, interval);
        } catch (Throwable throwable) {
            plugin.getLogger().warning("无法启动 CPU 采样任务: " + throwable.getMessage());
        }
        // 预热 CPU 型号与磁盘信息(Windows 下需要查询一次注册表),避免首次查询阻塞主线程
        try {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    HardwareInfo.cpuModel();
                    HardwareInfo.disks();
                } catch (Throwable ignored) {
                    // 忽略
                }
            });
        } catch (Throwable ignored) {
            // 忽略
        }
    }

    public void stop() {
        if (task != null) {
            try {
                task.cancel();
            } catch (Throwable ignored) {
                // 忽略
            }
            task = null;
        }
    }

    public void restart() {
        stop();
        start();
    }

    /** 采样一次;只在异步线程或启用阶段调用。 */
    public void sample() {
        double systemSample = -1.0D;
        double processSample = -1.0D;
        try {
            com.sun.management.OperatingSystemMXBean bean = HardwareInfo.bean();
            if (bean != null) {
                systemSample = bean.getCpuLoad();
                processSample = bean.getProcessCpuLoad();
            }
        } catch (Throwable ignored) {
            // 平台不支持时保持 -1
        }

        if (!primed) {
            // 首次调用只用于让 JDK 建立基准,结果丢弃,否则会显示 "系统 0.0% / 进程 100.0%" 这类错误数值
            primed = true;
        } else {
            if (systemSample >= 0.0D) {
                this.systemCpuLoad = systemSample;
            }
            if (processSample >= 0.0D) {
                this.processCpuLoad = processSample;
            }
        }
        try {
            double[] averages = HardwareInfo.loadAverages();
            if (averages == null || averages.length == 0) {
                // Windows 等系统不提供负载均值,用 CPU 占用 × 核心数做近似估算
                double system = this.systemCpuLoad;
                if (system >= 0.0D) {
                    this.loadEstimated = true;
                    averages = new double[]{system * Runtime.getRuntime().availableProcessors()};
                }
            } else {
                this.loadEstimated = false;
            }
            this.loadAverages = averages == null ? new double[0] : averages;
        } catch (Throwable ignored) {
            // 忽略
        }
    }

    /** 整机 CPU 占用 0.0 ~ 1.0,不可用为 -1。 */
    public double systemCpuLoad() {
        return systemCpuLoad;
    }

    /** 服务端进程 CPU 占用 0.0 ~ 1.0,不可用为 -1。 */
    public double processCpuLoad() {
        return processCpuLoad;
    }

    /** 系统负载均值,可能为空数组或只有 1 个值。 */
    public double[] loadAverages() {
        return loadAverages;
    }

    /** 负载均值是否由 CPU 占用估算得出(系统本身不提供负载均值)。 */
    public boolean loadEstimated() {
        return loadEstimated;
    }
}
