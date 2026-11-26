package android.net.wifi;

public enum SupplicantState implements android.os.Parcelable {
    DISCONNECTED, INTERFACE_DISABLED, INACTIVE, SCANNING, AUTHENTICATING, ASSOCIATING, ASSOCIATED, FOUR_WAY_HANDSHAKE, GROUP_HANDSHAKE, COMPLETED, DORMANT, UNINITIALIZED, INVALID;
    public static boolean isValidState(SupplicantState s) { return s != UNINITIALIZED && s != INVALID; }
    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(android.os.Parcel p, int f) { p.writeString(name()); }
    public static final android.os.Parcelable.Creator<SupplicantState> CREATOR = new android.os.Parcelable.Creator<>() {
        @Override public SupplicantState createFromParcel(android.os.Parcel p) { return valueOf(p.readString()); }
        @Override public SupplicantState[] newArray(int n) { return new SupplicantState[n]; }
    };
}
