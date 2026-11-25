package android.view;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Animates several properties of a view together. */
public class ViewPropertyAnimator {
    private record Step(float from, float to, BiConsumer<View, Float> set) {}
    private final View v;
    private Map<String, Step> steps = new LinkedHashMap<>();
    private ValueAnimator running;
    private Map<String, Step> current = Map.of();
    private long duration = -1, delay;
    private TimeInterpolator interp;
    private boolean interpSet;
    private Animator.AnimatorListener listener;
    private ValueAnimator.AnimatorUpdateListener update;
    private Runnable before, after;
    private final Runnable go = this::start;
    ViewPropertyAnimator(View v) { this.v = v; }
    private ViewPropertyAnimator to(String k, Function<View, Float> get, BiConsumer<View, Float> set, float x, boolean by) {
        float from = get.apply(v);
        // A property is animated by one animation at a time.
        if (current.containsKey(k)) { current.remove(k); if (current.isEmpty() && running != null) running.cancel(); }
        steps.put(k, new Step(from, by ? from + x : x, set));
        v.removeCallbacks(go);
        v.post(go);
        return this;
    }
    public ViewPropertyAnimator alpha(float x) { return to("alpha", View::getAlpha, View::setAlpha, x, false); }
    public ViewPropertyAnimator alphaBy(float x) { return to("alpha", View::getAlpha, View::setAlpha, x, true); }
    public ViewPropertyAnimator translationX(float x) { return to("tx", View::getTranslationX, View::setTranslationX, x, false); }
    public ViewPropertyAnimator translationXBy(float x) { return to("tx", View::getTranslationX, View::setTranslationX, x, true); }
    public ViewPropertyAnimator translationY(float x) { return to("ty", View::getTranslationY, View::setTranslationY, x, false); }
    public ViewPropertyAnimator translationYBy(float x) { return to("ty", View::getTranslationY, View::setTranslationY, x, true); }
    public ViewPropertyAnimator translationZ(float x) { return this; }
    public ViewPropertyAnimator translationZBy(float x) { return this; }
    public ViewPropertyAnimator z(float x) { return this; }
    public ViewPropertyAnimator zBy(float x) { return this; }
    public ViewPropertyAnimator x(float x) { return to("tx", View::getX, View::setX, x, false); }
    public ViewPropertyAnimator xBy(float x) { return to("tx", View::getX, View::setX, x, true); }
    public ViewPropertyAnimator y(float x) { return to("ty", View::getY, View::setY, x, false); }
    public ViewPropertyAnimator yBy(float x) { return to("ty", View::getY, View::setY, x, true); }
    public ViewPropertyAnimator scaleX(float x) { return to("sx", View::getScaleX, View::setScaleX, x, false); }
    public ViewPropertyAnimator scaleXBy(float x) { return to("sx", View::getScaleX, View::setScaleX, x, true); }
    public ViewPropertyAnimator scaleY(float x) { return to("sy", View::getScaleY, View::setScaleY, x, false); }
    public ViewPropertyAnimator scaleYBy(float x) { return to("sy", View::getScaleY, View::setScaleY, x, true); }
    public ViewPropertyAnimator rotation(float x) { return to("rot", View::getRotation, View::setRotation, x, false); }
    public ViewPropertyAnimator rotationBy(float x) { return to("rot", View::getRotation, View::setRotation, x, true); }
    public ViewPropertyAnimator rotationX(float x) { return this; }
    public ViewPropertyAnimator rotationXBy(float x) { return this; }
    public ViewPropertyAnimator rotationY(float x) { return this; }
    public ViewPropertyAnimator rotationYBy(float x) { return this; }
    public ViewPropertyAnimator withLayer() { return this; }
    public ViewPropertyAnimator setDuration(long d) { if (d < 0) throw new IllegalArgumentException("Animators cannot have negative duration: " + d); duration = d; return this; }
    public long getDuration() { return duration < 0 ? 300 : duration; }
    public ViewPropertyAnimator setStartDelay(long d) { delay = d; return this; }
    public long getStartDelay() { return delay; }
    public ViewPropertyAnimator setInterpolator(TimeInterpolator i) { interp = i; interpSet = true; return this; }
    public TimeInterpolator getInterpolator() { return interp; }
    public ViewPropertyAnimator setListener(Animator.AnimatorListener l) { listener = l; return this; }
    public ViewPropertyAnimator setUpdateListener(ValueAnimator.AnimatorUpdateListener l) { update = l; return this; }
    public ViewPropertyAnimator withStartAction(Runnable r) { before = r; return this; }
    public ViewPropertyAnimator withEndAction(Runnable r) { after = r; return this; }
    public void cancel() {
        v.removeCallbacks(go);
        steps.clear();
        if (running != null) running.cancel();
    }
    public void start() {
        v.removeCallbacks(go);
        if (steps.isEmpty()) return;
        Map<String, Step> s = steps;
        steps = new LinkedHashMap<>();
        Runnable first = before, last = after;
        Animator.AnimatorListener l = listener;
        ValueAnimator.AnimatorUpdateListener u = update;
        before = after = null;
        ValueAnimator a = ValueAnimator.ofFloat(0, 1);
        if (duration >= 0) a.setDuration(duration);
        a.setStartDelay(delay);
        if (interpSet) a.setInterpolator(interp);
        a.addUpdateListener(x -> {
            float f = x.getAnimatedFraction();
            for (Step p : s.values().toArray(new Step[0])) p.set.accept(v, p.from + (p.to - p.from) * f);
            if (u != null) u.onAnimationUpdate(x);
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;
            @Override public void onAnimationStart(Animator x) { if (first != null) first.run(); if (l != null) l.onAnimationStart(x); }
            @Override public void onAnimationCancel(Animator x) { cancelled = true; if (l != null) l.onAnimationCancel(x); }
            @Override public void onAnimationRepeat(Animator x) { if (l != null) l.onAnimationRepeat(x); }
            @Override public void onAnimationEnd(Animator x) {
                if (running == x) { running = null; current = Map.of(); }
                if (l != null) l.onAnimationEnd(x);
                if (last != null && !cancelled) last.run();
            }
        });
        running = a;
        current = s;
        a.start();
    }
}
