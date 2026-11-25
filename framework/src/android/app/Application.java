package android.app;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Configuration;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.List;

public class Application extends ContextWrapper implements android.content.ComponentCallbacks2 {
    public interface ActivityLifecycleCallbacks {
        void onActivityCreated(Activity a, Bundle b);
        void onActivityStarted(Activity a);
        void onActivityResumed(Activity a);
        void onActivityPaused(Activity a);
        void onActivityStopped(Activity a);
        void onActivitySaveInstanceState(Activity a, Bundle b);
        void onActivityDestroyed(Activity a);
        default void onActivityPreCreated(Activity a, Bundle b) {}
        default void onActivityPostCreated(Activity a, Bundle b) {}
        default void onActivityPreStarted(Activity a) {}
        default void onActivityPostStarted(Activity a) {}
        default void onActivityPreResumed(Activity a) {}
        default void onActivityPostResumed(Activity a) {}
        default void onActivityPrePaused(Activity a) {}
        default void onActivityPostPaused(Activity a) {}
        default void onActivityPreStopped(Activity a) {}
        default void onActivityPostStopped(Activity a) {}
        default void onActivityPreSaveInstanceState(Activity a, Bundle b) {}
        default void onActivityPostSaveInstanceState(Activity a, Bundle b) {}
        default void onActivityPreDestroyed(Activity a) {}
        default void onActivityPostDestroyed(Activity a) {}
        default void onActivityConfigurationChanged(Activity a) {}
    }
    final List<ActivityLifecycleCallbacks> callbacks = new ArrayList<>();
    public Application() { super(null); }
    final void attach(Context c) { attachBaseContext(c); }
    public void onCreate() {}
    public void onTerminate() {}
    public void onLowMemory() {}
    public void onTrimMemory(int l) {}
    public void onConfigurationChanged(Configuration c) {}
    public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks c) { callbacks.add(c); }
    public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks c) { callbacks.remove(c); }
    public static String getProcessName() { return System.getProperty("droine.package"); }
}
