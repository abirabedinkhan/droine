package android.content;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import java.io.File;

public class ContextWrapper extends Context {
    Context base;
    public ContextWrapper(Context b) { base = b; }
    protected void attachBaseContext(Context b) { if (base != null) throw new IllegalStateException("Base context already set"); base = b; }
    public Context getBaseContext() { return base; }
    @Override public Context createConfigurationContext(android.content.res.Configuration c) { return base.createConfigurationContext(c); }
    @Override public Resources getResources() { return base.getResources(); }
    @Override public Resources.Theme getTheme() { return base.getTheme(); }
    @Override public void setTheme(int id) { base.setTheme(id); }
    @Override public Context getApplicationContext() { return base.getApplicationContext(); }
    @Override public String getPackageName() { return base.getPackageName(); }
    @Override public PackageManager getPackageManager() { return base.getPackageManager(); }
    @Override public ApplicationInfo getApplicationInfo() { return base.getApplicationInfo(); }
    @Override public ClassLoader getClassLoader() { return base.getClassLoader(); }
    @Override public Object getSystemService(String n) { return base.getSystemService(n); }
    @Override public String getSystemServiceName(Class<?> c) { return base.getSystemServiceName(c); }
    @Override public SharedPreferences getSharedPreferences(String n, int m) { return base.getSharedPreferences(n, m); }
    @Override public File getDataDir() { return base.getDataDir(); }
    @Override public void startActivity(Intent i) { base.startActivity(i); }
    @Override public ComponentName startService(Intent i) { return base.startService(i); }
    @Override public boolean stopService(Intent i) { return base.stopService(i); }
    @Override public boolean bindService(Intent i, ServiceConnection c, int f) { return base.bindService(i, c, f); }
    @Override public void unbindService(ServiceConnection c) { base.unbindService(c); }
    @Override public void sendBroadcast(Intent i) { base.sendBroadcast(i); }
    @Override public Intent registerReceiver(BroadcastReceiver r, IntentFilter f) { return base.registerReceiver(r, f); }
    @Override public void unregisterReceiver(BroadcastReceiver r) { base.unregisterReceiver(r); }
    @Override public int checkSelfPermission(String p) { return base.checkSelfPermission(p); }
}
