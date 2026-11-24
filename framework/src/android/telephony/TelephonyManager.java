package android.telephony;

import java.util.List;

/** A device without a SIM card or phone. */
public class TelephonyManager {
    public static final int SIM_STATE_ABSENT = 1, SIM_STATE_READY = 5, PHONE_TYPE_NONE = 0, NETWORK_TYPE_UNKNOWN = 0, CALL_STATE_IDLE = 0, DATA_DISCONNECTED = 0;
    public int getSimState() { return SIM_STATE_ABSENT; }
    public int getSimState(int s) { return SIM_STATE_ABSENT; }
    public int getPhoneType() { return PHONE_TYPE_NONE; }
    public int getNetworkType() { return NETWORK_TYPE_UNKNOWN; }
    public int getDataNetworkType() { return NETWORK_TYPE_UNKNOWN; }
    public int getCallState() { return CALL_STATE_IDLE; }
    public int getDataState() { return DATA_DISCONNECTED; }
    public int getPhoneCount() { return 0; }
    public String getSimCountryIso() { return ""; }
    public String getNetworkCountryIso() { return ""; }
    public String getNetworkCountryIso(int s) { return ""; }
    public String getSimOperator() { return ""; }
    public String getSimOperatorName() { return ""; }
    public String getNetworkOperator() { return ""; }
    public String getNetworkOperatorName() { return ""; }
    public String getLine1Number() { return null; }
    public String getDeviceId() { return null; }
    public String getSubscriberId() { return null; }
    public String getSimSerialNumber() { return null; }
    public boolean isNetworkRoaming() { return false; }
    public boolean hasIccCard() { return false; }
    public boolean isVoiceCapable() { return false; }
    public boolean isSmsCapable() { return false; }
    public List<CellInfo> getAllCellInfo() { return null; }
    public void listen(PhoneStateListener l, int e) {}
    public TelephonyManager createForSubscriptionId(int i) { return this; }
}
