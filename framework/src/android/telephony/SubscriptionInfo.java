package android.telephony;

import android.os.Parcel;
import android.os.Parcelable;

/** The virtual SIM: test operator 310/260, no number, no card identifier. */
public class SubscriptionInfo implements Parcelable {
    SubscriptionInfo() {}
    public int getSubscriptionId() { return 1; }
    public int getSimSlotIndex() { return 0; }
    public int getMcc() { return 310; }
    public int getMnc() { return 260; }
    public String getMccString() { return "310"; }
    public String getMncString() { return "260"; }
    public CharSequence getDisplayName() { return "Droine Virtual SIM"; }
    public CharSequence getCarrierName() { return "Droine Virtual SIM"; }
    public String getCountryIso() { return "us"; }
    public String getNumber() { return ""; }
    public String getIccId() { return ""; }
    public int getCarrierId() { return -1; }
    public int getCardId() { return -1; }
    public int getDataRoaming() { return 0; }
    public int getIconTint() { return 0xff1f7a8c; }
    public int getSubscriptionType() { return 0; }
    public boolean isEmbedded() { return false; }
    public boolean isOpportunistic() { return false; }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) {}
}
