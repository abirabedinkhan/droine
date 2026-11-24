package dalvik.system;

/** Leak reports are disabled. */
public final class CloseGuard {
    private static final CloseGuard I = new CloseGuard();
    public static CloseGuard get() { return I; }
    public static void setEnabled(boolean b) {}
    public static boolean isEnabled() { return false; }
    public void open(String s) {}
    public void openWithCallSite(String a, String b) {}
    public void close() {}
    public void warnIfOpen() {}
}
