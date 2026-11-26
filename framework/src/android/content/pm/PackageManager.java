package android.content.pm;

import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Read-only view in which only the app itself is installed; Google Play services are absent. */
public class PackageManager {
    public static final int PERMISSION_GRANTED = 0, PERMISSION_DENIED = -1, GET_META_DATA = 128, GET_PERMISSIONS = 4096, GET_SIGNATURES = 64, MATCH_DEFAULT_ONLY = 0x10000;
    public static final String FEATURE_CAMERA = "android.hardware.camera", FEATURE_TOUCHSCREEN = "android.hardware.touchscreen", FEATURE_WIFI = "android.hardware.wifi", FEATURE_TELEPHONY = "android.hardware.telephony";
    public static class NameNotFoundException extends android.util.AndroidException { public NameNotFoundException() {} public NameNotFoundException(String n) { super(n); } }
    private final Manifest man = Manifest.get();
    private static String p(String k) { return System.getProperty("droine." + k); }
    private void own(String n) throws NameNotFoundException { if (!p("package").equals(n)) throw new NameNotFoundException(n); }
    public PackageInfo getPackageInfo(String n, int f) throws NameNotFoundException {
        own(n);
        PackageInfo i = new PackageInfo();
        i.packageName = n;
        i.versionName = p("versionName");
        i.versionCode = Integer.parseInt(p("versionCode"));
        i.requestedPermissions = p("permissions").split(",");
        i.requestedPermissionsFlags = new int[i.requestedPermissions.length];
        for (int k = 0; k < i.requestedPermissions.length; k++) i.requestedPermissionsFlags[k] = 1 | (android.app.Permissions.check(i.requestedPermissions[k]) == 0 ? 2 : 0);
        i.applicationInfo = man.app;
        i.activities = man.activities.values().toArray(new ActivityInfo[0]);
        i.receivers = man.receivers.values().toArray(new ActivityInfo[0]);
        i.services = man.services.values().toArray(new ServiceInfo[0]);
        i.providers = man.providers.values().toArray(new ProviderInfo[0]);
        i.firstInstallTime = i.lastUpdateTime = new java.io.File(p("apk")).lastModified();
        if ((f & (GET_SIGNATURES | 0x08000000)) != 0) {
            List<byte[]> c = dev.droine.host.ApkSignature.certificates(new java.io.File(p("apk")));
            Signature[] s = new Signature[c.size()];
            for (int k = 0; k < s.length; k++) s[k] = new Signature(c.get(k));
            if (s.length > 0 && (f & GET_SIGNATURES) != 0) i.signatures = s;
            if (s.length > 0 && (f & 0x08000000) != 0) i.signingInfo = new SigningInfo(s);
        }
        return i;
    }
    public ApplicationInfo getApplicationInfo(String n, int f) throws NameNotFoundException { own(n); return man.app; }
    private static <T> T need(T t, ComponentName c) throws NameNotFoundException { if (t == null) throw new NameNotFoundException(c.toString()); return t; }
    public ActivityInfo getActivityInfo(ComponentName c, int f) throws NameNotFoundException { return need(man.activities.get(c.getClassName()), c); }
    public ActivityInfo getReceiverInfo(ComponentName c, int f) throws NameNotFoundException { return need(man.receivers.get(c.getClassName()), c); }
    public ServiceInfo getServiceInfo(ComponentName c, int f) throws NameNotFoundException { return need(man.services.get(c.getClassName()), c); }
    public ProviderInfo getProviderInfo(ComponentName c, int f) throws NameNotFoundException { return need(man.providers.get(c.getClassName()), c); }
    public ProviderInfo resolveContentProvider(String a, int f) { for (ProviderInfo i : man.providers.values()) if (i.authority != null && List.of(i.authority.split(";")).contains(a)) return i; return null; }
    private <T extends ComponentInfo> List<T> match(Map<String, T> m, Intent i) {
        List<T> r = new ArrayList<>();
        if (i.getPackage() != null && !i.getPackage().equals(p("package"))) return r;
        if (i.getComponent() != null) { T t = i.getComponent().getPackageName().equals(p("package")) ? m.get(i.getComponent().getClassName()) : null; if (t != null) r.add(t); return r; }
        for (T t : m.values()) for (IntentFilter f : man.filters.getOrDefault(t.name, List.of())) if (f.hasAction(i.getAction()) && (i.getScheme() == null || f.hasDataScheme(i.getScheme())) && !r.contains(t)) r.add(t);
        return r;
    }
    public List<ResolveInfo> queryIntentActivities(Intent i, int f) { List<ResolveInfo> l = new ArrayList<>(); for (ActivityInfo a : match(man.activities, i)) { ResolveInfo r = new ResolveInfo(); r.activityInfo = a; l.add(r); } return l; }
    public List<ResolveInfo> queryBroadcastReceivers(Intent i, int f) { List<ResolveInfo> l = new ArrayList<>(); for (ActivityInfo a : match(man.receivers, i)) { ResolveInfo r = new ResolveInfo(); r.activityInfo = a; l.add(r); } return l; }
    public List<ResolveInfo> queryIntentServices(Intent i, int f) { List<ResolveInfo> l = new ArrayList<>(); for (ServiceInfo a : match(man.services, i)) { ResolveInfo r = new ResolveInfo(); r.serviceInfo = a; l.add(r); } return l; }
    public List<ResolveInfo> queryIntentContentProviders(Intent i, int f) { return new ArrayList<>(); }
    public ResolveInfo resolveActivity(Intent i, int f) { List<ResolveInfo> l = queryIntentActivities(i, f); return l.isEmpty() ? null : l.get(0); }
    public ResolveInfo resolveService(Intent i, int f) { List<ResolveInfo> l = queryIntentServices(i, f); return l.isEmpty() ? null : l.get(0); }
    public Intent getLaunchIntentForPackage(String n) { return p("package").equals(n) ? new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(n, p("launcher")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) : null; }
    public List<PackageInfo> getInstalledPackages(int f) { try { return new ArrayList<>(List.of(getPackageInfo(p("package"), f))); } catch (NameNotFoundException e) { throw new AssertionError(e); } }
    public List<ApplicationInfo> getInstalledApplications(int f) { return new ArrayList<>(List.of(man.app)); }
    public CharSequence getApplicationLabel(ApplicationInfo a) { return p("label"); }
    public String getNameForUid(int u) { return p("package"); }
    public String[] getPackagesForUid(int u) { return new String[] {p("package")}; }
    public int getPackageUid(String n, int f) throws NameNotFoundException { own(n); return 10000; }
    public String getInstallerPackageName(String n) { return null; }
    public InstallSourceInfo getInstallSourceInfo(String n) throws NameNotFoundException { own(n); return new InstallSourceInfo(); }
    public List<ModuleInfo> getInstalledModules(int f) { return new ArrayList<>(); }
    public boolean isDeviceUpgrading() { return false; }
    public boolean hasSystemFeature(String n) { return switch (String.valueOf(n)) {
            case FEATURE_TOUCHSCREEN, FEATURE_WIFI, "android.hardware.touchscreen.multitouch", "android.hardware.microphone", "android.hardware.audio.output", "android.hardware.screen.portrait", "android.hardware.screen.landscape" -> true;
            case FEATURE_CAMERA, "android.hardware.camera.any", "android.hardware.camera.front" -> dev.droine.host.Native.cameraCount() > 0;
            default -> false;
        }; }
    public int checkPermission(String perm, String pkg) { return p("package").equals(pkg) ? android.app.Permissions.check(perm) : PERMISSION_DENIED; }
    public int getComponentEnabledSetting(ComponentName c) { return 0; }
    public void setComponentEnabledSetting(ComponentName c, int s, int f) {}
    public int getApplicationEnabledSetting(String n) { return 0; }
    public boolean isInstantApp() { return false; }
    public boolean isSafeMode() { return false; }
    public boolean canRequestPackageInstalls() { return false; }

    // Android 13 forms with flag objects.
    public static final class PackageInfoFlags { final long v; private PackageInfoFlags(long v) { this.v = v; } public static PackageInfoFlags of(long v) { return new PackageInfoFlags(v); } public long getValue() { return v; } }
    public static final class ApplicationInfoFlags { final long v; private ApplicationInfoFlags(long v) { this.v = v; } public static ApplicationInfoFlags of(long v) { return new ApplicationInfoFlags(v); } public long getValue() { return v; } }
    public static final class ComponentInfoFlags { final long v; private ComponentInfoFlags(long v) { this.v = v; } public static ComponentInfoFlags of(long v) { return new ComponentInfoFlags(v); } public long getValue() { return v; } }
    public static final class ResolveInfoFlags { final long v; private ResolveInfoFlags(long v) { this.v = v; } public static ResolveInfoFlags of(long v) { return new ResolveInfoFlags(v); } public long getValue() { return v; } }
    public PackageInfo getPackageInfo(String n, PackageInfoFlags f) throws NameNotFoundException { return getPackageInfo(n, (int) f.v); }
    public ApplicationInfo getApplicationInfo(String n, ApplicationInfoFlags f) throws NameNotFoundException { return getApplicationInfo(n, (int) f.v); }
    public ActivityInfo getActivityInfo(ComponentName c, ComponentInfoFlags f) throws NameNotFoundException { return getActivityInfo(c, (int) f.v); }
    public ActivityInfo getReceiverInfo(ComponentName c, ComponentInfoFlags f) throws NameNotFoundException { return getReceiverInfo(c, (int) f.v); }
    public ServiceInfo getServiceInfo(ComponentName c, ComponentInfoFlags f) throws NameNotFoundException { return getServiceInfo(c, (int) f.v); }
    public ProviderInfo getProviderInfo(ComponentName c, ComponentInfoFlags f) throws NameNotFoundException { return getProviderInfo(c, (int) f.v); }
    public ProviderInfo resolveContentProvider(String a, ComponentInfoFlags f) { return resolveContentProvider(a, (int) f.v); }
    public List<ResolveInfo> queryIntentActivities(Intent i, ResolveInfoFlags f) { return queryIntentActivities(i, (int) f.v); }
    public List<ResolveInfo> queryBroadcastReceivers(Intent i, ResolveInfoFlags f) { return queryBroadcastReceivers(i, (int) f.v); }
    public List<ResolveInfo> queryIntentServices(Intent i, ResolveInfoFlags f) { return queryIntentServices(i, (int) f.v); }
    public ResolveInfo resolveActivity(Intent i, ResolveInfoFlags f) { return resolveActivity(i, (int) f.v); }
    public ResolveInfo resolveService(Intent i, ResolveInfoFlags f) { return resolveService(i, (int) f.v); }
    public List<PackageInfo> getInstalledPackages(PackageInfoFlags f) { return getInstalledPackages((int) f.v); }
    public List<ApplicationInfo> getInstalledApplications(ApplicationInfoFlags f) { return getInstalledApplications((int) f.v); }
}
