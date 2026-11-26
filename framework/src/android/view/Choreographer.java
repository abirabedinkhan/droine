package android.view;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;

/** 60 Hz frame callbacks on the looper of the calling thread. */
public final class Choreographer {
    public interface FrameCallback { void doFrame(long nanos); }
    public static final int CALLBACK_INPUT = 0, CALLBACK_ANIMATION = 1, CALLBACK_INSETS_ANIMATION = 2, CALLBACK_TRAVERSAL = 3, CALLBACK_COMMIT = 4;
    private static final ThreadLocal<Choreographer> INSTANCES = ThreadLocal.withInitial(Choreographer::new);
    private record Entry(Object token, FrameCallback f, Runnable r, long due, int type) {}
    private final Handler h;
    private List<Entry> q = new ArrayList<>();
    private long last, frame;
    private boolean posted;
    private Choreographer() {
        Looper l = Looper.myLooper();
        if (l == null) throw new IllegalStateException("The current thread must have a looper!");
        h = new Handler(l);
    }
    public static Choreographer getInstance() { return INSTANCES.get(); }
    public static Choreographer getMainThreadInstance() { return getInstance(); }
    public static long getFrameDelay() { return 16; }
    public static void setFrameDelay(long d) {}
    public long getFrameIntervalNanos() { return 16_666_667; }
    public long getFrameTimeNanos() { return frame == 0 ? System.nanoTime() : frame; }
    public long getFrameTime() { return frame == 0 ? SystemClock.uptimeMillis() : last; }
    public long getLastFrameTimeNanos() { return getFrameTimeNanos(); }
    public void postFrameCallback(FrameCallback c) { postFrameCallbackDelayed(c, 0); }
    public void postFrameCallbackDelayed(FrameCallback c, long ms) {
        if (c == null) throw new IllegalArgumentException("callback must not be null");
        add(new Entry(c, c, null, SystemClock.uptimeMillis() + ms, CALLBACK_ANIMATION), ms);
    }
    public void postCallback(int type, Runnable r, Object token) { postCallbackDelayed(type, r, token, 0); }
    public void postCallbackDelayed(int type, Runnable r, Object token, long ms) { add(new Entry(token, null, r, SystemClock.uptimeMillis() + ms, type), ms); }
    public synchronized void removeFrameCallback(FrameCallback c) { q.removeIf(e -> e.f == c); }
    public synchronized void removeCallbacks(int type, Runnable r, Object token) { q.removeIf(e -> e.type == type && (r == null || e.r == r) && (token == null || e.token == token)); }
    private synchronized void add(Entry e, long ms) {
        q.add(e);
        if (ms > 0) h.postDelayed(this::schedule, ms);
        else schedule();
    }
    private synchronized void schedule() {
        if (posted) return;
        posted = true;
        h.postDelayed(this::run, Math.max(0, last + 16 - SystemClock.uptimeMillis()));
    }
    /** For view dumps: waiting callbacks and whether a frame is coming. */
    public synchronized String describe() {
        StringBuilder b = new StringBuilder(q.size() + " waiting, posted=" + posted + ", last frame " + (SystemClock.uptimeMillis() - last) + " ms ago:");
        for (Entry e : q) b.append(' ').append((e.f != null ? e.f : e.r).getClass().getName()).append(e.due > SystemClock.uptimeMillis() ? "(+" + (e.due - SystemClock.uptimeMillis()) + ")" : "");
        return b.toString();
    }
    private void run() {
        List<Entry> due = new ArrayList<>();
        synchronized (this) {
            posted = false;
            last = SystemClock.uptimeMillis();
            List<Entry> later = new ArrayList<>();
            for (Entry e : q) (e.due <= last ? due : later).add(e);
            q = later;
        }
        frame = System.nanoTime();
        due.sort((a, b) -> a.type - b.type);
        try {
            for (Entry e : due) if (e.f != null) e.f.doFrame(frame); else e.r.run();
        } finally {
            frame = 0;
        }
    }
}
