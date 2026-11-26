package android.net.wifi;

/** The current Wi-Fi connection. Name and addresses are hidden, as Android hides them from apps without location permission. */
public final class WifiInfo implements android.os.Parcelable, android.net.TransportInfo {
    public static final String LINK_SPEED_UNITS = "Mbps", FREQUENCY_UNITS = "MHz";
    public static final int LINK_SPEED_UNKNOWN = -1, SECURITY_TYPE_PSK = 2;
    private String ssid = "<unknown ssid>", bssid = "02:00:00:00:00:00";
    private int rssi = -127, link = LINK_SPEED_UNKNOWN, tx = LINK_SPEED_UNKNOWN, rx = LINK_SPEED_UNKNOWN, freq = -1, netId = -1, standard = 0;
    private SupplicantState state = SupplicantState.UNINITIALIZED;
    WifiInfo() {}

    public String getSSID() { return ssid; }
    public String getBSSID() { return bssid; }
    public int getRssi() { return rssi; }
    public int getLinkSpeed() { return link; }
    public int getTxLinkSpeedMbps() { return tx; }
    public int getRxLinkSpeedMbps() { return rx; }
    public int getMaxSupportedTxLinkSpeedMbps() { return tx; }
    public int getMaxSupportedRxLinkSpeedMbps() { return rx; }
    public int getFrequency() { return freq; }
    public int getNetworkId() { return netId; }
    public int getIpAddress() { return 0; }
    public String getMacAddress() { return "02:00:00:00:00:00"; }
    public boolean getHiddenSSID() { return false; }
    public SupplicantState getSupplicantState() { return state; }
    public int getWifiStandard() { return standard; }
    public int getCurrentSecurityType() { return SECURITY_TYPE_PSK; }
    public boolean is5GHz() { return freq > 4900 && freq < 5900; }
    public boolean is24GHz() { return freq > 2400 && freq < 2500; }
    public boolean is6GHz() { return freq > 5900; }
    public String getPasspointFqdn() { return null; }
    public String getPasspointProviderFriendlyName() { return null; }
    public int getSubscriptionId() { return -1; }
    public boolean isRestricted() { return false; }
    public static android.net.NetworkInfo.DetailedState getDetailedStateOf(SupplicantState s) {
        return s == SupplicantState.COMPLETED ? android.net.NetworkInfo.DetailedState.CONNECTED : android.net.NetworkInfo.DetailedState.DISCONNECTED;
    }
    public android.net.TransportInfo makeCopy(long redact) { return this; }
    @Override public String toString() { return "SSID: " + ssid + ", BSSID: " + bssid + ", RSSI: " + rssi + ", Link speed: " + link + "Mbps, Frequency: " + freq + "MHz, Supplicant state: " + state; }
    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(android.os.Parcel p, int f) { p.writeInt(rssi); p.writeInt(link); p.writeInt(freq); p.writeInt(netId); p.writeString(state.name()); }
    public static final android.os.Parcelable.Creator<WifiInfo> CREATOR = new android.os.Parcelable.Creator<>() {
        @Override public WifiInfo createFromParcel(android.os.Parcel p) {
            WifiInfo i = new WifiInfo();
            i.rssi = p.readInt(); i.link = p.readInt(); i.tx = i.link; i.rx = i.link; i.freq = p.readInt(); i.netId = p.readInt(); i.state = SupplicantState.valueOf(p.readString());
            return i;
        }
        @Override public WifiInfo[] newArray(int n) { return new WifiInfo[n]; }
    };

    public static final class Builder {
        private final WifiInfo i = new WifiInfo();
        public Builder() {}
        public Builder setSsid(byte[] s) { i.ssid = (char) 34 + new String(s, java.nio.charset.StandardCharsets.UTF_8) + (char) 34; return this; }
        public Builder setBssid(String b) { i.bssid = b; return this; }
        public Builder setRssi(int r) { i.rssi = r; return this; }
        public Builder setNetworkId(int n) { i.netId = n; return this; }
        public Builder setCurrentSecurityType(int t) { return this; }
        public WifiInfo build() { return i; }
    }
    /** Droine's connection: strong, connected, 5 GHz, Wi-Fi 5. */
    static WifiInfo connected() {
        WifiInfo i = new WifiInfo();
        i.rssi = -45; i.link = 866; i.tx = 866; i.rx = 866; i.freq = 5180; i.netId = 0; i.standard = 5; i.state = SupplicantState.COMPLETED;
        return i;
    }
}
