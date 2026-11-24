package android.content.pm;

public class ApplicationInfo extends PackageItemInfo {
    public static final int FLAG_SYSTEM = 1, FLAG_DEBUGGABLE = 2, FLAG_INSTALLED = 1 << 23, FLAG_LARGE_HEAP = 1 << 20;
    public String processName, dataDir, deviceProtectedDataDir, sourceDir, publicSourceDir, nativeLibraryDir, className, taskAffinity, permission;
    public String[] splitSourceDirs, splitPublicSourceDirs, sharedLibraryFiles;
    public int targetSdkVersion, minSdkVersion, compileSdkVersion, flags = FLAG_INSTALLED, uid = 10000, theme, category = -1;
    public boolean enabled = true;
    public ApplicationInfo() {}
    public ApplicationInfo(ApplicationInfo o) { super(o); processName = o.processName; dataDir = o.dataDir; sourceDir = o.sourceDir; publicSourceDir = o.publicSourceDir; nativeLibraryDir = o.nativeLibraryDir; className = o.className; targetSdkVersion = o.targetSdkVersion; flags = o.flags; theme = o.theme; }
}
