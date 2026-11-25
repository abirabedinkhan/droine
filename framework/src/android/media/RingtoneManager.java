package android.media;

import android.content.Context;
import android.net.Uri;

/** Ringtones are the sounds of Windows. */
public class RingtoneManager {
    public static final int TYPE_RINGTONE = 1, TYPE_NOTIFICATION = 2, TYPE_ALARM = 4, TYPE_ALL = 7, ID_COLUMN_INDEX = 0, TITLE_COLUMN_INDEX = 1, URI_COLUMN_INDEX = 2;
    public static final String ACTION_RINGTONE_PICKER = "android.intent.action.RINGTONE_PICKER", EXTRA_RINGTONE_SHOW_DEFAULT = "android.intent.extra.ringtone.SHOW_DEFAULT", EXTRA_RINGTONE_SHOW_SILENT = "android.intent.extra.ringtone.SHOW_SILENT", EXTRA_RINGTONE_INCLUDE_DRM = "android.intent.extra.ringtone.INCLUDE_DRM", EXTRA_RINGTONE_EXISTING_URI = "android.intent.extra.ringtone.EXISTING_URI", EXTRA_RINGTONE_DEFAULT_URI = "android.intent.extra.ringtone.DEFAULT_URI", EXTRA_RINGTONE_TYPE = "android.intent.extra.ringtone.TYPE", EXTRA_RINGTONE_TITLE = "android.intent.extra.ringtone.TITLE", EXTRA_RINGTONE_AUDIO_ATTRIBUTES_FLAGS = "android.intent.extra.ringtone.AUDIO_ATTRIBUTES_FLAGS", EXTRA_RINGTONE_PICKED_URI = "android.intent.extra.ringtone.PICKED_URI";
    private final Context c;
    public RingtoneManager(Context c) { this.c = c; }
    public RingtoneManager(android.app.Activity a) { c = a; }
    public static Uri getDefaultUri(int type) {
        String k = type == TYPE_RINGTONE ? "ringtone" : type == TYPE_ALARM ? "alarm_alert" : "notification_sound";
        return Uri.parse("content://settings/system/" + k);
    }
    public static Uri getActualDefaultRingtoneUri(Context c, int type) { return getDefaultUri(type); }
    public static boolean isDefault(Uri u) { return getDefaultType(u) >= 0; }
    public static int getDefaultType(Uri u) {
        for (int t : new int[] {TYPE_RINGTONE, TYPE_NOTIFICATION, TYPE_ALARM}) if (getDefaultUri(t).equals(u)) return t;
        return -1;
    }
    public static Ringtone getRingtone(Context c, Uri u) { return u == null ? null : new Ringtone(c, u); }
    public Ringtone getRingtone(int i) { return new Ringtone(c, getDefaultUri(TYPE_RINGTONE)); }
    public void setType(int t) {}
    /** Host hook: the Windows sound of a default address, or null. */
    static java.io.File system(Uri u) {
        int t = getDefaultType(u);
        if (t < 0) return null;
        java.io.File d = new java.io.File(String.valueOf(System.getenv("SystemRoot")), "Media");
        for (String n : t == TYPE_RINGTONE ? new String[] {"Ring01.wav", "Windows Ringin.wav"} : t == TYPE_ALARM ? new String[] {"Alarm01.wav"} : new String[] {"Windows Notify System Generic.wav", "Windows Notify.wav", "notify.wav"}) {
            java.io.File f = new java.io.File(d, n);
            if (f.exists()) return f;
        }
        return null;
    }
}
