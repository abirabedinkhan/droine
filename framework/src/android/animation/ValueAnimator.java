package android.animation;

import android.os.SystemClock;
import android.view.Choreographer;
import java.util.ArrayList;
import java.util.List;

public class ValueAnimator extends Animator {
    public interface AnimatorUpdateListener { void onAnimationUpdate(ValueAnimator a); }
    public static final int INFINITE = -1, RESTART = 1, REVERSE = 2;
    private float[] f = {};
    private int[] ints;
    private boolean argb;
    private long dur = 300, delay, t0;
    private int repeat, mode = RESTART, lap;
    private boolean running, rev;
    private float frac;
    private TimeInterpolator interp = x -> (float) (Math.cos((x + 1) * Math.PI) / 2 + .5);
    private final List<AnimatorUpdateListener> updates = new ArrayList<>();
    private Runnable end;
    public static ValueAnimator ofFloat(float... v) { ValueAnimator a = new ValueAnimator(); a.setFloatValues(v); return a; }
    public static ValueAnimator ofInt(int... v) { ValueAnimator a = new ValueAnimator(); a.setIntValues(v); return a; }
    public static ValueAnimator ofArgb(int... v) { ValueAnimator a = ofInt(v); a.argb = true; return a; }
    public void setFloatValues(float... v) { f = v.length == 1 ? new float[] {0, v[0]} : v; ints = null; }
    public void setIntValues(int... v) { ints = v.length == 1 ? new int[] {0, v[0]} : v; }
    public ValueAnimator setDuration(long d) { dur = d; return this; }
    public long getDuration() { return dur; }
    public void setStartDelay(long d) { delay = d; }
    public void setRepeatCount(int n) { repeat = n; }
    public void setRepeatMode(int m) { mode = m; }
    public void setInterpolator(TimeInterpolator i) { interp = i == null ? x -> x : i; }
    public void addUpdateListener(AnimatorUpdateListener l) { updates.add(l); }
    public void removeAllUpdateListeners() { updates.clear(); }
    public void onEnd(Runnable r) { end = r; }
    public float getAnimatedFraction() { return frac; }
    public boolean isRunning() { return running; }
    public boolean isStarted() { return running; }
    protected float floatAt(float x) {
        int n = f.length - 1;
        int i = Math.max(0, Math.min(n - 1, (int) (x * n)));
        return f[i] + (f[i + 1] - f[i]) * (x * n - i);
    }
    public Object getAnimatedValue() {
        if (objects != null) return objectAt(frac);
        if (ints == null) return floatAt(frac);
        int n = ints.length - 1, i = Math.max(0, Math.min(n - 1, (int) (frac * n))), p = ints[i], q = ints[i + 1];
        float k = frac * n - i;
        if (!argb) return Math.round(p + (q - p) * k);
        int c = 0;
        for (int s = 0; s < 32; s += 8) { int u = p >>> s & 255, v = q >>> s & 255; c |= Math.round(u + (v - u) * k) << s; }
        return c;
    }
    protected void apply() {}
    public void start() { rev = false; run(); }
    public void reverse() { rev = true; run(); }
    private void run() {
        lap = 0;
        t0 = SystemClock.uptimeMillis() + delay;
        for (AnimatorListener l : new ArrayList<>(listeners)) l.onAnimationStart(this);
        if (!running) { running = true; Choreographer.getInstance().postFrameCallback(this::tick); }
    }
    private void set(float x) {
        boolean back = rev ^ (mode == REVERSE && lap % 2 == 1);
        frac = interp.getInterpolation(back ? 1 - x : x);
        apply();
        for (AnimatorUpdateListener l : new ArrayList<>(updates)) l.onAnimationUpdate(this);
    }
    private void tick(long now) {
        if (!running) return;
        long t = SystemClock.uptimeMillis() - t0;
        if (t >= 0) {
            float x = dur == 0 ? 1 : t / (float) dur;
            if (x >= 1 && (repeat == INFINITE || lap < repeat)) { lap++; t0 += dur; x = Math.min(1, x - 1); for (AnimatorListener l : new ArrayList<>(listeners)) l.onAnimationRepeat(this); }
            set(Math.min(1, x));
            if (x >= 1) { finish(); return; }
        }
        Choreographer.getInstance().postFrameCallback(this::tick);
    }
    private void finish() {
        running = false;
        for (AnimatorListener l : new ArrayList<>(listeners)) l.onAnimationEnd(this);
        if (end != null) end.run();
    }
    public void cancel() { if (running) { for (AnimatorListener l : new ArrayList<>(listeners)) l.onAnimationCancel(this); finish(); } }
    public void end() { if (running) { set(1); finish(); } }
    private TypeEvaluator eval;
    public static ValueAnimator ofObject(TypeEvaluator e, Object... v) { ValueAnimator a = ofFloat(0, 1); a.eval = e; a.objects = v; return a; }
    public static ValueAnimator ofPropertyValuesHolder(PropertyValuesHolder... v) { return ofFloat(0, 1); }
    Object[] objects;
    public void setEvaluator(TypeEvaluator e) { eval = e; }
    public void setObjectValues(Object... v) { objects = v; }
    @SuppressWarnings("unchecked") Object objectAt(float x) { if (objects == null || eval == null) return null; int n = objects.length - 1, i = Math.max(0, Math.min(n - 1, (int) (x * n))); return n == 0 ? objects[0] : eval.evaluate(x * n - i, objects[i], objects[i + 1]); }
    public static boolean areAnimatorsEnabled() { return true; }
    public long getCurrentPlayTime() { return running ? Math.max(0, SystemClock.uptimeMillis() - t0) : 0; }
    public TimeInterpolator getInterpolator() { return interp; }
    public int getRepeatCount() { return repeat; }
    public int getRepeatMode() { return mode; }
    public long getStartDelay() { return delay; }
    public Object getAnimatedValue(String n) { return getAnimatedValue(); }
    public void setCurrentFraction(float f) { set(f); }
}
