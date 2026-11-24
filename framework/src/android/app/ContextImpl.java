package android.app;

import android.content.*;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Base context shared by the application, activities and services. */
final class ContextImpl extends Context {
    private static final Map<String, Service> SERVICES = new HashMap<>();
    private static final Map<ServiceConnection, Service> BOUND = new LinkedHashMap<>();
    private static final List<Map.Entry<BroadcastReceiver, IntentFilter>> RECEIVERS = new ArrayList<>();
    private static final PackageManager PM = new PackageManager();
    static Application app;
    private Resources.Theme theme;

    @Override public Resources getResources() { return Resources.getSystem(); }
    @Override public Resources.Theme getTheme() {
        if (theme == null) {
            theme = getResources().newTheme();
            int id = Integer.parseUnsignedInt(System.getProperty("droine.theme"));
            if (id != 0) theme.applyStyle(id, true);
        }
        return theme;
    }
    @Override public void setTheme(int id) { getTheme().applyStyle(id, true); }
    @Override public Context getApplicationContext() { return app; }
    @Override public String getPackageName() { return System.getProperty("droine.package"); }
    @Override public PackageManager getPackageManager() { return PM; }
    @Override public ApplicationInfo getApplicationInfo() {
        try { return PM.getApplicationInfo(getPackageName(), 0); } catch (PackageManager.NameNotFoundException e) { throw new AssertionError(e); }
    }
    @Override public ClassLoader getClassLoader() { return ContextImpl.class.getClassLoader(); }
    @Override public Object getSystemService(String n) {
        switch (n) {
            case LAYOUT_INFLATER_SERVICE: return new LayoutInflater(this);
            case WINDOW_SERVICE: return new android.view.WindowManager();
            case CLIPBOARD_SERVICE: return new ClipboardManager();
            case INPUT_METHOD_SERVICE: return new android.view.inputmethod.InputMethodManager();
            case ACTIVITY_SERVICE: return new ActivityManager();
            case POWER_SERVICE: return new android.os.PowerManager();
            case CONNECTIVITY_SERVICE: return new android.net.ConnectivityManager();
            case ALARM_SERVICE: return new AlarmManager();
            case "phone": return new android.telephony.TelephonyManager();
            case "account": return android.accounts.AccountManager.get(this);
            default:
                Log.e("droine", new dev.droine.rt.UnsupportedError("getSystemService(\"" + n + "\")", "service is not implemented; returning null").getMessage());
                return null;
        }
    }
    @Override public String getSystemServiceName(Class<?> c) {
        return switch (c.getSimpleName()) {
            case "LayoutInflater" -> LAYOUT_INFLATER_SERVICE;
            case "WindowManager" -> WINDOW_SERVICE;
            case "ClipboardManager" -> CLIPBOARD_SERVICE;
            case "InputMethodManager" -> INPUT_METHOD_SERVICE;
            case "ActivityManager" -> ACTIVITY_SERVICE;
            case "PowerManager" -> POWER_SERVICE;
            case "ConnectivityManager" -> CONNECTIVITY_SERVICE;
            case "AlarmManager" -> ALARM_SERVICE;
            case "TelephonyManager" -> "phone";
            case "AccountManager" -> "account";
            default -> c.getSimpleName();
        };
    }
    @Override public SharedPreferences getSharedPreferences(String n, int mode) {
        if (n.contains("/") || n.contains("\\")) throw new IllegalArgumentException("name contains a path separator: " + n);
        File d = new File(getDataDir(), "shared_prefs");
        d.mkdirs();
        return SharedPreferencesImpl.get(new File(d, n + ".xml"));
    }
    @Override public File getDataDir() { return new File(System.getProperty("droine.data")); }
    @Override public void startActivity(Intent i) { ActivityStack.get().start(i, null, -1); }
    @Override public int checkSelfPermission(String p) { return Permissions.check(p); }

    private static Service service(Intent i) {
        if (i.getComponent() == null) throw new IllegalArgumentException("Service Intent must be explicit: " + i);
        String n = i.getComponent().getClassName();
        Service s = SERVICES.get(n);
        if (s == null) {
            s = (Service) ActivityStack.make(n);
            s.attachBaseContext(new ContextImpl());
            SERVICES.put(n, s);
            s.onCreate();
        }
        return s;
    }
    @Override public ComponentName startService(Intent i) {
        Handler h = new Handler(Looper.getMainLooper());
        h.post(() -> { Service s = service(i); s.started = true; s.onStartCommand(i, 0, ++s.startId); });
        return i.getComponent();
    }
    static boolean stop(String n) {
        Service s = SERVICES.get(n);
        if (s == null) return false;
        s.started = false;
        if (!BOUND.containsValue(s)) { SERVICES.remove(n); new Handler(Looper.getMainLooper()).post(s::onDestroy); }
        return true;
    }
    @Override public boolean stopService(Intent i) { return stop(i.getComponent().getClassName()); }
    @Override public boolean bindService(Intent i, ServiceConnection c, int flags) {
        new Handler(Looper.getMainLooper()).post(() -> {
            Service s = service(i);
            BOUND.put(c, s);
            IBinder b = s.onBind(i);
            if (b != null) c.onServiceConnected(i.getComponent(), b);
        });
        return true;
    }
    @Override public void unbindService(ServiceConnection c) {
        Service s = BOUND.remove(c);
        if (s == null) return;
        s.onUnbind(new Intent());
        if (!s.started) stop(s.getClass().getName());
    }
    @Override public void sendBroadcast(Intent i) {
        for (var e : new ArrayList<>(RECEIVERS))
            if (e.getValue().hasAction(i.getAction())) new Handler(Looper.getMainLooper()).post(() -> e.getKey().onReceive(app, i));
    }
    @Override public Intent registerReceiver(BroadcastReceiver r, IntentFilter f) { RECEIVERS.add(Map.entry(r, f)); return null; }
    @Override public void unregisterReceiver(BroadcastReceiver r) {
        if (!RECEIVERS.removeIf(e -> e.getKey() == r)) throw new IllegalArgumentException("Receiver not registered: " + r);
    }
}
