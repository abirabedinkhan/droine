package android.app;

import android.os.Handler;

/** In-process listeners only; PendingIntent alarms are dropped with a log line. */
public class AlarmManager {
    public static final int RTC_WAKEUP = 0, RTC = 1, ELAPSED_REALTIME_WAKEUP = 2, ELAPSED_REALTIME = 3;
    public static final long INTERVAL_DAY = 86400000L, INTERVAL_HOUR = 3600000L, INTERVAL_FIFTEEN_MINUTES = 900000L, INTERVAL_HALF_DAY = 43200000L, INTERVAL_HALF_HOUR = 1800000L;
    public interface OnAlarmListener { void onAlarm(); }
    public static final class AlarmClockInfo { public AlarmClockInfo(long t, PendingIntent p) {} }
    private static void drop() { android.util.Log.w("droine", "alarm with PendingIntent dropped: not implemented"); }
    public void set(int t, long at, PendingIntent p) { drop(); }
    public void setExact(int t, long at, PendingIntent p) { drop(); }
    public void setWindow(int t, long at, long w, PendingIntent p) { drop(); }
    public void setRepeating(int t, long at, long i, PendingIntent p) { drop(); }
    public void setInexactRepeating(int t, long at, long i, PendingIntent p) { drop(); }
    public void setAndAllowWhileIdle(int t, long at, PendingIntent p) { drop(); }
    public void setExactAndAllowWhileIdle(int t, long at, PendingIntent p) { drop(); }
    public void set(int t, long at, String tag, OnAlarmListener l, Handler h) {
        long now = t >= 2 ? android.os.SystemClock.elapsedRealtime() : System.currentTimeMillis();
        (h == null ? new Handler(android.os.Looper.getMainLooper()) : h).postDelayed(l::onAlarm, at - now);
    }
    public void cancel(PendingIntent p) {}
    public void cancel(OnAlarmListener l) {}
    public boolean canScheduleExactAlarms() { return false; }
}
