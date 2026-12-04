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
    private static final List<Map.Entry<BroadcastReceiver, IntentFilter>> RECEIVERS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final PackageManager PM = new PackageManager();
    static Application app;
    private Resources.Theme theme;
    /** The Application, Activity or Service this is the base of: its inflater works for them. */
    private final Context outer;
    private LayoutInflater inflater;
    ContextImpl() { outer = null; }
    ContextImpl(Context outer) { this.outer = outer; }

    @Override public Context createConfigurationContext(android.content.res.Configuration c) { Resources.night(c); return new ContextImpl(); }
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
    private static final android.location.LocationManager LOCATION = new android.location.LocationManager();
    private static final android.net.wifi.WifiManager WIFI = new android.net.wifi.WifiManager();
    private static final android.os.VibratorManager VIBRATOR = new android.os.VibratorManager();
    @Override public Object getSystemService(String n) {
        switch (n) {
            case LAYOUT_INFLATER_SERVICE: if (inflater == null) inflater = new LayoutInflater(outer != null ? outer : this); return inflater;
            case WINDOW_SERVICE: return new android.view.WindowManagerImpl();
            case CLIPBOARD_SERVICE: return new ClipboardManager();
            case INPUT_METHOD_SERVICE: return new android.view.inputmethod.InputMethodManager();
            case ACTIVITY_SERVICE: return new ActivityManager();
            case POWER_SERVICE: return new android.os.PowerManager();
            case CONNECTIVITY_SERVICE: return new android.net.ConnectivityManager();
            case ALARM_SERVICE: return new AlarmManager();
            case "phone": return new android.telephony.TelephonyManager();
            case "telephony_subscription_service": return android.telephony.SubscriptionManager.from(this);
            case "account": return android.accounts.AccountManager.get(this);
            case NOTIFICATION_SERVICE: return new NotificationManager();
            case LOCATION_SERVICE: return LOCATION;
            case "wifi": return WIFI;
            case "vibrator": return VIBRATOR.getDefaultVibrator();
            case "vibrator_manager": return VIBRATOR;
            case "captioning": return new android.view.accessibility.CaptioningManager(this);
            case "camera": return new android.hardware.camera2.CameraManager();
            default: return generated(n);
        }
    }
    private static final Map<String, String> NAMES = new HashMap<>();
    static {
        String[] l = {"notification", "android.app.NotificationManager", "audio", "android.media.AudioManager", "wifi", "android.net.wifi.WifiManager", "location", "android.location.LocationManager", "sensor", "android.hardware.SensorManager",
            "vibrator", "android.os.Vibrator", "display", "android.hardware.display.DisplayManager", "jobscheduler", "android.app.job.JobScheduler", "batterymanager", "android.os.BatteryManager", "storage", "android.os.storage.StorageManager",
            "user", "android.os.UserManager", "keyguard", "android.app.KeyguardManager", "appops", "android.app.AppOpsManager", "usagestats", "android.app.usage.UsageStatsManager", "uimode", "android.app.UiModeManager", "download", "android.app.DownloadManager",
            "accessibility", "android.view.accessibility.AccessibilityManager", "media_session", "android.media.session.MediaSessionManager", "shortcut", "android.content.pm.ShortcutManager", "telephony_subscription_service", "android.telephony.SubscriptionManager",
            "telecom", "android.telecom.TelecomManager", "camera", "android.hardware.camera2.CameraManager", "bluetooth", "android.bluetooth.BluetoothManager", "nsd", "android.net.nsd.NsdManager", "search", "android.app.SearchManager", "input", "android.hardware.input.InputManager",
            "launcherapps", "android.content.pm.LauncherApps", "restrictions", "android.content.RestrictionsManager", "role", "android.app.role.RoleManager", "textservices", "android.view.textservice.TextServicesManager", "media_router", "android.media.MediaRouter",
            "netstats", "android.app.usage.NetworkStatsManager", "fingerprint", "android.hardware.fingerprint.FingerprintManager", "biometric", "android.hardware.biometrics.BiometricManager", "companiondevice", "android.companion.CompanionDeviceManager", "autofill", "android.view.autofill.AutofillManager",
            "storagestats", "android.app.usage.StorageStatsManager", "vibrator_manager", "android.os.VibratorManager", "usb", "android.hardware.usb.UsbManager", "locale", "android.app.LocaleManager", "device_policy", "android.app.admin.DevicePolicyManager", "print", "android.print.PrintManager"};
        for (int i = 0; i < l.length; i += 2) NAMES.put(l[i], l[i + 1]);
    }
    /** A generated manager. Its methods log and answer with nothing. */
    private static Object generated(String n) {
        String cls = NAMES.get(n);
        if (cls == null || n.equals("fingerprint")) { Log.w("droine", "getSystemService(\"" + n + "\"): not available"); return null; }
        try {
            return dev.droine.rt.UnsupportedError.instance(Class.forName(cls));
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
    }
    @Override public String getSystemServiceName(Class<?> c) {
        for (var e : NAMES.entrySet()) if (e.getValue().equals(c.getName())) return e.getKey();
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
            case "CaptioningManager" -> "captioning";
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

    /** Services outside the app, such as Google Play services, do not exist. */
    private static boolean known(Intent i) {
        return i.getComponent() != null && i.getComponent().getPackageName().equals(System.getProperty("droine.package")) && android.content.pm.Manifest.get().services.containsKey(i.getComponent().getClassName());
    }
    private static Service service(Intent i) {
        if (i.getComponent() == null) throw new IllegalArgumentException("Service Intent must be explicit: " + i);
        String n = i.getComponent().getClassName();
        Service s = SERVICES.get(n);
        if (s == null) {
            s = (Service) ActivityStack.make(n);
            s.attachBaseContext(new ContextImpl(s));
            SERVICES.put(n, s);
            s.onCreate();
        }
        return s;
    }
    @Override public ComponentName startService(Intent i) {
        if (!known(i)) { Log.w("droine", "Unable to start service " + i + ": not found"); return null; }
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
        if (!known(i)) { Log.w("droine", "Unable to bind service " + i + ": not found"); return false; }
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
    @Override public Intent registerReceiver(BroadcastReceiver r, IntentFilter f) {
        // Without a receiver, apps only ask for the last sticky broadcast.
        if (r != null) RECEIVERS.add(Map.entry(r, f));
        if (!f.hasAction("android.intent.action.BATTERY_CHANGED")) return null;
        // A PC on mains power.
        return new Intent("android.intent.action.BATTERY_CHANGED").putExtra("present", true).putExtra("level", 100).putExtra("scale", 100).putExtra("plugged", 1).putExtra("status", 5).putExtra("health", 2).putExtra("temperature", 250).putExtra("voltage", 5000).putExtra("technology", "");
    }
    @Override public void unregisterReceiver(BroadcastReceiver r) {
        if (!RECEIVERS.removeIf(e -> e.getKey() == r)) throw new IllegalArgumentException("Receiver not registered: " + r);
    }
}
