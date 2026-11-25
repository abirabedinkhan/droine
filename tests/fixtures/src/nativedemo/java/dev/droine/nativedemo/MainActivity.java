package dev.droine.nativedemo;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Arrays;

public class MainActivity extends Activity {
    static { System.loadLibrary("nativedemo"); }
    float f = 1.5f;
    static double sd = 2.25;
    static native int add(int a, int b);
    native double many(float a, double b, long c, int d, boolean e, byte g, short h, char i, int j, int k, int l, float m, double n, float o, float p, float q, float r, float s, double t, String u);
    static native String hello(String who);
    static native int[] doubled(int[] v);
    native String callbacks(String prefix);
    static native void fail(String msg);
    static native String registered(int x);
    static native void missing();
    static native void background(Runnable r);
    static synchronized native long sync(long v);
    static native int notThere();

    int sum(int a, long b, double c, float d, boolean e, char g, String s) { return (int) (a + b + c + d + (e ? 1 : 0) + g + s.length()); }
    static double half(double d) { return d / 2; }
    float quarter(float v) { return v / 4; }

    private final StringBuilder out = new StringBuilder();
    private void show(String k, Object v) { String l = k + "=" + v; Log.i("native", l); out.append(l).append('\n'); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        show("add", add(40, 2));
        show("many", many(1, 2, 3, 4, true, (byte) -5, (short) 6, 'a', 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, "four"));
        show("hello", hello("Windows é漢"));
        show("doubled", Arrays.toString(doubled(new int[] {1, -2, 30})));
        show("callbacks", callbacks("pre"));
        show("fields", f + " " + sd);
        try { fail("boom"); show("fail", "no exception"); } catch (IllegalStateException e) { show("fail", e.getMessage()); }
        show("registered", registered(6));
        try { missing(); show("missing", "no error"); } catch (UnsupportedOperationException e) { show("missing", e.getMessage()); }
        try { notThere(); show("notThere", "no error"); } catch (UnsatisfiedLinkError e) { show("notThere", "UnsatisfiedLinkError"); }
        try { System.loadLibrary("nope"); } catch (UnsatisfiedLinkError e) { show("nope", e.getMessage()); }
        show("sync", sync(1L << 40));
        background(() -> Log.i("native", "thread=" + (Thread.currentThread() != getMainLooper().getThread())));
        TextView t = new TextView(this);
        t.setTextSize(15);
        t.setPadding(24, 24, 24, 24);
        t.setText(out);
        ScrollView s = new ScrollView(this);
        s.addView(t);
        setContentView(s);
    }
}
