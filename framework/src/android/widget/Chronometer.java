package android.widget;

import android.content.Context;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.util.AttributeSet;

/** A running clock. */
public class Chronometer extends TextView {
    public interface OnChronometerTickListener { void onChronometerTick(Chronometer c); }
    private long base = SystemClock.elapsedRealtime();
    private boolean started, down;
    private String format;
    private OnChronometerTickListener listener;
    private final Runnable tick = this::tick;
    public Chronometer(Context c) { super(c); show(); }
    public Chronometer(Context c, AttributeSet a) { super(c, a); show(); }
    public Chronometer(Context c, AttributeSet a, int d) { super(c, a, d); show(); }
    private void show() {
        long s = (SystemClock.elapsedRealtime() - base) / 1000;
        if (down) s = -s;
        String t = (s < 0 ? "-" : "") + DateUtils.formatElapsedTime(Math.abs(s));
        setText(format == null ? t : String.format(format, t));
    }
    private void tick() {
        if (!started || !isAttachedToWindow()) return;
        show();
        if (listener != null) listener.onChronometerTick(this);
        postDelayed(tick, 1000);
    }
    public void setBase(long b) { base = b; show(); }
    public long getBase() { return base; }
    public void setFormat(String f) { format = f; show(); }
    public String getFormat() { return format; }
    public void setCountDown(boolean b) { down = b; show(); }
    public boolean isCountDown() { return down; }
    public void setOnChronometerTickListener(OnChronometerTickListener l) { listener = l; }
    public OnChronometerTickListener getOnChronometerTickListener() { return listener; }
    public void start() { started = true; removeCallbacks(tick); tick(); }
    public void stop() { started = false; removeCallbacks(tick); }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (started) start(); }
}
