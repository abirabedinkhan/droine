package android.content.pm;

import java.util.List;

/** Read-only view in which only the app itself is installed. */
public class PackageManager {
    public static final int PERMISSION_GRANTED = 0, PERMISSION_DENIED = -1, GET_META_DATA = 128, GET_PERMISSIONS = 4096, GET_SIGNATURES = 64, MATCH_DEFAULT_ONLY = 0x10000;
    public static final String FEATURE_CAMERA = "android.hardware.camera", FEATURE_TOUCHSCREEN = "android.hardware.touchscreen";
    public static class NameNotFoundException extends Exception { public NameNotFoundException(String n) { super(n); } }
    private static String p(String k) { return System.getProperty("droine." + k); }
    public PackageInfo getPackageInfo(String name, int flags) throws NameNotFoundException {
        if (!name.equals(p("package"))) throw new NameNotFoundException(name);
        PackageInfo i = new PackageInfo();
        i.packageName = name;
        i.versionName = p("versionName");
        i.versionCode = Integer.parseInt(p("versionCode"));
        i.requestedPermissions = p("permissions").split(",");
        i.applicationInfo = getApplicationInfo(name, flags);
        return i;
    }
    public ApplicationInfo getApplicationInfo(String name, int flags) throws NameNotFoundException {
        if (!name.equals(p("package"))) throw new NameNotFoundException(name);
        ApplicationInfo a = new ApplicationInfo();
        a.packageName = a.processName = name;
        a.dataDir = p("data");
        a.sourceDir = p("apk");
        a.nativeLibraryDir = p("lib");
        a.className = a.name = p("application");
        a.targetSdkVersion = Integer.parseInt(p("targetSdk"));
        return a;
    }
    public CharSequence getApplicationLabel(ApplicationInfo a) { return p("label"); }
    public boolean hasSystemFeature(String n) { return FEATURE_TOUCHSCREEN.equals(n); }
    public int checkPermission(String perm, String pkg) { return android.app.Permissions.check(perm); }
    public List<Object> queryIntentActivities(android.content.Intent i, int flags) { return List.of(); }
}
