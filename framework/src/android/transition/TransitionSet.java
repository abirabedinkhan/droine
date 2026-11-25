package android.transition;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

public class TransitionSet extends Transition {
    public static final int ORDERING_TOGETHER = 0, ORDERING_SEQUENTIAL = 1;
    private final List<Transition> kids = new ArrayList<>();
    private int order;
    public TransitionSet() {}
    public TransitionSet(Context c, AttributeSet a) {}
    public TransitionSet setOrdering(int o) { order = o; return this; }
    public int getOrdering() { return order; }
    public TransitionSet addTransition(Transition t) { if (t != null) { kids.add(t); if (getDuration() >= 0) t.setDuration(getDuration()); } return this; }
    public TransitionSet removeTransition(Transition t) { kids.remove(t); return this; }
    public int getTransitionCount() { return kids.size(); }
    public Transition getTransitionAt(int i) { return i < 0 || i >= kids.size() ? null : kids.get(i); }
    @Override public TransitionSet setDuration(long d) { super.setDuration(d); if (d >= 0) kids.forEach(t -> t.setDuration(d)); return this; }
    @Override public TransitionSet setStartDelay(long d) { super.setStartDelay(d); return this; }
    @Override public TransitionSet setInterpolator(TimeInterpolator i) { super.setInterpolator(i); kids.forEach(t -> t.setInterpolator(i)); return this; }
    @Override public TransitionSet addTarget(int id) { super.addTarget(id); return this; }
    @Override public TransitionSet addTarget(View v) { super.addTarget(v); return this; }
    @Override public TransitionSet removeTarget(int id) { super.removeTarget(id); return this; }
    @Override public TransitionSet removeTarget(View v) { super.removeTarget(v); return this; }
    @Override public TransitionSet addListener(TransitionListener l) { super.addListener(l); return this; }
    @Override public TransitionSet removeListener(TransitionListener l) { super.removeListener(l); return this; }
    @Override public void captureStartValues(TransitionValues v) {}
    @Override public void captureEndValues(TransitionValues v) {}
    @Override public TransitionSet clone() { return (TransitionSet) super.clone(); }
    @Override long span() {
        long n = 0;
        for (Transition t : kids) n = order == ORDERING_TOGETHER ? Math.max(n, t.span()) : n + t.span();
        return kids.isEmpty() ? super.span() : n;
    }
    @Override void started() { super.started(); kids.forEach(Transition::started); }
    @Override void ended() { kids.forEach(Transition::ended); super.ended(); }
}
