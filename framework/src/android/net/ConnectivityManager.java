package android.net;

import android.os.Handler;

/** Reports the host's connection as Wi-Fi. */
public class ConnectivityManager {
    public static final int TYPE_MOBILE = 0, TYPE_WIFI = 1, TYPE_ETHERNET = 9;
    public static final String CONNECTIVITY_ACTION = "android.net.conn.CONNECTIVITY_CHANGE";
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
    public NetworkInfo[] getAllNetworkInfo() { return new NetworkInfo[] {new NetworkInfo(on())}; }
    public Network getActiveNetwork() { return null; }
    public Network[] getAllNetworks() { return new Network[0]; }
    public NetworkCapabilities getNetworkCapabilities(Network n) { return null; }
    public LinkProperties getLinkProperties(Network n) { return null; }
    public boolean isActiveNetworkMetered() { return false; }
    public boolean isDefaultNetworkActive() { return on(); }
    public int getRestrictBackgroundStatus() { return 1; }
    public ProxyInfo getDefaultProxy() { return null; }
    public boolean bindProcessToNetwork(Network n) { return false; }
    public void registerNetworkCallback(NetworkRequest r, NetworkCallback c) {}
    public void registerNetworkCallback(NetworkRequest r, NetworkCallback c, Handler h) {}
    public void registerDefaultNetworkCallback(NetworkCallback c) {}
    public void registerDefaultNetworkCallback(NetworkCallback c, Handler h) {}
    public void unregisterNetworkCallback(NetworkCallback c) {}
}
