package android.view;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;

/** 60 Hz frame callbacks on the main looper. */
public final class Choreographer {
    public interface FrameCallback { void doFrame(long nanos); }
    private static final Choreographer MAIN = new Choreographer();
    private final Handler h = new Handler(Looper.getMainLooper());
    private List<FrameCallback> q = new ArrayList<>();
    private long last;
    public static Choreographer getInstance() { return MAIN; }
    public synchronized void postFrameCallback(FrameCallback c) {
        q.add(c);
        if (q.size() == 1) h.postDelayed(this::run, Math.max(0, last + 16 - SystemClock.uptimeMillis()));
    }
    public synchronized void removeFrameCallback(FrameCallback c) { q.remove(c); }
    private void run() {
        List<FrameCallback> l;
        synchronized (this) { l = q; q = new ArrayList<>(); last = SystemClock.uptimeMillis(); }
        long n = System.nanoTime();
        l.forEach(c -> c.doFrame(n));
    }
}
