package android.webkit;

public final class CookieSyncManager {
    private static final CookieSyncManager I = new CookieSyncManager();
    public static CookieSyncManager createInstance(android.content.Context c) { return I; }
    public static CookieSyncManager getInstance() { return I; }
    public void sync() {}
    public void startSync() {}
    public void stopSync() {}
}
