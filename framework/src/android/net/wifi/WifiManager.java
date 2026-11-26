package android.net.wifi;

import java.util.ArrayList;
import java.util.List;

/** Wi-Fi as apps see it on Droine: on and connected through the PC; locks are kept and have no effect. */
public class WifiManager {
    public static final int WIFI_STATE_DISABLING = 0, WIFI_STATE_DISABLED = 1, WIFI_STATE_ENABLING = 2, WIFI_STATE_ENABLED = 3, WIFI_STATE_UNKNOWN = 4;
    public static final int WIFI_MODE_FULL = 1, WIFI_MODE_SCAN_ONLY = 2, WIFI_MODE_FULL_HIGH_PERF = 3, WIFI_MODE_FULL_LOW_LATENCY = 4;
    public static final String WIFI_STATE_CHANGED_ACTION = "android.net.wifi.WIFI_STATE_CHANGED", NETWORK_STATE_CHANGED_ACTION = "android.net.wifi.STATE_CHANGE",
        SCAN_RESULTS_AVAILABLE_ACTION = "android.net.wifi.SCAN_RESULTS", RSSI_CHANGED_ACTION = "android.net.wifi.RSSI_CHANGED", EXTRA_WIFI_STATE = "wifi_state", EXTRA_NETWORK_INFO = "networkInfo";

    public WifiManager() {}

    public boolean isWifiEnabled() { return true; }
    public int getWifiState() { return WIFI_STATE_ENABLED; }
    public boolean setWifiEnabled(boolean on) { return false; }
    public boolean startScan() { return false; }
    public List<ScanResult> getScanResults() { return new ArrayList<>(); }
    public List<WifiConfiguration> getConfiguredNetworks() { return new ArrayList<>(); }
    public boolean is5GHzBandSupported() { return true; }
    public boolean is6GHzBandSupported() { return false; }
    public boolean isScanAlwaysAvailable() { return false; }
    public boolean isWifiStandardSupported(int s) { return false; }
    public static int calculateSignalLevel(int rssi, int levels) {
        if (rssi <= -100) return 0;
        if (rssi >= -55) return levels - 1;
        return (int) ((rssi + 100) * (levels - 1) / 45f);
    }
    public int calculateSignalLevel(int rssi) { return calculateSignalLevel(rssi, 5); }
    public int getMaxSignalLevel() { return 4; }
    public static int compareSignalLevel(int a, int b) { return a - b; }
    /** The connection's details, as Android gives them without location permission. */
    public WifiInfo getConnectionInfo() {
        try {
            var c = WifiInfo.class.getDeclaredConstructor();
            c.setAccessible(true);
            return c.newInstance();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
    public android.net.DhcpInfo getDhcpInfo() { return null; }

    public WifiLock createWifiLock(int mode, String tag) { return new WifiLock(tag); }
    public WifiLock createWifiLock(String tag) { return new WifiLock(tag); }
    public MulticastLock createMulticastLock(String tag) { return new MulticastLock(tag); }

    /** Keeps Wi-Fi awake on phones; the PC's network does not sleep. */
    public class WifiLock {
        private final String tag;
        private int count;
        private boolean counted = true;
        WifiLock(String tag) { this.tag = tag; }
        public synchronized void acquire() { count = counted ? count + 1 : 1; }
        public synchronized void release() {
            if (counted && count == 0) throw new RuntimeException("WifiLock under-locked " + tag);
            count = counted ? count - 1 : 0;
        }
        public void setReferenceCounted(boolean on) { counted = on; }
        public synchronized boolean isHeld() { return count > 0; }
        public void setWorkSource(android.os.WorkSource ws) {}
        @Override public String toString() { return "WifiLock{ " + tag + "; held=" + isHeld() + ", refcount=" + count + " }"; }
    }
    /** Lets multicast packets in on phones; the PC's network receives them anyway. */
    public class MulticastLock {
        private final String tag;
        private int count;
        private boolean counted = true;
        MulticastLock(String tag) { this.tag = tag; }
        public synchronized void acquire() { count = counted ? count + 1 : 1; }
        public synchronized void release() {
            if (counted && count == 0) throw new RuntimeException("MulticastLock under-locked " + tag);
            count = counted ? count - 1 : 0;
        }
        public void setReferenceCounted(boolean on) { counted = on; }
        public synchronized boolean isHeld() { return count > 0; }
        @Override public String toString() { return "MulticastLock{ " + tag + "; held=" + isHeld() + ", refcount=" + count + " }"; }
    }
}
