package android.telephony;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;

public class SubscriptionManager {
    public static final int INVALID_SUBSCRIPTION_ID = -1, INVALID_SIM_SLOT_INDEX = -1, DEFAULT_SUBSCRIPTION_ID = Integer.MAX_VALUE;
    public static class OnSubscriptionsChangedListener {
        public OnSubscriptionsChangedListener() {}
        public OnSubscriptionsChangedListener(android.os.Looper l) {}
        public void onSubscriptionsChanged() {}
        public void onAddListenerFailed() {}
    }
    private static final SubscriptionInfo SIM = new SubscriptionInfo();
    public static SubscriptionManager from(Context c) { return new SubscriptionManager(); }
    public SubscriptionManager createForAllUserProfiles() { return this; }
    public SubscriptionInfo getActiveSubscriptionInfo(int id) { return id == 1 ? SIM : null; }
    public SubscriptionInfo getActiveSubscriptionInfoForSimSlotIndex(int s) { return s == 0 ? SIM : null; }
    public SubscriptionInfo getDefaultDataSubscriptionInfo() { return SIM; }
    public List<SubscriptionInfo> getActiveSubscriptionInfoList() { return new ArrayList<>(List.of(SIM)); }
    public List<SubscriptionInfo> getCompleteActiveSubscriptionInfoList() { return getActiveSubscriptionInfoList(); }
    public int getActiveSubscriptionInfoCount() { return 1; }
    public int getActiveSubscriptionInfoCountMax() { return 1; }
    public boolean isNetworkRoaming(int id) { return false; }
    public String getPhoneNumber(int id) { return ""; }
    public static int getDefaultSubscriptionId() { return 1; }
    public static int getDefaultDataSubscriptionId() { return 1; }
    public static int getDefaultVoiceSubscriptionId() { return 1; }
    public static int getDefaultSmsSubscriptionId() { return 1; }
    public static int getActiveDataSubscriptionId() { return 1; }
    public static int getSlotIndex(int id) { return id == 1 ? 0 : -1; }
    public static int[] getSubscriptionIds(int s) { return s == 0 ? new int[] {1} : null; }
    public static boolean isValidSubscriptionId(int id) { return id >= 0; }
    public static boolean isUsableSubscriptionId(int id) { return id >= 0; }
    public void addOnSubscriptionsChangedListener(OnSubscriptionsChangedListener l) { new android.os.Handler(android.os.Looper.getMainLooper()).post(l::onSubscriptionsChanged); }
    public void addOnSubscriptionsChangedListener(java.util.concurrent.Executor e, OnSubscriptionsChangedListener l) { e.execute(l::onSubscriptionsChanged); }
    public void removeOnSubscriptionsChangedListener(OnSubscriptionsChangedListener l) {}
}
