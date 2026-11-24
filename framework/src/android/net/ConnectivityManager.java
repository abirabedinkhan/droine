package android.net;

import android.os.Handler;
import android.os.Looper;

/** The host's connection, presented as an unmetered Wi-Fi network. */
public class ConnectivityManager {
    public static final int TYPE_MOBILE = 0, TYPE_WIFI = 1, TYPE_ETHERNET = 9;
    public static final String CONNECTIVITY_ACTION = "android.net.conn.CONNECTIVITY_CHANGE";
    private static final Network NET = new Network(100);
    public interface OnNetworkActiveListener { void onNetworkActive(); }
    public static class NetworkCallback {
        public NetworkCallback() {}
        public NetworkCallback(int f) {}
        public void onAvailable(Network n) {}
        public void onLost(Network n) {}
        public void onLosing(Network n, int ms) {}
        public void onUnavailable() {}
        public void onCapabilitiesChanged(Network n, NetworkCapabilities c) {}
        public void onLinkPropertiesChanged(Network n, LinkProperties p) {}
        public void onBlockedStatusChanged(Network n, boolean b) {}
    }
    private static boolean on() {
        try {
            for (var i : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) if (i.isUp() && !i.isLoopback() && i.getInetAddresses().hasMoreElements()) return true;
        } catch (java.net.SocketException e) {
            return false;
        }
        return false;
    }
    public NetworkInfo getActiveNetworkInfo() { return on() ? new NetworkInfo(true) : null; }
    public NetworkInfo getNetworkInfo(int t) { return new NetworkInfo(t == TYPE_WIFI && on()); }
    public NetworkInfo getNetworkInfo(Network n) { return new NetworkInfo(on()); }
    public NetworkInfo[] getAllNetworkInfo() { return new NetworkInfo[] {new NetworkInfo(on())}; }
    public Network getActiveNetwork() { return on() ? NET : null; }
    public Network getBoundNetworkForProcess() { return null; }
    public Network[] getAllNetworks() { return on() ? new Network[] {NET} : new Network[0]; }
    public NetworkCapabilities getNetworkCapabilities(Network n) { return n == null || !on() ? null : new NetworkCapabilities(); }
    public LinkProperties getLinkProperties(Network n) { return n == null ? null : new LinkProperties(); }
    public LinkProperties getActiveLinkProperties() { return new LinkProperties(); }
    public boolean isActiveNetworkMetered() { return false; }
    public boolean isDefaultNetworkActive() { return on(); }
    public int getRestrictBackgroundStatus() { return 1; }
    public int getMultipathPreference(Network n) { return 0; }
    public ProxyInfo getDefaultProxy() { return null; }
    public boolean bindProcessToNetwork(Network n) { return n == null || n.equals(NET); }
    public void addDefaultNetworkActiveListener(OnNetworkActiveListener l) {}
    public void removeDefaultNetworkActiveListener(OnNetworkActiveListener l) {}
    /** Reports the current network once; later changes are not tracked. */
    private static void tell(NetworkCallback c, Handler h) {
        if (!on()) return;
        (h == null ? new Handler(Looper.getMainLooper()) : h).post(() -> {
            c.onAvailable(NET);
            c.onCapabilitiesChanged(NET, new NetworkCapabilities());
            c.onLinkPropertiesChanged(NET, new LinkProperties());
            c.onBlockedStatusChanged(NET, false);
        });
    }
    public void registerNetworkCallback(NetworkRequest r, NetworkCallback c) { tell(c, null); }
    public void registerNetworkCallback(NetworkRequest r, NetworkCallback c, Handler h) { tell(c, h); }
    public void requestNetwork(NetworkRequest r, NetworkCallback c) { tell(c, null); }
    public void requestNetwork(NetworkRequest r, NetworkCallback c, int ms) { tell(c, null); }
    public void registerDefaultNetworkCallback(NetworkCallback c) { tell(c, null); }
    public void registerDefaultNetworkCallback(NetworkCallback c, Handler h) { tell(c, h); }
    public void unregisterNetworkCallback(NetworkCallback c) {}
}
