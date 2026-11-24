package android.graphics.drawable;

import android.graphics.*;
import java.util.ArrayList;
import java.util.List;

/** Frame animation. */
public class AnimationDrawable extends Drawable implements Runnable, Animatable {
    private final List<Drawable> frames = new ArrayList<>();
    private final List<Integer> ms = new ArrayList<>();
    private int cur;
    private boolean running, once;
    public void addFrame(Drawable d, int t) { frames.add(d); ms.add(t); }
    public int getNumberOfFrames() { return frames.size(); }
    public Drawable getFrame(int i) { return frames.get(i); }
    public int getDuration(int i) { return ms.get(i); }
    public boolean isOneShot() { return once; }
    public void setOneShot(boolean b) { once = b; }
    public void start() { if (!running && frames.size() > 1) { running = true; next(); } }
    public void stop() { running = false; unscheduleSelf(this); }
    public boolean isRunning() { return running; }
    private void next() { scheduleSelf(this, android.os.SystemClock.uptimeMillis() + ms.get(cur)); }
    public void run() {
        if (!running) return;
        if (once && cur == frames.size() - 1) { running = false; return; }
        cur = (cur + 1) % frames.size();
        invalidateSelf();
        next();
    }
    @Override public void draw(Canvas c) { if (!frames.isEmpty()) { Drawable d = frames.get(cur); d.setBounds(getBounds()); d.draw(c); } }
    @Override public int getIntrinsicWidth() { return frames.isEmpty() ? -1 : frames.get(0).getIntrinsicWidth(); }
    @Override public int getIntrinsicHeight() { return frames.isEmpty() ? -1 : frames.get(0).getIntrinsicHeight(); }
    @Override public void setAlpha(int a) { frames.forEach(d -> d.setAlpha(a)); }
    @Override public void setColorFilter(ColorFilter f) {}
}
