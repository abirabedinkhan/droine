package android.app;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.os.IBinder;

public abstract class Service extends ContextWrapper implements android.content.ComponentCallbacks2 {
    public void onConfigurationChanged(android.content.res.Configuration c) {}
    public void onLowMemory() {}
    public void onTrimMemory(int l) {}
    public void onTaskRemoved(Intent i) {}
    public static final int START_STICKY = 1, START_NOT_STICKY = 2, START_REDELIVER_INTENT = 3;
    boolean started;
    int startId;
    public Service() { super(null); }
    @Override protected void attachBaseContext(Context b) { super.attachBaseContext(b); }
    public void onCreate() {}
    public void onStart(Intent i, int id) {}
    public int onStartCommand(Intent i, int flags, int id) { onStart(i, id); return START_STICKY; }
    public abstract IBinder onBind(Intent i);
    public boolean onUnbind(Intent i) { return false; }
    public void onDestroy() {}
    public final void stopSelf() { ContextImpl.stop(getClass().getName()); }
    public final void stopSelf(int id) { if (id == startId) stopSelf(); }
    public final Application getApplication() { return ContextImpl.app; }
    public static final int START_STICKY_COMPATIBILITY = 0, START_CONTINUATION_MASK = 0xf, START_FLAG_REDELIVERY = 1, START_FLAG_RETRY = 2;
    public static final int STOP_FOREGROUND_REMOVE = 1, STOP_FOREGROUND_DETACH = 2, STOP_FOREGROUND_LEGACY = 0;
    private int foregroundType;
    /** There is no status bar to keep the service in; the notification is posted like any other. */
    public final void startForeground(int id, Notification n) { startForeground(id, n, 0); }
    public final void startForeground(int id, Notification n, int type) {
        foregroundType = type;
        NotificationManager m = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (m != null && n != null) m.notify(id, n);
    }
    public final void stopForeground(boolean remove) { stopForeground(remove ? STOP_FOREGROUND_REMOVE : STOP_FOREGROUND_DETACH); }
    public final void stopForeground(int flags) { foregroundType = 0; }
    public final int getForegroundServiceType() { return foregroundType; }
    public void onRebind(Intent i) {}
    public void onTimeout(int startId) {}
    public void onTimeout(int startId, int type) {}
    protected void dump(java.io.FileDescriptor fd, java.io.PrintWriter w, String[] args) {}
}
