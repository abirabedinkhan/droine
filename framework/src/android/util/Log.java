package android.util;

import dev.droine.host.Native;
import java.io.PrintWriter;
import java.io.StringWriter;

public final class Log {
    public static final int VERBOSE = 2, DEBUG = 3, INFO = 4, WARN = 5, ERROR = 6, ASSERT = 7;
    private Log() {}
    public static int println(int p, String tag, String msg) { Native.log(p, String.valueOf(tag), String.valueOf(msg)); return 0; }
    public static int v(String t, String m) { return println(VERBOSE, t, m); }
    public static int d(String t, String m) { return println(DEBUG, t, m); }
    public static int i(String t, String m) { return println(INFO, t, m); }
    public static int w(String t, String m) { return println(WARN, t, m); }
    public static int e(String t, String m) { return println(ERROR, t, m); }
    public static int wtf(String t, String m) { return println(ASSERT, t, m); }
    public static int v(String t, String m, Throwable e) { return v(t, m + "\n" + getStackTraceString(e)); }
    public static int d(String t, String m, Throwable e) { return d(t, m + "\n" + getStackTraceString(e)); }
    public static int i(String t, String m, Throwable e) { return i(t, m + "\n" + getStackTraceString(e)); }
    public static int w(String t, String m, Throwable e) { return w(t, m + "\n" + getStackTraceString(e)); }
    public static int w(String t, Throwable e) { return w(t, getStackTraceString(e)); }
    public static int e(String t, String m, Throwable e) { return e(t, m + "\n" + getStackTraceString(e)); }
    public static int wtf(String t, String m, Throwable e) { return wtf(t, m + "\n" + getStackTraceString(e)); }
    public static boolean isLoggable(String t, int level) { return level >= INFO; }
    public static String getStackTraceString(Throwable e) {
        if (e == null) return "";
        StringWriter w = new StringWriter();
        e.printStackTrace(new PrintWriter(w));
        return w.toString();
    }
}
