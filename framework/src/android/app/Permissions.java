package android.app;

import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import dev.droine.host.Native;
import java.io.File;
import java.util.List;
import java.util.Set;

/** Permission decisions. Normal permissions follow the manifest; others need the user's answer. */
public final class Permissions {
    private Permissions() {}
    private static final Set<String> NORMAL = Set.of("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.ACCESS_WIFI_STATE",
        "android.permission.VIBRATE", "android.permission.WAKE_LOCK", "android.permission.FOREGROUND_SERVICE", "android.permission.RECEIVE_BOOT_COMPLETED", "android.permission.SET_ALARM");
    private static SharedPreferences store() { return SharedPreferencesImpl.get(new File(System.getProperty("droine.data"), "droine_permissions.xml")); }
    private static boolean declared(String p) { return List.of(System.getProperty("droine.permissions").split(",")).contains(p); }
    public static int check(String p) {
        boolean ok = declared(p) && (NORMAL.contains(p) || store().getBoolean(p, false));
        return ok ? PackageManager.PERMISSION_GRANTED : PackageManager.PERMISSION_DENIED;
    }
    /** Asks the user. A refusal is never remembered as a grant, and grants persist per app. */
    static int request(String p) {
        if (check(p) == PackageManager.PERMISSION_GRANTED) return PackageManager.PERMISSION_GRANTED;
        if (!declared(p) || !Native.ask(System.getProperty("droine.label"), "Allow this app to use the permission\n\n" + p + "?")) return PackageManager.PERMISSION_DENIED;
        store().edit().putBoolean(p, true).apply();
        return PackageManager.PERMISSION_GRANTED;
    }
}
