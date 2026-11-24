package android.net;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.List;

/** Interface addresses are not exposed. */
public final class LinkProperties {
    public String getInterfaceName() { return "wlan0"; }
    public List<LinkAddress> getLinkAddresses() { return new ArrayList<>(); }
    public List<InetAddress> getDnsServers() { return new ArrayList<>(); }
    public List<RouteInfo> getRoutes() { return new ArrayList<>(); }
    public ProxyInfo getHttpProxy() { return null; }
    public boolean isPrivateDnsActive() { return false; }
    public String getPrivateDnsServerName() { return null; }
    public String getDomains() { return null; }
    public int getMtu() { return 1500; }
}
