package android.net;

import android.os.Parcel;
import android.os.Parcelable;

public final class NetworkCapabilities implements Parcelable {
    public static final int NET_CAPABILITY_INTERNET = 12, NET_CAPABILITY_NOT_METERED = 11, NET_CAPABILITY_NOT_RESTRICTED = 13, NET_CAPABILITY_TRUSTED = 14, NET_CAPABILITY_NOT_VPN = 15, NET_CAPABILITY_VALIDATED = 16, NET_CAPABILITY_CAPTIVE_PORTAL = 17,
        NET_CAPABILITY_NOT_ROAMING = 18, NET_CAPABILITY_FOREGROUND = 19, NET_CAPABILITY_NOT_SUSPENDED = 21, TRANSPORT_CELLULAR = 0, TRANSPORT_WIFI = 1, TRANSPORT_BLUETOOTH = 2, TRANSPORT_ETHERNET = 3, TRANSPORT_VPN = 4;
    public NetworkCapabilities() {}
    public NetworkCapabilities(NetworkCapabilities o) {}
    public boolean hasCapability(int c) { return c >= NET_CAPABILITY_NOT_METERED && c <= NET_CAPABILITY_NOT_SUSPENDED && c != NET_CAPABILITY_CAPTIVE_PORTAL; }
    public boolean hasTransport(int t) { return t == TRANSPORT_WIFI; }
    public int[] getCapabilities() { return new int[] {11, 12, 13, 14, 15, 16, 18, 19, 21}; }
    public int[] getTransportTypes() { return new int[] {TRANSPORT_WIFI}; }
    public int getLinkDownstreamBandwidthKbps() { return 50_000; }
    public int getLinkUpstreamBandwidthKbps() { return 20_000; }
    public int getSignalStrength() { return -50; }
    public TransportInfo getTransportInfo() { return null; }
    public int getOwnerUid() { return -1; }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) {}
}
