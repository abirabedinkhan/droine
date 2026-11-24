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
    /** Not provided: APK signatures are not verified by Droine. */
    public Signature[] signatures;
    public long getLongVersionCode() { return versionCode; }
    public void setLongVersionCode(long v) { versionCode = (int) v; }
}
