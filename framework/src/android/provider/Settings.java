package android.provider;

import android.content.ContentResolver;
import android.content.SharedPreferences;
import android.net.Uri;

/** Device settings with fixed defaults. */
public final class Settings {
    public static final String ACTION_SETTINGS = "android.settings.SETTINGS", ACTION_APPLICATION_DETAILS_SETTINGS = "android.settings.APPLICATION_DETAILS_SETTINGS", ACTION_WIRELESS_SETTINGS = "android.settings.WIRELESS_SETTINGS",
        ACTION_WIFI_SETTINGS = "android.settings.WIFI_SETTINGS", ACTION_APP_NOTIFICATION_SETTINGS = "android.settings.APP_NOTIFICATION_SETTINGS", ACTION_MANAGE_OVERLAY_PERMISSION = "android.settings.action.MANAGE_OVERLAY_PERMISSION",
        ACTION_LOCATION_SOURCE_SETTINGS = "android.settings.LOCATION_SOURCE_SETTINGS", EXTRA_APP_PACKAGE = "android.provider.extra.APP_PACKAGE";
    private Settings() {}
    public static class SettingNotFoundException extends android.util.AndroidException { public SettingNotFoundException(String m) { super(m); } }
    public static boolean canDrawOverlays(android.content.Context c) { return false; }
    /** A random id per app, created once and kept in the app's data. */
    private static synchronized String androidId() {
        try {
            java.nio.file.Path p = java.nio.file.Path.of(java.lang.System.getProperty("droine.data"), "droine_android_id");
            if (!java.nio.file.Files.exists(p)) java.nio.file.Files.writeString(p, String.format("%016x", new java.security.SecureRandom().nextLong()));
            return java.nio.file.Files.readString(p);
        } catch (java.io.IOException e) {
            return null;
        }
    }
    static String value(String n) {
        return switch (n) {
            case "android_id" -> androidId();
            case "animator_duration_scale", "transition_animation_scale", "window_animation_scale", "font_scale" -> "1.0";
            case "airplane_mode_on", "adb_enabled", "development_settings_enabled", "accelerometer_rotation", "accessibility_enabled", "auto_time" -> "0";
            case "screen_brightness" -> "128";
            default -> null;
        };
    }
    private static int integer(String n, Integer d) throws SettingNotFoundException {
        String v = value(n);
        if (v == null && d == null) throw new SettingNotFoundException(n);
        return v == null ? d : (int) Float.parseFloat(v);
    }
    public static class NameValueTable { }
    public static final class Secure extends NameValueTable {
        public static final String ANDROID_ID = "android_id", ENABLED_ACCESSIBILITY_SERVICES = "enabled_accessibility_services", ACCESSIBILITY_ENABLED = "accessibility_enabled", DEFAULT_INPUT_METHOD = "default_input_method";
        public static String getString(ContentResolver r, String n) { return value(n); }
        public static int getInt(ContentResolver r, String n, int d) { try { return integer(n, d); } catch (SettingNotFoundException e) { return d; } }
        public static int getInt(ContentResolver r, String n) throws SettingNotFoundException { return integer(n, null); }
        public static long getLong(ContentResolver r, String n, long d) { return getInt(r, n, (int) d); }
        public static Uri getUriFor(String n) { return Uri.parse("content://settings/secure/" + n); }
    }
    public static final class System extends NameValueTable {
        public static final String SCREEN_BRIGHTNESS = "screen_brightness", ACCELEROMETER_ROTATION = "accelerometer_rotation", FONT_SCALE = "font_scale", TIME_12_24 = "time_12_24", SCREEN_OFF_TIMEOUT = "screen_off_timeout", AIRPLANE_MODE_ON = "airplane_mode_on";
        public static final Uri DEFAULT_RINGTONE_URI = Uri.parse("content://settings/system/ringtone"), DEFAULT_NOTIFICATION_URI = Uri.parse("content://settings/system/notification_sound");
        public static String getString(ContentResolver r, String n) { return value(n); }
        public static int getInt(ContentResolver r, String n, int d) { return Secure.getInt(r, n, d); }
        public static int getInt(ContentResolver r, String n) throws SettingNotFoundException { return integer(n, null); }
        public static float getFloat(ContentResolver r, String n, float d) { String v = value(n); return v == null ? d : Float.parseFloat(v); }
        public static Uri getUriFor(String n) { return Uri.parse("content://settings/system/" + n); }
        public static boolean canWrite(android.content.Context c) { return false; }
    }
    public static final class Global extends NameValueTable {
        public static final String ADB_ENABLED = "adb_enabled", AIRPLANE_MODE_ON = "airplane_mode_on", ANIMATOR_DURATION_SCALE = "animator_duration_scale", AUTO_TIME = "auto_time", DEVELOPMENT_SETTINGS_ENABLED = "development_settings_enabled", DEVICE_NAME = "device_name";
        public static String getString(ContentResolver r, String n) { return value(n); }
        public static int getInt(ContentResolver r, String n, int d) { return Secure.getInt(r, n, d); }
        public static int getInt(ContentResolver r, String n) throws SettingNotFoundException { return integer(n, null); }
        public static float getFloat(ContentResolver r, String n, float d) { return System.getFloat(r, n, d); }
        public static long getLong(ContentResolver r, String n, long d) { return Secure.getInt(r, n, (int) d); }
        public static Uri getUriFor(String n) { return Uri.parse("content://settings/global/" + n); }
    }
}
