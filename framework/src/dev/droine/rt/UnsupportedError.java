package dev.droine.rt;

/** Thrown when an app reaches something Droine does not implement. */
public class UnsupportedError extends UnsupportedOperationException {
    public UnsupportedError(String api, String reason) {
        super("Unsupported: " + api + ": " + reason + " (see docs/COMPATIBILITY.md)");
    }

    private static final java.util.Set<String> NOTED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Called by generated manager methods that answer with nothing. Logged once each. */
    public static void note(String api) {
        if (NOTED.add(api)) android.util.Log.w("droine", "Unsupported: " + api + ": answered with an empty result");
    }

    /** Called by generated stubs. */
    public static UnsupportedError stub(String api) {
        UnsupportedError e = new UnsupportedError(api, "not implemented");
        android.util.Log.e("droine", e.getMessage());
        return e;
    }

    /** Called by method bodies the translator had to reject. */
    public static Error untranslated(String what) {
        return new InternalError("Unsupported: not translated: " + what);
    }
}
