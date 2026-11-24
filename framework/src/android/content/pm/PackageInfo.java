package android.content.pm;

public class PackageInfo {
    public String packageName, versionName;
    public int versionCode;
    public long firstInstallTime, lastUpdateTime;
    public String[] requestedPermissions;
    public ApplicationInfo applicationInfo;
    public long getLongVersionCode() { return versionCode; }
}
