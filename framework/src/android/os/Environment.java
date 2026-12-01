package android.os;

import java.io.File;

public class Environment {
    public static final String MEDIA_MOUNTED = "mounted", DIRECTORY_DOWNLOADS = "Download", DIRECTORY_PICTURES = "Pictures", DIRECTORY_DOCUMENTS = "Documents", DIRECTORY_MUSIC = "Music",
        DIRECTORY_DCIM = "DCIM", DIRECTORY_MOVIES = "Movies", DIRECTORY_ALARMS = "Alarms", DIRECTORY_NOTIFICATIONS = "Notifications", DIRECTORY_PODCASTS = "Podcasts", DIRECTORY_RINGTONES = "Ringtones",
        DIRECTORY_AUDIOBOOKS = "Audiobooks", DIRECTORY_RECORDINGS = "Recordings", DIRECTORY_SCREENSHOTS = "Screenshots";
    /** Shared storage (/sdcard) is a folder shared by all apps; DCIM, Download and the other
     *  shared folders may be Windows folders (see config.toml). */
    public static File getExternalStorageDirectory() { return new File(dev.droine.rt.Storage.root()); }
    public static File getExternalStoragePublicDirectory(String t) { File f = new File(dev.droine.rt.Storage.folder(t)); f.mkdirs(); return f; }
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
