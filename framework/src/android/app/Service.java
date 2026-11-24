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
}
