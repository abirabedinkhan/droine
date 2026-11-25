package android.view;

import java.util.ArrayList;
import java.util.List;

/** Global layout and pre-draw listeners, fired after each layout of the view. */
public final class ViewTreeObserver {
    public interface OnGlobalLayoutListener { void onGlobalLayout(); }
    public interface OnPreDrawListener { boolean onPreDraw(); }
    final List<OnGlobalLayoutListener> layout = new ArrayList<>();
    final List<OnPreDrawListener> pre = new ArrayList<>();
    public void addOnGlobalLayoutListener(OnGlobalLayoutListener l) { layout.add(l); }
    public void removeGlobalOnLayoutListener(OnGlobalLayoutListener l) { removeOnGlobalLayoutListener(l); }
    public void removeOnGlobalLayoutListener(OnGlobalLayoutListener l) { layout.remove(l); }
    public void addOnPreDrawListener(OnPreDrawListener l) { pre.add(l); }
    public void removeOnPreDrawListener(OnPreDrawListener l) { pre.remove(l); }
    public boolean isAlive() { return true; }
    void fire() {
        new ArrayList<>(layout).forEach(OnGlobalLayoutListener::onGlobalLayout);
        new ArrayList<>(pre).forEach(OnPreDrawListener::onPreDraw);
    }
}
