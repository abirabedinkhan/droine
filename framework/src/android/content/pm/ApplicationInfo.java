package android.content.pm;

public class ApplicationInfo {
    public static final int FLAG_DEBUGGABLE = 2;
    public String packageName, processName, dataDir, sourceDir, nativeLibraryDir, name, className;
    public int targetSdkVersion, flags, uid = 10000, theme, icon, labelRes;
    public android.os.Bundle metaData = new android.os.Bundle();
    public CharSequence loadLabel(PackageManager pm) { return System.getProperty("droine.label"); }
}
