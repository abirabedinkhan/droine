package android.os;

import java.io.File;

public class Environment {
    public static final String MEDIA_MOUNTED = "mounted", DIRECTORY_DOWNLOADS = "Download", DIRECTORY_PICTURES = "Pictures", DIRECTORY_DOCUMENTS = "Documents", DIRECTORY_MUSIC = "Music";
    /** Shared storage is confined to the app's own data directory. */
    public static File getExternalStorageDirectory() { File f = new File(System.getProperty("droine.data"), "external"); f.mkdirs(); return f; }
    public static File getExternalStoragePublicDirectory(String t) { File f = new File(getExternalStorageDirectory(), t); f.mkdirs(); return f; }
    public static String getExternalStorageState() { return MEDIA_MOUNTED; }
    public static File getRootDirectory() { return new File("/system"); }
    public static File getDownloadCacheDirectory() { File f = new File(System.getProperty("droine.data"), "cache"); f.mkdirs(); return f; }
    public static boolean isExternalStorageEmulated() { return true; }
    public static boolean isExternalStorageRemovable() { return false; }
    public static boolean isExternalStorageManager() { return false; }
    public static boolean isExternalStorageLegacy() { return false; }
    public static String getExternalStorageState(File f) { return MEDIA_MOUNTED; }
    public static String getStorageState(File f) { return MEDIA_MOUNTED; }
    public static File getDataDirectory() { return new File(System.getProperty("droine.data")); }
}
