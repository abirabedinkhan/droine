package android.app;

import android.content.Context;
import android.content.Intent;
import java.util.List;

public class ActivityManager {
    public static class MemoryInfo { public long availMem, totalMem, threshold; public boolean lowMemory; }
    public static class RunningAppProcessInfo {
        public static final int IMPORTANCE_FOREGROUND = 100, IMPORTANCE_VISIBLE = 200, IMPORTANCE_SERVICE = 300, IMPORTANCE_BACKGROUND = 400, IMPORTANCE_CACHED = 400;
        public String processName = System.getProperty("droine.package");
        public int pid = android.os.Process.myPid(), uid = android.os.Process.myUid(), importance = IMPORTANCE_FOREGROUND, lastTrimLevel, importanceReasonCode;
        public String[] pkgList = {processName};
    }
    public static class RunningTaskInfo { public android.content.ComponentName topActivity, baseActivity; public int id = 1, numActivities = 1; }
    public static class RunningServiceInfo { }
    public static class ProcessErrorStateInfo { }
    public static class AppTask { }
    public static class TaskDescription { public TaskDescription() {} public TaskDescription(String l) {} public TaskDescription(String l, android.graphics.Bitmap b, int c) {} }
    public void getMemoryInfo(MemoryInfo m) { Runtime r = Runtime.getRuntime(); m.totalMem = 4L << 30; m.availMem = r.maxMemory() - r.totalMemory() + r.freeMemory(); m.threshold = 64 << 20; }
    public static void getMyMemoryState(RunningAppProcessInfo i) { i.importance = RunningAppProcessInfo.IMPORTANCE_FOREGROUND; }
    public List<RunningAppProcessInfo> getRunningAppProcesses() { return new java.util.ArrayList<>(List.of(new RunningAppProcessInfo())); }
    public List<RunningServiceInfo> getRunningServices(int n) { return new java.util.ArrayList<>(); }
    public List<RunningTaskInfo> getRunningTasks(int n) { return new java.util.ArrayList<>(); }
    public List<ProcessErrorStateInfo> getProcessesInErrorState() { return null; }
    public List<AppTask> getAppTasks() { return new java.util.ArrayList<>(); }
    public int getMemoryClass() { return 256; }
    public int getLargeMemoryClass() { return 512; }
    public boolean isLowRamDevice() { return false; }
    public boolean isBackgroundRestricted() { return false; }
    public static boolean isUserAMonkey() { return false; }
    public android.content.pm.ConfigurationInfo getDeviceConfigurationInfo() { android.content.pm.ConfigurationInfo c = new android.content.pm.ConfigurationInfo(); c.reqGlEsVersion = 0; return c; }
    public List<ApplicationExitInfo> getHistoricalProcessExitReasons(String p, int a, int b) { return new java.util.ArrayList<>(); }
}
