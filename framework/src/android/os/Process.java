package android.os;

public class Process {
    public static final int THREAD_PRIORITY_BACKGROUND = 10, THREAD_PRIORITY_DEFAULT = 0;
    public static final int SYSTEM_UID = 1000, FIRST_APPLICATION_UID = 10000, SIGNAL_KILL = 9, SIGNAL_QUIT = 3, THREAD_PRIORITY_FOREGROUND = -2, THREAD_PRIORITY_DISPLAY = -4, THREAD_PRIORITY_LOWEST = 19;
    private static final long START = android.os.SystemClock.elapsedRealtime();
    public static boolean is64Bit() { return true; }
    public static boolean isIsolated() { return false; }
    public static long getStartElapsedRealtime() { return START; }
    public static long getStartUptimeMillis() { return START; }
    public static long getElapsedCpuTime() { return android.os.SystemClock.uptimeMillis(); }
    public static String myProcessName() { return System.getProperty("droine.package"); }
    public static int getThreadPriority(int t) { return 0; }
    public static void setThreadPriority(int t, int p) {}
    public static int myPid() { return (int) ProcessHandle.current().pid(); }
    public static int myUid() { return 10000; }
    public static UserHandle myUserHandle() { return UserHandle.SYSTEM; }
    public static boolean isApplicationUid(int uid) { return uid % UserHandle.PER_USER_RANGE >= FIRST_APPLICATION_UID; }
    public static final int LAST_APPLICATION_UID = 19999, PHONE_UID = 1001, INVALID_UID = -1, ROOT_UID = 0, SHELL_UID = 2000, BLUETOOTH_UID = 1002, WIFI_UID = 1010;
    public static final int THREAD_PRIORITY_AUDIO = -16, THREAD_PRIORITY_URGENT_AUDIO = -19, THREAD_PRIORITY_URGENT_DISPLAY = -8, THREAD_PRIORITY_LESS_FAVORABLE = 1, THREAD_PRIORITY_MORE_FAVORABLE = -1, THREAD_PRIORITY_VIDEO = -10;
    public static int myTid() { return (int) Thread.currentThread().threadId(); }
    public static void setThreadPriority(int p) {}
    public static void killProcess(int pid) { if (pid == myPid()) Runtime.getRuntime().halt(dev.droine.host.Main.exitCode()); }
}
