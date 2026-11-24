package android.view;

import java.util.HashMap;
import java.util.Map;

/** Pointer speed from the samples of the last 100 ms. */
public final class VelocityTracker {
    private static final int MAX = 20;
    private static final class Track {
        final float[] x = new float[MAX], y = new float[MAX];
        final long[] t = new long[MAX];
        int n;
        float vx, vy;
        void add(long time, float a, float b) {
            if (n == MAX) {
                System.arraycopy(x, 1, x, 0, MAX - 1);
                System.arraycopy(y, 1, y, 0, MAX - 1);
                System.arraycopy(t, 1, t, 0, MAX - 1);
                n--;
            }
            x[n] = a;
            y[n] = b;
            t[n++] = time;
        }
    }
    private final Map<Integer, Track> tracks = new HashMap<>();
    private int active;
    private VelocityTracker() {}
    public static VelocityTracker obtain() { return new VelocityTracker(); }
    public void recycle() { clear(); }
    public void clear() { tracks.clear(); }
    public void addMovement(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) clear();
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL || a == MotionEvent.ACTION_POINTER_UP) return;
        for (int i = 0; i < e.getPointerCount(); i++) tracks.computeIfAbsent(e.getPointerId(i), k -> new Track()).add(e.getEventTime(), e.getX(i), e.getY(i));
        active = e.getPointerId(e.getActionIndex());
    }
    public void computeCurrentVelocity(int units) { computeCurrentVelocity(units, Float.MAX_VALUE); }
    public void computeCurrentVelocity(int units, float max) {
        for (Track k : tracks.values()) {
            int last = k.n - 1, first = last;
            while (first > 0 && k.t[last] - k.t[first - 1] <= 100) first--;
            long dt = k.t[last] - k.t[first];
            k.vx = dt == 0 ? 0 : Math.max(-max, Math.min(max, (k.x[last] - k.x[first]) * units / dt));
            k.vy = dt == 0 ? 0 : Math.max(-max, Math.min(max, (k.y[last] - k.y[first]) * units / dt));
        }
    }
    public float getXVelocity() { return getXVelocity(active); }
    public float getYVelocity() { return getYVelocity(active); }
    public float getXVelocity(int id) { Track k = tracks.get(id); return k == null ? 0 : k.vx; }
    public float getYVelocity(int id) { Track k = tracks.get(id); return k == null ? 0 : k.vy; }
}
