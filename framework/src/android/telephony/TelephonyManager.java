package android.telephony;

import android.os.Handler;
import android.os.Looper;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * A clearly virtual SIM: the test operator of Google's Android emulator (310/260). There is no
 * phone number, and no hardware or subscriber identifier is ever made up.
 */
public class TelephonyManager {
    public static final int SIM_STATE_ABSENT = 1, SIM_STATE_READY = 5, PHONE_TYPE_NONE = 0, PHONE_TYPE_GSM = 1, NETWORK_TYPE_UNKNOWN = 0, NETWORK_TYPE_LTE = 13, CALL_STATE_IDLE = 0, DATA_DISCONNECTED = 0;
    public static final String ACTION_PHONE_STATE_CHANGED = "android.intent.action.PHONE_STATE", EXTRA_STATE = "state";
    private static final String OPERATOR = "310260", NAME = "Droine Virtual SIM";
    public int getSimState() { return SIM_STATE_READY; }
    public int getSimState(int s) { return s == 0 ? SIM_STATE_READY : SIM_STATE_ABSENT; }
    public int getPhoneType() { return PHONE_TYPE_GSM; }
    public int getNetworkType() { return NETWORK_TYPE_LTE; }
    public int getDataNetworkType() { return NETWORK_TYPE_LTE; }
    public int getVoiceNetworkType() { return NETWORK_TYPE_LTE; }
    public int getCallState() { return CALL_STATE_IDLE; }
    /** Data goes over the host's connection, not over the SIM. */
    public int getDataState() { return DATA_DISCONNECTED; }
    public int getDataActivity() { return 0; }
    public boolean isDataEnabled() { return false; }
    public int getPhoneCount() { return 1; }
    public int getActiveModemCount() { return 1; }
    public int getSimCarrierId() { return -1; }
    public int getSubscriptionId() { return 1; }
    public CharSequence getSimCarrierIdName() { return NAME; }
    public String getSimCountryIso() { return "us"; }
    public String getNetworkCountryIso() { return "us"; }
    public String getNetworkCountryIso(int s) { return "us"; }
    public String getSimOperator() { return OPERATOR; }
    public String getSimOperatorName() { return NAME; }
    public String getNetworkOperator() { return OPERATOR; }
    public String getNetworkOperatorName() { return NAME; }
    public String getLine1Number() { return null; }
    public String getDeviceId() { return null; }
    public String getDeviceId(int s) { return null; }
    public String getImei() { return null; }
    public String getImei(int s) { return null; }
    public String getMeid() { return null; }
    public String getSubscriberId() { return null; }
    public String getSimSerialNumber() { return null; }
    public String getGroupIdLevel1() { return null; }
    public String getVoiceMailNumber() { return null; }
    public String getDeviceSoftwareVersion() { return null; }
    public boolean isNetworkRoaming() { return false; }
    public boolean hasIccCard() { return true; }
    public boolean isVoiceCapable() { return false; }
    public boolean isSmsCapable() { return false; }
    public List<CellInfo> getAllCellInfo() { return new java.util.ArrayList<>(); }
    public CellLocation getCellLocation() { return null; }
    public SignalStrength getSignalStrength() { return null; }
    public void listen(PhoneStateListener l, int e) {}
    public void registerTelephonyCallback(Executor e, TelephonyCallback c) {}
    public void unregisterTelephonyCallback(TelephonyCallback c) {}
    public TelephonyManager createForSubscriptionId(int i) { return this; }
}
