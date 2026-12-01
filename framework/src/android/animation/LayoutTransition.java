package android.animation;

import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;

/** Settings of layout animations, kept as apps set them. Droine applies layout changes at once,
 *  without animating them; listeners hear each change start and end. */
public class LayoutTransition {
    public static final int CHANGE_APPEARING = 0, CHANGE_DISAPPEARING = 1, APPEARING = 2, DISAPPEARING = 3, CHANGING = 4;
    private int enabled = 1 << CHANGE_APPEARING | 1 << CHANGE_DISAPPEARING | 1 << APPEARING | 1 << DISAPPEARING;
    private final long[] duration = {300, 300, 300, 300, 300}, delay = {0, 300, 300, 0, 0}, stagger = {0, 0, 0, 0, 0};
    private final TimeInterpolator[] interpolators = new TimeInterpolator[5];
    private final Animator[] animators = new Animator[5];
    private boolean parentHierarchy = true;
    private List<TransitionListener> listeners;

    public interface TransitionListener {
        void startTransition(LayoutTransition t, ViewGroup container, View view, int type);
        void endTransition(LayoutTransition t, ViewGroup container, View view, int type);
    }

    public LayoutTransition() {}
    public void setDuration(long d) { java.util.Arrays.fill(duration, d); }
    public void enableTransitionType(int t) { enabled |= 1 << t; }
    public void disableTransitionType(int t) { enabled &= ~(1 << t); }
    public boolean isTransitionTypeEnabled(int t) { return (enabled & 1 << t) != 0; }
    public void setStartDelay(int t, long d) { delay[t] = d; }
    public long getStartDelay(int t) { return delay[t]; }
    public void setDuration(int t, long d) { duration[t] = d; }
    public long getDuration(int t) { return duration[t]; }
    public void setStagger(int t, long d) { stagger[t] = d; }
    public long getStagger(int t) { return stagger[t]; }
    public void setInterpolator(int t, TimeInterpolator i) { interpolators[t] = i; }
    public TimeInterpolator getInterpolator(int t) { return interpolators[t]; }
    public void setAnimator(int t, Animator a) { animators[t] = a; }
    public Animator getAnimator(int t) { return animators[t]; }
    public void setAnimateParentHierarchy(boolean b) { parentHierarchy = b; }
    public void startChangingAnimations() {}
    public void endChangingAnimations() {}
    public boolean isChangingLayout() { return false; }
    public boolean isRunning() { return false; }
    public void cancel() {}
    public void cancel(int t) {}
    public void layoutChange(ViewGroup g) {}
    public void addChild(ViewGroup g, View v) { notify(g, v, APPEARING); }
    public void showChild(ViewGroup g, View v) { notify(g, v, APPEARING); }
    public void showChild(ViewGroup g, View v, int old) { notify(g, v, APPEARING); }
    public void removeChild(ViewGroup g, View v) { notify(g, v, DISAPPEARING); }
    public void hideChild(ViewGroup g, View v) { notify(g, v, DISAPPEARING); }
    public void hideChild(ViewGroup g, View v, int now) { notify(g, v, DISAPPEARING); }
    public void addTransitionListener(TransitionListener l) { if (listeners == null) listeners = new ArrayList<>(); listeners.add(l); }
    public void removeTransitionListener(TransitionListener l) { if (listeners != null) listeners.remove(l); }
    public List<TransitionListener> getTransitionListeners() { return listeners; }
    private void notify(ViewGroup g, View v, int type) {
        if (listeners == null || !isTransitionTypeEnabled(type)) return;
        for (TransitionListener l : new ArrayList<>(listeners)) l.startTransition(this, g, v, type);
        for (TransitionListener l : new ArrayList<>(listeners)) l.endTransition(this, g, v, type);
    }
}
