package android.content;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import java.io.File;

public class ContextWrapper extends Context {
    Context mBase;
    public ContextWrapper(Context b) { mBase = b; }
    protected void attachBaseContext(Context b) { if (mBase != null) throw new IllegalStateException("Base context already set"); mBase = b; }
    public Context getBaseContext() { return mBase; }
    @Override public Context createConfigurationContext(android.content.res.Configuration c) { return mBase.createConfigurationContext(c); }
    @Override public Resources getResources() { return mBase.getResources(); }
    @Override public Resources.Theme getTheme() { return mBase.getTheme(); }
    @Override public void setTheme(int id) { mBase.setTheme(id); }
    @Override public Context getApplicationContext() { return mBase.getApplicationContext(); }
    @Override public String getPackageName() { return mBase.getPackageName(); }
    @Override public PackageManager getPackageManager() { return mBase.getPackageManager(); }
    @Override public ApplicationInfo getApplicationInfo() { return mBase.getApplicationInfo(); }
    @Override public ClassLoader getClassLoader() { return mBase.getClassLoader(); }
    @Override public Object getSystemService(String n) { return mBase.getSystemService(n); }
    @Override public String getSystemServiceName(Class<?> c) { return mBase.getSystemServiceName(c); }
    @Override public SharedPreferences getSharedPreferences(String n, int m) { return mBase.getSharedPreferences(n, m); }
    @Override public File getDataDir() { return mBase.getDataDir(); }
    @Override public void startActivity(Intent i) { mBase.startActivity(i); }
    @Override public ComponentName startService(Intent i) { return mBase.startService(i); }
    @Override public boolean stopService(Intent i) { return mBase.stopService(i); }
    @Override public boolean bindService(Intent i, ServiceConnection c, int f) { return mBase.bindService(i, c, f); }
    @Override public void unbindService(ServiceConnection c) { mBase.unbindService(c); }
    @Override public void sendBroadcast(Intent i) { mBase.sendBroadcast(i); }
    @Override public Intent registerReceiver(BroadcastReceiver r, IntentFilter f) { return mBase.registerReceiver(r, f); }
    @Override public void unregisterReceiver(BroadcastReceiver r) { mBase.unregisterReceiver(r); }
    @Override public int checkSelfPermission(String p) { return mBase.checkSelfPermission(p); }
}
