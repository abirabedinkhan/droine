package android.content.pm;

public class ResolveInfo {
    public ActivityInfo activityInfo;
    public ServiceInfo serviceInfo;
    public ProviderInfo providerInfo;
    public android.content.IntentFilter filter;
    public int priority, match;
    public String resolvePackageName;
    public ResolveInfo() {}
    public CharSequence loadLabel(PackageManager pm) { return System.getProperty("droine.label"); }
}
