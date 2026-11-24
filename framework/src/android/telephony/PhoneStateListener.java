package android.telephony;

import android.os.Looper;

/** Accepted and never called: the virtual modem is always idle. */
public class PhoneStateListener {
    public static final int LISTEN_NONE = 0, LISTEN_CALL_STATE = 32, LISTEN_DATA_CONNECTION_STATE = 64, LISTEN_SIGNAL_STRENGTHS = 256, LISTEN_SERVICE_STATE = 1;
    public PhoneStateListener() {}
    public PhoneStateListener(Looper l) {}
    public PhoneStateListener(java.util.concurrent.Executor e) {}
    public void onCallStateChanged(int s, String n) {}
    public void onDataConnectionStateChanged(int s) {}
    public void onDataConnectionStateChanged(int s, int t) {}
    public void onDataActivity(int d) {}
    public void onServiceStateChanged(ServiceState s) {}
    public void onSignalStrengthsChanged(SignalStrength s) {}
    public void onSignalStrengthChanged(int a) {}
    public void onCellInfoChanged(java.util.List<CellInfo> l) {}
}
