package android.content;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;

public abstract class Context {
    public static final int MODE_PRIVATE = 0, MODE_APPEND = 0x8000, BIND_AUTO_CREATE = 1, RECEIVER_EXPORTED = 2, RECEIVER_NOT_EXPORTED = 4;
    public static final String LAYOUT_INFLATER_SERVICE = "layout_inflater", WINDOW_SERVICE = "window", CLIPBOARD_SERVICE = "clipboard", INPUT_METHOD_SERVICE = "input_method",
        CONNECTIVITY_SERVICE = "connectivity", NOTIFICATION_SERVICE = "notification", ALARM_SERVICE = "alarm", ACTIVITY_SERVICE = "activity", AUDIO_SERVICE = "audio",
        VIBRATOR_SERVICE = "vibrator", LOCATION_SERVICE = "location", SENSOR_SERVICE = "sensor", POWER_SERVICE = "power", ACCESSIBILITY_SERVICE = "accessibility", UI_MODE_SERVICE = "uimode";
    public abstract Resources getResources();
    public abstract Resources.Theme getTheme();
    public abstract void setTheme(int id);
    public abstract Context getApplicationContext();
    public abstract String getPackageName();
    public abstract PackageManager getPackageManager();
    public abstract ApplicationInfo getApplicationInfo();
    public abstract ClassLoader getClassLoader();
    public abstract Object getSystemService(String name);
    public abstract String getSystemServiceName(Class<?> c);
    public abstract SharedPreferences getSharedPreferences(String name, int mode);
    public abstract File getDataDir();
    public abstract void startActivity(Intent i);
    public abstract ComponentName startService(Intent i);
    public abstract boolean stopService(Intent i);
    public abstract boolean bindService(Intent i, ServiceConnection c, int flags);
    public abstract void unbindService(ServiceConnection c);
    public abstract void sendBroadcast(Intent i);
    public abstract Intent registerReceiver(BroadcastReceiver r, IntentFilter f);
    public abstract void unregisterReceiver(BroadcastReceiver r);
    public abstract int checkSelfPermission(String p);

    /** Components of the app that want configuration and memory events. */
    static final java.util.List<ComponentCallbacks> CALLBACKS = new java.util.concurrent.CopyOnWriteArrayList<>();
    public void registerComponentCallbacks(ComponentCallbacks c) { CALLBACKS.add(c); }
    public void unregisterComponentCallbacks(ComponentCallbacks c) { CALLBACKS.remove(c); }
    /** Host hook. */
    public static void configurationChanged(android.content.res.Configuration c) { for (ComponentCallbacks x : CALLBACKS) x.onConfigurationChanged(c); }
    public android.database.sqlite.SQLiteDatabase openOrCreateDatabase(String n, int mode, android.database.sqlite.SQLiteDatabase.CursorFactory f) { return android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(getDatabasePath(n), f); }
    public android.database.sqlite.SQLiteDatabase openOrCreateDatabase(String n, int mode, android.database.sqlite.SQLiteDatabase.CursorFactory f, android.database.DatabaseErrorHandler h) { return openOrCreateDatabase(n, mode, f); }
    private ContentResolver resolver;
    public ContentResolver getContentResolver() { if (resolver == null) resolver = new ContentResolver(this); return resolver; }
    /** Configuration overrides are not applied: there is one configuration per process. */
    public abstract Context createConfigurationContext(android.content.res.Configuration c);
    public Context createDeviceProtectedStorageContext() { return this; }
    public Context createAttributionContext(String t) { return this; }
    public Context createPackageContext(String p, int f) throws PackageManager.NameNotFoundException { if (!p.equals(getPackageName())) throw new PackageManager.NameNotFoundException(p); return this; }
    public boolean isDeviceProtectedStorage() { return false; }
    public boolean isRestricted() { return false; }
    public String getPackageResourcePath() { return getPackageCodePath(); }
    public String getOpPackageName() { return getPackageName(); }
    public String getAttributionTag() { return null; }
    public int checkPermission(String p, int pid, int uid) { return checkSelfPermission(p); }
    public int checkCallingOrSelfPermission(String p) { return checkSelfPermission(p); }
    public void startActivities(Intent[] l) { for (Intent i : l) startActivity(i); }
    public Intent registerReceiver(BroadcastReceiver r, IntentFilter f, String perm, Handler h) { return registerReceiver(r, f); }
    public Intent registerReceiver(BroadcastReceiver r, IntentFilter f, String perm, Handler h, int flags) { return registerReceiver(r, f); }
    public void sendBroadcast(Intent i, String perm) { sendBroadcast(i); }
    public void sendBroadcast(Intent i, String perm, android.os.Bundle options) { sendBroadcast(i, perm); }
    public void sendBroadcastWithMultiplePermissions(Intent i, String[] perms) { sendBroadcast(i); }
    public void sendOrderedBroadcast(Intent i, String perm) { sendBroadcast(i); }
    public String[] databaseList() { String[] l = new File(getDataDir(), "databases").list(); return l == null ? new String[0] : l; }
    public boolean deleteDatabase(String n) { return getDatabasePath(n).delete(); }
    public boolean deleteSharedPreferences(String n) { return new File(getDataDir(), "shared_prefs/" + n + ".xml").delete(); }
    public File[] getExternalFilesDirs(String t) { return new File[] {getExternalFilesDir(t)}; }
    public File[] getExternalCacheDirs() { return new File[] {getExternalCacheDir()}; }
    public File getObbDir() { return dir(getDataDir(), "obb"); }
    public AssetManager getAssets() { return getResources().getAssets(); }
    public Looper getMainLooper() { return Looper.getMainLooper(); }
    public java.util.concurrent.Executor getMainExecutor() { Handler h = new Handler(Looper.getMainLooper()); return h::post; }
    @SuppressWarnings("unchecked") public final <T> T getSystemService(Class<T> c) { String n = getSystemServiceName(c); return n == null ? null : (T) getSystemService(n); }
    public final String getString(int id) { return getResources().getString(id); }
    public final String getString(int id, Object... a) { return getResources().getString(id, a); }
    public final CharSequence getText(int id) { return getResources().getText(id); }
    public final int getColor(int id) { return getResources().getColor(id, getTheme()); }
    public final ColorStateList getColorStateList(int id) { return getResources().getColorStateList(id, getTheme()); }
    public final Drawable getDrawable(int id) { return getResources().getDrawable(id, getTheme()); }
    public final TypedArray obtainStyledAttributes(int[] a) { return getTheme().obtainStyledAttributes(a); }
    public final TypedArray obtainStyledAttributes(int style, int[] a) { return getTheme().obtainStyledAttributes(style, a); }
    public final TypedArray obtainStyledAttributes(AttributeSet s, int[] a) { return getTheme().obtainStyledAttributes(s, a, 0, 0); }
    public final TypedArray obtainStyledAttributes(AttributeSet s, int[] a, int d, int r) { return getTheme().obtainStyledAttributes(s, a, d, r); }
    public void startActivity(Intent i, Bundle options) { startActivity(i); }
    public ComponentName startForegroundService(Intent i) { return startService(i); }
    public Intent registerReceiver(BroadcastReceiver r, IntentFilter f, int flags) { return registerReceiver(r, f); }
    private File dir(File parent, String n) { File f = new File(parent, n); f.mkdirs(); return f; }
    public File getFilesDir() { return dir(getDataDir(), "files"); }
    public File getCacheDir() { return dir(getDataDir(), "cache"); }
    public File getCodeCacheDir() { return dir(getDataDir(), "code_cache"); }
    public File getNoBackupFilesDir() { return dir(getDataDir(), "no_backup"); }
    public File getDir(String n, int mode) { return dir(getDataDir(), "app_" + n); }
    public File getExternalFilesDir(String t) { File f = dir(getDataDir(), "external/files"); return t == null ? f : dir(f, t); }
    public File getExternalCacheDir() { return dir(getDataDir(), "external/cache"); }
    public File getDatabasePath(String n) { File f = new File(n); return f.isAbsolute() ? f : new File(dir(getDataDir(), "databases"), n); }
    private File file(String n) { if (n.contains("/") || n.contains("\\")) throw new IllegalArgumentException("File " + n + " contains a path separator"); return new File(getFilesDir(), n); }
    public File getFileStreamPath(String n) { return file(n); }
    public FileInputStream openFileInput(String n) throws FileNotFoundException { return new FileInputStream(file(n)); }
    public FileOutputStream openFileOutput(String n, int mode) throws FileNotFoundException { return new FileOutputStream(file(n), (mode & MODE_APPEND) != 0); }
    public boolean deleteFile(String n) { return file(n).delete(); }
    public String[] fileList() { String[] l = getFilesDir().list(); return l == null ? new String[0] : l; }
    public String getPackageCodePath() { return System.getProperty("droine.apkPath"); }
}
