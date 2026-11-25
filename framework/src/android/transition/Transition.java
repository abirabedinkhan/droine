package android.transition;

import android.animation.Animator;
import android.animation.TimeInterpolator;
import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;

/** Settings of a scene change. Droine fades new content in; custom animators do not run. */
public abstract class Transition implements Cloneable {
    public interface TransitionListener {
        void onTransitionStart(Transition t);
        void onTransitionEnd(Transition t);
        void onTransitionCancel(Transition t);
        void onTransitionPause(Transition t);
        void onTransitionResume(Transition t);
    }
    private long duration = -1, delay = -1;
    private TimeInterpolator interp;
    private ArrayList<TransitionListener> listeners = new ArrayList<>();
    private final List<Integer> ids = new ArrayList<>();
    private final List<View> views = new ArrayList<>();
    public Transition() {}
    public Transition(Context c, AttributeSet a) {}
    public Transition setDuration(long d) { duration = d; return this; }
    public long getDuration() { return duration; }
    public Transition setStartDelay(long d) { delay = d; return this; }
    public long getStartDelay() { return delay; }
    public Transition setInterpolator(TimeInterpolator i) { interp = i; return this; }
    public TimeInterpolator getInterpolator() { return interp; }
    public Transition addTarget(int id) { ids.add(id); return this; }
    public Transition addTarget(View v) { views.add(v); return this; }
    public Transition removeTarget(int id) { ids.remove((Integer) id); return this; }
    public Transition removeTarget(View v) { views.remove(v); return this; }
    public List<Integer> getTargetIds() { return ids; }
    public List<View> getTargets() { return views; }
    public Transition addListener(TransitionListener l) { listeners.add(l); return this; }
    public Transition removeListener(TransitionListener l) { listeners.remove(l); return this; }
    public String[] getTransitionProperties() { return null; }
    public Animator createAnimator(ViewGroup r, TransitionValues a, TransitionValues b) { return null; }
    public abstract void captureStartValues(TransitionValues v);
    public abstract void captureEndValues(TransitionValues v);
    public String getName() { return getClass().getName(); }
    @Override public Transition clone() {
        try {
            Transition t = (Transition) super.clone();
            t.listeners = new ArrayList<>(listeners);
            return t;
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }
    /** Time the whole change takes. */
    long span() { return Math.max(0, delay) + (duration < 0 ? 300 : duration); }
    void started() { for (TransitionListener l : new ArrayList<>(listeners)) l.onTransitionStart(this); }
    void ended() { for (TransitionListener l : new ArrayList<>(listeners)) l.onTransitionEnd(this); }
}
