package dev.droine.rt;

import java.lang.management.ManagementFactory;

/**
 * Linux files that describe the system (/proc, /sys), made from what Windows reports. Paths that
 * Android apps commonly read are given; others do not exist, as with SELinux on phones.
 */
public final class Proc {
    private Proc() {}
    private static final long START = System.currentTimeMillis();

    /** The content of a virtual file, or null if there is no such file. */
    public static String read(String path) {
        if (path == null || !(path.startsWith("/proc/") || path.startsWith("/sys/"))) return null;
        String p = path.replace("/proc/" + android.os.Process.myPid() + "/", "/proc/self/").replace("/proc/thread-self/", "/proc/self/");
        int cpus = Runtime.getRuntime().availableProcessors();
        return switch (p) {
            case "/proc/meminfo" -> meminfo();
            case "/proc/cpuinfo" -> cpuinfo(cpus);
            case "/proc/stat" -> stat(cpus);
            case "/proc/loadavg" -> String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f 1/%d %d%n", load(), load(), load(), Thread.activeCount(), android.os.Process.myPid());
            case "/proc/uptime" -> String.format(java.util.Locale.ROOT, "%.2f %.2f%n", uptime(), uptime() * cpus);
            case "/proc/version" -> "Linux version 6.1.0 (droine@localhost) (clang) #1 SMP PREEMPT\n";
            case "/proc/self/cmdline" -> System.getProperty("droine.package", "app") + "\0";
            case "/proc/self/comm" -> name() + "\n";
            case "/proc/self/smaps" -> smaps();
            case "/proc/self/maps", "/proc/self/mounts", "/proc/mounts" -> "";
            case "/proc/self/status" -> status();
            case "/proc/self/stat" -> android.os.Process.myPid() + " (" + name() + ") R 1 0 0 0 -1 4194624 0 0 0 0 " + (long) (uptime() * 100) + " 0 0 0 20 0 " + Thread.activeCount() + " 0 0 " + used() + " " + used() / 4096 + "\n";
            case "/proc/self/statm" -> used() / 4096 + " " + used() / 4096 + " 0 0 0 " + used() / 4096 + " 0\n";
            case "/proc/self/oom_score_adj" -> "0\n";
            case "/proc/sys/kernel/random/boot_id" -> bootId() + "\n";
            case "/proc/sys/kernel/random/uuid" -> java.util.UUID.randomUUID() + "\n";
            case "/sys/devices/system/cpu/possible", "/sys/devices/system/cpu/present", "/sys/devices/system/cpu/online" -> "0-" + (cpus - 1) + "\n";
            case "/sys/devices/system/cpu/kernel_max" -> (cpus - 1) + "\n";
            default -> cpuFile(p, cpus);
        };
    }

    /** A minimal smaps. Apps read it to learn the page size (the {@code KernelPageSize} field);
     *  the Windows host, like arm64 Android, uses 4 kB pages. One mapping is enough for that. */
    private static String smaps() {
        return "12c00000-12c01000 rw-p 00000000 00:00 0 \n"
            + "Size:                  4 kB\n"
            + "KernelPageSize:        4 kB\n"
            + "MMUPageSize:           4 kB\n"
            + "Rss:                   4 kB\n"
            + "Pss:                   4 kB\n"
            + "VmFlags: rd wr mr mw me ac\n";
    }

    private static String name() {
        String n = System.getProperty("droine.package", "app");
        return n.length() > 15 ? n.substring(n.length() - 15) : n;
    }
    private static double uptime() { return (System.currentTimeMillis() - START) / 1000.0 + 3600; }
    private static double load() {
        double l = ManagementFactory.getOperatingSystemMXBean().getSystemLoadAverage();
        return l < 0 ? 0.5 : l;
    }
    private static long used() { Runtime r = Runtime.getRuntime(); return r.totalMemory() - r.freeMemory(); }
    private static long[] memory() {
        try {
            var os = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
            return new long[] {os.getTotalMemorySize() / 1024, os.getFreeMemorySize() / 1024};
        } catch (Throwable t) {
            return new long[] {8L << 20, 4L << 20};
        }
    }
    private static String meminfo() {
        long[] m = memory();
        StringBuilder b = new StringBuilder();
        for (Object[] r : new Object[][] {{"MemTotal", m[0]}, {"MemFree", m[1]}, {"MemAvailable", m[1]}, {"Buffers", 0L}, {"Cached", 0L}, {"SwapCached", 0L},
                {"Active", m[0] - m[1]}, {"Inactive", 0L}, {"SwapTotal", 0L}, {"SwapFree", 0L}, {"Dirty", 0L}, {"Shmem", 0L}})
            b.append(String.format(java.util.Locale.ROOT, "%-15s %8d kB%n", r[0] + ":", (long) r[1]));
        return b.toString();
    }
    private static String cpuinfo(int cpus) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cpus; i++)
            b.append("processor\t: ").append(i).append("\nBogoMIPS\t: 38.40\nFeatures\t: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm lrcpc dcpop asimddp\n")
                .append("CPU implementer\t: 0x41\nCPU architecture: 8\nCPU variant\t: 0x0\nCPU part\t: 0xd05\nCPU revision\t: 0\n\n");
        return b.toString();
    }
    private static String stat(int cpus) {
        long t = (long) (uptime() * 100);
        StringBuilder b = new StringBuilder("cpu  " + t * cpus / 4 + " 0 " + t * cpus / 8 + " " + t * cpus / 2 + " 0 0 0 0 0 0\n");
        for (int i = 0; i < cpus; i++) b.append("cpu").append(i).append(' ').append(t / 4).append(" 0 ").append(t / 8).append(' ').append(t / 2).append(" 0 0 0 0 0 0\n");
        return b.append("btime ").append((START / 1000) - 3600).append("\nprocesses 1000\nprocs_running 1\nprocs_blocked 0\n").toString();
    }
    private static String status() {
        long kb = used() / 1024;
        return "Name:\t" + name() + "\nState:\tR (running)\nTgid:\t" + android.os.Process.myPid() + "\nPid:\t" + android.os.Process.myPid() + "\nPPid:\t1\nTracerPid:\t0\n"
            + "Uid:\t10000\t10000\t10000\t10000\nGid:\t10000\t10000\t10000\t10000\nVmPeak:\t" + kb + " kB\nVmSize:\t" + kb + " kB\nVmHWM:\t" + kb + " kB\nVmRSS:\t" + kb + " kB\n"
            + "Threads:\t" + Thread.activeCount() + "\n";
    }
    private static String bootId;
    private static synchronized String bootId() {
        if (bootId == null) bootId = java.util.UUID.nameUUIDFromBytes(("boot" + (START / 1000 / 3600)).getBytes()).toString();
        return bootId;
    }
    /** /sys/devices/system/cpu/cpuN/cpufreq/... */
    private static String cpuFile(String p, int cpus) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("/sys/devices/system/cpu/cpu(\\d+)/cpufreq/(cpuinfo_max_freq|cpuinfo_min_freq|scaling_max_freq|scaling_min_freq|scaling_cur_freq|cpuinfo_cur_freq)").matcher(p);
        if (!m.matches() || Integer.parseInt(m.group(1)) >= cpus) return null;
        return (m.group(2).contains("min") ? 600000 : 3000000) + "\n";
    }
}
