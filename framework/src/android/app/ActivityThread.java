package android.app;

import android.os.Handler;
import android.os.Looper;

/** The few hidden entry points libraries use to find the application. */
public final class ActivityThread {
    private static final ActivityThread I = new ActivityThread();
    private final Handler mH = new Handler(Looper.getMainLooper());
    private Application mInitialApplication;
    public static ActivityThread currentActivityThread() { return I; }
    public static Application currentApplication() { return ContextImpl.app; }
    public static String currentPackageName() { return System.getProperty("droine.package"); }
    public static String currentProcessName() { return System.getProperty("droine.package"); }
    public Application getApplication() { return ContextImpl.app; }
    /** The system's own context; native code reaches the package manager through it. */
    public ContextImpl getSystemContext() { return SYSTEM; }
    private static final ContextImpl SYSTEM = new ContextImpl();
    public String getProcessName() { return currentProcessName(); }
    public Handler getHandler() { return mH; }
}
