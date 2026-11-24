package android.os;

public final class PowerManager {
    public static final int PARTIAL_WAKE_LOCK = 1, SCREEN_DIM_WAKE_LOCK = 6, PROXIMITY_SCREEN_OFF_WAKE_LOCK = 32;
    public final class WakeLock {
        private boolean held;
        public void acquire() { held = true; }
        public void acquire(long ms) { held = true; }
        public void release() { held = false; }
        public void release(int f) { held = false; }
        public boolean isHeld() { return held; }
        public void setReferenceCounted(boolean b) {}
    }
    public WakeLock newWakeLock(int f, String t) { return new WakeLock(); }
    public boolean isInteractive() { return true; }
    public boolean isScreenOn() { return true; }
    public boolean isPowerSaveMode() { return false; }
    public boolean isDeviceIdleMode() { return false; }
    public boolean isIgnoringBatteryOptimizations(String p) { return true; }
    public boolean isWakeLockLevelSupported(int l) { return false; }
    public int getCurrentThermalStatus() { return 0; }
}
