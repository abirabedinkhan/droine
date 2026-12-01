package android.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;

/** Holds an intent for this app. */
public final class PendingIntent implements Parcelable {
    public static final int FLAG_ONE_SHOT = 1 << 30, FLAG_NO_CREATE = 1 << 29, FLAG_CANCEL_CURRENT = 1 << 28, FLAG_UPDATE_CURRENT = 1 << 27, FLAG_IMMUTABLE = 1 << 26, FLAG_MUTABLE = 1 << 25;
    public static class CanceledException extends android.util.AndroidException { public CanceledException() {} public CanceledException(String m) { super(m); } }
    public interface OnFinished { void onSendFinished(PendingIntent p, Intent i, int c, String d, Bundle b); }
    private final Context ctx;
    private final Intent intent;
    private final int kind;
    private PendingIntent(Context c, Intent i, int k) { ctx = c.getApplicationContext() == null ? c : c.getApplicationContext(); intent = i == null ? new Intent() : new Intent(i); kind = k; }
    private static PendingIntent make(Context c, Intent i, int k, int f) { return (f & FLAG_NO_CREATE) != 0 ? null : new PendingIntent(c, i, k); }
    public static PendingIntent getActivity(Context c, int r, Intent i, int f) { return make(c, i, 0, f); }
    public static PendingIntent getActivity(Context c, int r, Intent i, int f, Bundle b) { return make(c, i, 0, f); }
    public static PendingIntent getActivities(Context c, int r, Intent[] i, int f) { return make(c, i[i.length - 1], 0, f); }
    public static PendingIntent getBroadcast(Context c, int r, Intent i, int f) { return make(c, i, 1, f); }
    public static PendingIntent getService(Context c, int r, Intent i, int f) { return make(c, i, 2, f); }
    public static PendingIntent getForegroundService(Context c, int r, Intent i, int f) { return make(c, i, 2, f); }
    public void send() throws CanceledException { if (kind == 0) ctx.startActivity(intent); else if (kind == 1) ctx.sendBroadcast(intent); else ctx.startService(intent); }
    public void send(int c) throws CanceledException { send(); }
    public void send(Context c, int code, Intent i) throws CanceledException { send(); }
    public void cancel() {}
    public boolean isActivity() { return kind == 0; }
    public boolean isBroadcast() { return kind == 1; }
    public boolean isService() { return kind == 2; }
    public boolean isForegroundService() { return kind == 2; }
    public boolean isImmutable() { return true; }
    public String getCreatorPackage() { return ctx.getPackageName(); }
    public int getCreatorUid() { return android.os.Process.myUid(); }
    public android.os.UserHandle getCreatorUserHandle() { return android.os.Process.myUserHandle(); }
    public String getTargetPackage() { return ctx.getPackageName(); }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) { throw new dev.droine.rt.UnsupportedError("PendingIntent.writeToParcel", "no other process can use it"); }
}
