package android.content.pm;

public class PackageInfo {
    public static final int REQUESTED_PERMISSION_GRANTED = 2;
    public String packageName, versionName, sharedUserId;
    public String[] splitNames, requestedPermissions;
    public int[] requestedPermissionsFlags, gids;
    public int versionCode, baseRevisionCode, installLocation = -1;
    public long firstInstallTime, lastUpdateTime;
    public ApplicationInfo applicationInfo;
    public ActivityInfo[] activities, receivers;
    public ServiceInfo[] services;
    public ProviderInfo[] providers;
    /** The certificates of the APK, if its signature is valid. */
    public Signature[] signatures;
    public SigningInfo signingInfo;
    public long getLongVersionCode() { return versionCode; }
    public void setLongVersionCode(long v) { versionCode = (int) v; }
}
