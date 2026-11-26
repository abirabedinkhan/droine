package android.content.pm;

/** Where an app came from. Apps Droine runs were installed from a file: no store is named. */
public final class InstallSourceInfo implements android.os.Parcelable {
    InstallSourceInfo() {}
    public String getInitiatingPackageName() { return null; }
    public SigningInfo getInitiatingPackageSigningInfo() { return null; }
    public String getOriginatingPackageName() { return null; }
    public String getInstallingPackageName() { return null; }
    public String getUpdateOwnerPackageName() { return null; }
    public int getPackageSource() { return PackageInstaller.PACKAGE_SOURCE_UNSPECIFIED; }
    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(android.os.Parcel p, int f) {}
    public static final android.os.Parcelable.Creator<InstallSourceInfo> CREATOR = new android.os.Parcelable.Creator<>() {
        @Override public InstallSourceInfo createFromParcel(android.os.Parcel p) { return new InstallSourceInfo(); }
        @Override public InstallSourceInfo[] newArray(int n) { return new InstallSourceInfo[n]; }
    };
}
