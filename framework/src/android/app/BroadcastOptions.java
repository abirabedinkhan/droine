package android.app;

import android.os.Bundle;

/** How a broadcast is delivered. Droine delivers broadcasts in-process; the choices are kept and have no effect. */
public class BroadcastOptions {
    public static final int DEFERRAL_POLICY_DEFAULT = 0, DEFERRAL_POLICY_NONE = 1, DEFERRAL_POLICY_UNTIL_ACTIVE = 2;
    public static final int DELIVERY_GROUP_POLICY_ALL = 0, DELIVERY_GROUP_POLICY_MOST_RECENT = 1;
    private boolean shareIdentity;
    private int deferral, groupPolicy;
    private String groupNamespace, groupKey;

    private BroadcastOptions() {}
    public static BroadcastOptions makeBasic() { return new BroadcastOptions(); }
    public static BroadcastOptions fromBundle(Bundle b) { return new BroadcastOptions(); }

    public BroadcastOptions setShareIdentityEnabled(boolean on) { shareIdentity = on; return this; }
    public boolean isShareIdentityEnabled() { return shareIdentity; }
    public BroadcastOptions setDeferralPolicy(int p) { deferral = p; return this; }
    public int getDeferralPolicy() { return deferral; }
    public BroadcastOptions clearDeferralPolicy() { deferral = DEFERRAL_POLICY_DEFAULT; return this; }
    public BroadcastOptions setDeliveryGroupPolicy(int p) { groupPolicy = p; return this; }
    public int getDeliveryGroupPolicy() { return groupPolicy; }
    public BroadcastOptions clearDeliveryGroupPolicy() { groupPolicy = DELIVERY_GROUP_POLICY_ALL; return this; }
    public BroadcastOptions setDeliveryGroupMatchingKey(String ns, String key) { groupNamespace = ns; groupKey = key; return this; }
    public String getDeliveryGroupMatchingKey() { return groupNamespace == null ? null : groupNamespace + ":" + groupKey; }
    public BroadcastOptions clearDeliveryGroupMatchingKey() { groupNamespace = groupKey = null; return this; }
    public BroadcastOptions setBackgroundActivityStartsAllowed(boolean on) { return this; }
    public BroadcastOptions setPendingIntentBackgroundActivityStartMode(int m) { return this; }
    public BroadcastOptions setPendingIntentBackgroundActivityLaunchAllowed(boolean on) { return this; }
    public Bundle toBundle() { return new Bundle(); }
}
