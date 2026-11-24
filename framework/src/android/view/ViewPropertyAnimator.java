package android.view;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class ViewPropertyAnimator {
    private final View v;
    private final ValueAnimator a = ValueAnimator.ofFloat(0, 1);
    private final List<Consumer<Float>> steps = new ArrayList<>();
    private Runnable end;
    ViewPropertyAnimator(View v) {
        this.v = v;
        v.post(() -> {
            a.addUpdateListener(x -> steps.forEach(s -> s.accept(x.getAnimatedFraction())));
            a.onEnd(() -> { if (end != null) end.run(); });
            a.start();
        });
    }
    private ViewPropertyAnimator to(float from, float to, Consumer<Float> set) { steps.add(f -> set.accept(from + (to - from) * f)); return this; }
    public ViewPropertyAnimator alpha(float x) { return to(v.getAlpha(), x, v::setAlpha); }
    public ViewPropertyAnimator translationX(float x) { return to(v.getTranslationX(), x, v::setTranslationX); }
    public ViewPropertyAnimator translationY(float x) { return to(v.getTranslationY(), x, v::setTranslationY); }
    public ViewPropertyAnimator scaleX(float x) { return to(v.getScaleX(), x, v::setScaleX); }
    public ViewPropertyAnimator scaleY(float x) { return to(v.getScaleY(), x, v::setScaleY); }
    public ViewPropertyAnimator rotation(float x) { return to(v.getRotation(), x, v::setRotation); }
    public ViewPropertyAnimator setDuration(long d) { a.setDuration(d); return this; }
    public ViewPropertyAnimator setStartDelay(long d) { a.setStartDelay(d); return this; }
    public ViewPropertyAnimator setInterpolator(TimeInterpolator i) { a.setInterpolator(i); return this; }
    public ViewPropertyAnimator withEndAction(Runnable r) { end = r; return this; }
    public void start() {}
    public void cancel() { a.cancel(); }
}
