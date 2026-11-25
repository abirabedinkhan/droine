package dev.droine.rt;

/** Log lines of watched classes, for debugging on the user's own PC. Numbers, addresses and long tokens are masked. */
public final class Trace {
    private Trace() {}
    public static void log(String s) {
        if (s == null || s.isEmpty()) return;
        if (s.length() > 600) s = s.substring(0, 600);
        s = s.replaceAll("[0-9]{2,}", "#").replaceAll("[A-Za-z0-9_+/=-]{28,}", "<token>").replaceAll("[A-Za-z0-9_.]+@[A-Za-z0-9_.]+", "<email>");
        android.util.Log.d("trace", s);
    }
}
