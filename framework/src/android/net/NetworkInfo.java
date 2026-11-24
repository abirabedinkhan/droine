package android.net;

public class NetworkInfo {
    public enum State { CONNECTING, CONNECTED, SUSPENDED, DISCONNECTING, DISCONNECTED, UNKNOWN }
    public enum DetailedState { IDLE, SCANNING, CONNECTING, AUTHENTICATING, OBTAINING_IPADDR, CONNECTED, SUSPENDED, DISCONNECTING, DISCONNECTED, FAILED, BLOCKED }
    private final boolean on;
    NetworkInfo(boolean on) { this.on = on; }
    public int getType() { return 1; }
    public int getSubtype() { return 0; }
    public String getTypeName() { return "WIFI"; }
    public String getSubtypeName() { return ""; }
    public boolean isConnected() { return on; }
    public boolean isConnectedOrConnecting() { return on; }
    public boolean isAvailable() { return on; }
    public boolean isRoaming() { return false; }
    public State getState() { return on ? State.CONNECTED : State.DISCONNECTED; }
    public DetailedState getDetailedState() { return on ? DetailedState.CONNECTED : DetailedState.DISCONNECTED; }
    public String getExtraInfo() { return null; }
    public String getReason() { return null; }
}
