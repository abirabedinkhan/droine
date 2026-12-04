package android.view;

import java.util.ArrayList;
import java.util.List;

/** Listeners of one window. Views outside of a window keep their own until they get into one. */
public final class ViewTreeObserver {
    public interface OnGlobalLayoutListener { void onGlobalLayout(); }
    public interface OnPreDrawListener { boolean onPreDraw(); }
    public interface OnDrawListener { void onDraw(); }
    public interface OnScrollChangedListener { void onScrollChanged(); }
    public interface OnGlobalFocusChangeListener { void onGlobalFocusChanged(View old, View now); }
    public interface OnWindowFocusChangeListener { void onWindowFocusChanged(boolean on); }
    public interface OnTouchModeChangeListener { void onTouchModeChanged(boolean on); }
    public interface OnWindowAttachListener { void onWindowAttached(); void onWindowDetached(); }
    public interface OnWindowVisibilityChangeListener { void onWindowVisibilityChanged(int v); }
    private final List<OnGlobalLayoutListener> lGlobalLayout = new ArrayList<>();
    private final List<OnPreDrawListener> lPreDraw = new ArrayList<>();
    private final List<OnDrawListener> lDraw = new ArrayList<>();
    private final List<OnScrollChangedListener> lScrollChanged = new ArrayList<>();
    private final List<OnGlobalFocusChangeListener> lGlobalFocusChange = new ArrayList<>();
    private final List<OnWindowFocusChangeListener> lWindowFocusChange = new ArrayList<>();
    private final List<OnTouchModeChangeListener> lTouchModeChange = new ArrayList<>();
    private final List<OnWindowAttachListener> lWindowAttach = new ArrayList<>();
    private final List<OnWindowVisibilityChangeListener> lWindowVisibilityChange = new ArrayList<>();
    private ViewTreeObserver into;
    boolean scrolled;
    private ViewTreeObserver self() { return into == null ? this : into.self(); }
    public void addOnGlobalLayoutListener(OnGlobalLayoutListener l) { if (l != null) self().lGlobalLayout.add(l); }
    public void removeOnGlobalLayoutListener(OnGlobalLayoutListener l) { self().lGlobalLayout.remove(l); }
    public void addOnPreDrawListener(OnPreDrawListener l) { if (l != null) self().lPreDraw.add(l); }
    public void removeOnPreDrawListener(OnPreDrawListener l) { self().lPreDraw.remove(l); }
    public void addOnDrawListener(OnDrawListener l) { if (l != null) self().lDraw.add(l); }
    public void removeOnDrawListener(OnDrawListener l) { self().lDraw.remove(l); }
    public void addOnScrollChangedListener(OnScrollChangedListener l) { if (l != null) self().lScrollChanged.add(l); }
    public void removeOnScrollChangedListener(OnScrollChangedListener l) { self().lScrollChanged.remove(l); }
    public void addOnGlobalFocusChangeListener(OnGlobalFocusChangeListener l) { if (l != null) self().lGlobalFocusChange.add(l); }
    public void removeOnGlobalFocusChangeListener(OnGlobalFocusChangeListener l) { self().lGlobalFocusChange.remove(l); }
    public void addOnWindowFocusChangeListener(OnWindowFocusChangeListener l) { if (l != null) self().lWindowFocusChange.add(l); }
    public void removeOnWindowFocusChangeListener(OnWindowFocusChangeListener l) { self().lWindowFocusChange.remove(l); }
    public void addOnTouchModeChangeListener(OnTouchModeChangeListener l) { if (l != null) self().lTouchModeChange.add(l); }
    public void removeOnTouchModeChangeListener(OnTouchModeChangeListener l) { self().lTouchModeChange.remove(l); }
    public void addOnWindowAttachListener(OnWindowAttachListener l) { if (l != null) self().lWindowAttach.add(l); }
    public void removeOnWindowAttachListener(OnWindowAttachListener l) { self().lWindowAttach.remove(l); }
    public void addOnWindowVisibilityChangeListener(OnWindowVisibilityChangeListener l) { if (l != null) self().lWindowVisibilityChange.add(l); }
    public void removeOnWindowVisibilityChangeListener(OnWindowVisibilityChangeListener l) { self().lWindowVisibilityChange.remove(l); }
    public void removeGlobalOnLayoutListener(OnGlobalLayoutListener l) { removeOnGlobalLayoutListener(l); }
    public boolean isAlive() { return true; }
    /** Moves the listeners of a view to its window. */
    void merge(ViewTreeObserver o) {
        if (o == this || o.into != null) return;
        lGlobalLayout.addAll(o.lGlobalLayout);
        o.lGlobalLayout.clear();
        lPreDraw.addAll(o.lPreDraw);
        o.lPreDraw.clear();
        lDraw.addAll(o.lDraw);
        o.lDraw.clear();
        lScrollChanged.addAll(o.lScrollChanged);
        o.lScrollChanged.clear();
        lGlobalFocusChange.addAll(o.lGlobalFocusChange);
        o.lGlobalFocusChange.clear();
        lWindowFocusChange.addAll(o.lWindowFocusChange);
        o.lWindowFocusChange.clear();
        lTouchModeChange.addAll(o.lTouchModeChange);
        o.lTouchModeChange.clear();
        lWindowAttach.addAll(o.lWindowAttach);
        o.lWindowAttach.clear();
        lWindowVisibilityChange.addAll(o.lWindowVisibilityChange);
        o.lWindowVisibilityChange.clear();
        o.into = this;
    }
    public void dispatchOnGlobalLayout() { for (var l : new ArrayList<>(self().lGlobalLayout)) l.onGlobalLayout(); }
    /** True if drawing should wait. */
    public boolean dispatchOnPreDraw() {
        boolean wait = false;
        for (var l : new ArrayList<>(self().lPreDraw)) wait |= !l.onPreDraw();
        return wait;
    }
    public void dispatchOnDraw() { for (var l : new ArrayList<>(self().lDraw)) l.onDraw(); }
    /** Host hooks. */
    public void hostScroll() {
        if (!scrolled) return;
        scrolled = false;
        for (var l : new ArrayList<>(lScrollChanged)) l.onScrollChanged();
    }
    public void hostFocus(View old, View now) { for (var l : new ArrayList<>(lGlobalFocusChange)) l.onGlobalFocusChanged(old, now); }
    /** Host hook. */
    public void hostWindowVisibility(int v) { for (var l : new ArrayList<>(self().lWindowVisibilityChange)) l.onWindowVisibilityChanged(v); }
    public void hostWindowFocus(boolean on) { for (var l : new ArrayList<>(lWindowFocusChange)) l.onWindowFocusChanged(on); }
    void hostAttach(boolean on) { for (var l : new ArrayList<>(lWindowAttach)) if (on) l.onWindowAttached(); else l.onWindowDetached(); }
}
