package dev.droine.host;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import java.util.ArrayList;
import java.util.List;

/** Composes window layers into frames and routes input. Main thread only. */
public final class Screen {
    private static final Screen INSTANCE = new Screen();
    private static final class Layer { View view; Activity activity; Dialog dialog; boolean toast, ghost; Activity owner; android.widget.PopupWindow popup; int x, y; }
    private final List<Layer> layers = new ArrayList<>();
    /** Windows of stopped activities: still attached, as on Android, but not shown. */
    private final List<Layer> parked = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean scheduled, layoutDirty = true;
    private Layer touched;
    private View focused;
    private long lastFrame;

    public static Screen get() { return INSTANCE; }

    public void invalidate() {
        if (scheduled) return;
        scheduled = true;
        long wait = Math.max(0, lastFrame + 16 - SystemClock.uptimeMillis());
        handler.postDelayed(this::frame, wait);
    }
    /** Views that asked for layout while it was going on. */
    private final java.util.Set<View> late = new java.util.LinkedHashSet<>();
    private boolean inLayout;
    public boolean inLayout() { return inLayout; }
    public void duringLayout(View v) { if (inLayout && v.isAttachedToWindow()) late.add(v); }
    private void layoutAll(int w, int h) {
        layoutDirty = false;
        inLayout = true;
        try { for (Layer l : new ArrayList<>(layers)) layout(l, w, h); } finally { inLayout = false; }
        layoutDirty = false;
        for (View v : late) {
            // Those that got laid out after they asked have what they wanted.
            if (!v.isAttachedToWindow() || !v.isLayoutRequested() || !v.hostPlaced()) continue;
            v.hostForceUp();
            layoutDirty = true;
        }
        late.clear();
    }
    public void requestLayout() { layoutDirty = true; invalidate(); }
    public void resize() { for (Layer l : layers) l.view.forceLayout(); requestLayout(); }

    private void add(Layer l) {
        // An activity that returns while its exit animation runs.
        layers.removeIf(x -> x.ghost && x.view == l.view);
        // Activities sit below dialogs, and dialogs below toasts.
        int at = layers.size();
        while (at > 0 && rank(layers.get(at - 1)) > rank(l)) at--;
        layers.add(at, l);
        if (parked.removeIf(x -> x.view == l.view)) { l.view.dispatchWindowVisibilityChanged(View.VISIBLE); l.view.getViewTreeObserver().hostWindowVisibility(View.VISIBLE); }
        else l.view.dispatchAttachedToWindow();
        requestLayout();
    }
    /** Takes a stopped activity's window off the screen without detaching its views. */
    public void hide(View v) {
        for (Layer l : new ArrayList<>(layers))
            if (l.view == v && !l.ghost) {
                layers.remove(l);
                parked.add(l);
                if (touched == l) touched = null;
                if (focused != null && focused.getRootView() == v) focused = null;
                v.dispatchWindowVisibilityChanged(View.GONE);
                v.getViewTreeObserver().hostWindowVisibility(View.GONE);
                requestLayout();
            }
    }
    /** Shows a removed activity's last content while it animates away. */
    public void leave(View v, android.view.animation.Animation a, boolean above) {
        hide(v);
        int at = 0;
        for (int i = 0; i < layers.size(); i++) if (layers.get(i).activity != null) at = above ? i + 1 : i;
        ghost(v, a, at, 0, 0);
    }
    private void ghost(View v, android.view.animation.Animation a, int at, int x, int y) {
        Layer l = new Layer();
        l.view = v;
        l.ghost = true;
        l.x = x;
        l.y = y;
        layers.add(at, l);
        v.startAnimation(a);
        Runnable done = () -> { if (layers.remove(l)) { v.clearAnimation(); invalidate(); } };
        // The clock starts with the first frame, which may come late.
        a.setAnimationListener(new android.view.animation.Animation.AnimationListener() {
            public void onAnimationStart(android.view.animation.Animation x) {}
            public void onAnimationRepeat(android.view.animation.Animation x) {}
            public void onAnimationEnd(android.view.animation.Animation x) { done.run(); }
        });
        handler.postDelayed(done, a.computeDurationHint() + 3000);
        invalidate();
    }
    private static Activity owner(Context c) {
        while (c instanceof ContextWrapper w && !(c instanceof Activity)) c = w.getBaseContext();
        return c instanceof Activity a ? a : null;
    }
    /** Windows of an activity that is not on the screen are hidden with it. */
    private boolean shown(Layer l) {
        if (l.owner == null) return true;
        for (Layer x : layers) if (x.activity == l.owner) return true;
        return false;
    }
    private static int rank(Layer l) { return l.toast ? 2 : l.dialog != null || l.popup != null ? 1 : 0; }
    public void addActivity(Activity a) { Layer l = new Layer(); l.view = a.getWindow().getDecorView(); l.activity = a; add(l); }
    public void addDialog(Dialog d, View v) {
        Layer l = new Layer();
        l.view = v;
        l.dialog = d;
        l.owner = owner(d.getContext());
        add(l);
        var a = windowAnimation(d.getWindow().getAttributes().windowAnimations, true, d.getContext());
        if (a == null) { a = new android.view.animation.AlphaAnimation(0, 1); a.setDuration(150); }
        v.startAnimation(a);
    }
    public void removeDialog(Dialog d, View v) {
        Layer l = null;
        for (Layer x : layers) if (x.view == v && !x.ghost) l = x;
        if (l == null) return;
        var a = windowAnimation(d.getWindow().getAttributes().windowAnimations, false, d.getContext());
        if (a == null) { a = new android.view.animation.AlphaAnimation(1, 0); a.setDuration(120); }
        int at = layers.indexOf(l), x = l.x, y = l.y;
        remove(v);
        ghost(v, a, Math.min(at, layers.size()), x, y);
    }
    private static android.view.animation.Animation windowAnimation(int style, boolean enter, Context c) {
        if (style == 0) return null;
        try {
            int id = c.obtainStyledAttributes(style, new int[] {enter ? android.R.attr.windowEnterAnimation : android.R.attr.windowExitAnimation}).getResourceId(0, 0);
            return id == 0 ? null : android.view.animation.AnimationUtils.loadAnimation(c, id);
        } catch (RuntimeException e) {
            android.util.Log.w("droine", "cannot load window animation: " + e);
            return null;
        }
    }
    public void addPopup(android.widget.PopupWindow p, View v, int style, Context c) {
        Layer l = new Layer();
        l.view = v;
        l.popup = p;
        l.owner = owner(c);
        add(l);
        var a = windowAnimation(style, true, c);
        if (a == null) { a = new android.view.animation.AlphaAnimation(0, 1); a.setDuration(120); }
        v.startAnimation(a);
    }
    public void addToast(View v, long ms) { Layer l = new Layer(); l.view = v; l.toast = true; add(l); handler.postDelayed(() -> remove(v), ms); }
    public void addOverlay(View v) { Layer l = new Layer(); l.view = v; l.toast = true; add(l); }
    public boolean has(View v) { return layers.stream().anyMatch(l -> l.view == v && !l.ghost); }
    public void remove(View v) {
        if (parked.removeIf(l -> l.view == v)) v.dispatchDetachedFromWindow();
        for (Layer l : new ArrayList<>(layers))
            if (l.view == v && !l.ghost) {
                layers.remove(l);
                if (touched == l) touched = null;
                if (focused != null && focused.getRootView() == v) focused = null;
                v.dispatchDetachedFromWindow();
                requestLayout();
            }
    }
    /** Drops dialogs whose activity is gone. */
    public void removeOwned(Activity a) {
        for (Layer l : new ArrayList<>(layers)) {
            Context c = l.dialog == null ? null : l.dialog.getContext();
            while (c instanceof ContextWrapper w && c != a) c = w.getBaseContext();
            if (c == a && l.dialog != null) remove(l.view);
        }
    }

    private void frame() {
        scheduled = false;
        lastFrame = SystemClock.uptimeMillis();
        int w = Resources.getSystem().getDisplayMetrics().widthPixels, h = Resources.getSystem().getDisplayMetrics().heightPixels;
        if (w == 0) return;
        if (layoutDirty) {
            layoutAll(w, h);
            for (Layer l : new ArrayList<>(layers)) if (!l.ghost && shown(l)) l.view.getViewTreeObserver().dispatchOnGlobalLayout();
            relayout(w, h);
        }
        for (Layer l : new ArrayList<>(layers)) {
            if (l.ghost || !shown(l)) continue;
            var o = l.view.getViewTreeObserver();
            o.hostScroll();
            o.dispatchOnPreDraw();
        }
        relayout(w, h);
        for (Layer l : new ArrayList<>(layers)) if (!l.ghost && shown(l)) l.view.getViewTreeObserver().dispatchOnDraw();
        Canvas c = new Canvas();
        c.begin(w, h);
        for (Layer l : new ArrayList<>(layers)) {
            if (!shown(l)) continue;
            if (l.dialog != null) {
                var p = l.dialog.getWindow().getAttributes();
                float k = (p.flags & 2) != 0 ? Math.max(0, Math.min(1, p.dimAmount)) : 0;
                if (k > 0) c.drawColor((int) (k * 255) << 24);
            }
            c.save();
            c.translate(l.x, l.y);
            l.view.drawWindow(c);
            c.restore();
        }
        Native.submit(c.finish());
        android.webkit.WebView.afterFrame();
        if (layoutDirty) invalidate();
    }
    /** Where the window whose root is `root` lies on the screen; null if it is not shown. */
    public int[] origin(View root) {
        for (Layer l : layers) if (l.view == root && !l.ghost && shown(l)) return new int[] {l.x, l.y};
        return null;
    }

    /** Takes in what listeners changed, so that it is not seen half done. */
    private void relayout(int w, int h) {
        if (!layoutDirty) return;
        layoutAll(w, h);
    }
    private static void layout(Layer l, int w, int h) {
        View v = l.view;
        if (l.ghost) return;
        if (l.activity != null) {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, w, h);
            return;
        }
        if (l.popup != null) { l.popup.place(w, h); l.x = l.popup.left(); l.y = l.popup.top(); return; }
        int m = (int) (24 * Resources.getSystem().getDisplayMetrics().density);
        android.view.WindowManager.LayoutParams p = l.dialog == null ? null : l.dialog.getWindow().getAttributes();
        // Floating windows that wrap their content keep a margin; explicit sizes are honoured.
        int edge = p != null && !l.dialog.getWindow().isFloating() ? 0 : m;
        v.measure(span(p == null ? -2 : p.width, w, edge), span(p == null ? -2 : p.height, h, edge));
        int mw = v.getMeasuredWidth(), mh = v.getMeasuredHeight();
        if (p == null) {
            l.x = (w - mw) / 2;
            l.y = l.toast ? h - mh - 3 * m : (h - mh) / 2;
        } else {
            android.graphics.Rect out = new android.graphics.Rect();
            Gravity.apply(p.gravity == 0 ? Gravity.CENTER : p.gravity, mw, mh, new android.graphics.Rect(0, 0, w, h), p.x, p.y, out);
            l.x = out.left;
            l.y = out.top;
        }
        v.layout(0, 0, mw, mh);
    }
    private static int span(int want, int size, int edge) {
        if (want == -1) return View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY);
        if (want >= 0) return View.MeasureSpec.makeMeasureSpec(Math.min(want, size), View.MeasureSpec.EXACTLY);
        return View.MeasureSpec.makeMeasureSpec(Math.max(0, size - 2 * edge), View.MeasureSpec.AT_MOST);
    }

    private Layer target() {
        for (int i = layers.size() - 1; i >= 0; i--) if (shown(layers.get(i)) && takesKeys(layers.get(i))) return layers.get(i);
        return null;
    }
    private static boolean takesKeys(Layer l) {
        if (l.toast || l.ghost) return false;
        return l.popup != null ? l.popup.isFocusable() : l.dialog == null || (l.dialog.getWindow().getAttributes().flags & 8) == 0;
    }
    private static boolean inside(Layer l, float x, float y) { return x >= l.x && y >= l.y && x < l.x + l.view.getWidth() && y < l.y + l.view.getHeight(); }
    /** The window a press at this point belongs to; presses outside modal windows end here. */
    private Layer press(float x, float y) {
        for (int i = layers.size() - 1; i >= 0; i--) {
            Layer l = layers.get(i);
            if (l.ghost || l.toast || !shown(l)) continue;
            if (l.activity != null) return l;
            int flags = l.dialog == null ? 0 : l.dialog.getWindow().getAttributes().flags;
            if ((flags & 16) != 0 || l.popup != null && !l.popup.isTouchable()) continue;
            if (inside(l, x, y)) return l;
            if (l.popup != null) {
                boolean modal = l.popup.isFocusable();
                if (modal || l.popup.isOutsideTouchable()) l.popup.pressedOutside();
                if (modal) return null;
            } else {
                l.dialog.pressedOutside();
                if ((flags & (32 | 8)) == 0) return null;
            }
        }
        return null;
    }

    /** Recent touch events and cancels, written with the view trees (F12, dump.txt). */
    private static final java.util.ArrayDeque<String> NOTES = new java.util.ArrayDeque<>();
    private static int moves;
    public static void note(String s) {
        synchronized (NOTES) {
            if (moves > 0) { NOTES.add(moves + " moves"); moves = 0; }
            NOTES.add(android.os.SystemClock.uptimeMillis() + " " + s);
            while (NOTES.size() > 40) NOTES.poll();
        }
    }
    /** The last point of the gesture: x, y and time. */
    private float lastX, lastY;
    private long lastT;
    public void touch(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
            // Windows merges mouse moves while the window is busy; a finger on a screen reports
            // every few milliseconds, and drag code (swipes, flings) expects so. Long jumps get
            // the points between them, spread over the time they took.
            float dx = e.getRawX() - lastX, dy = e.getRawY() - lastY;
            int n = Math.min(12, (int) (Math.hypot(dx, dy) / 12));
            long dt = e.getEventTime() - lastT;
            for (int i = 1; i < n; i++) {
                MotionEvent m = new MotionEvent(MotionEvent.ACTION_MOVE, lastX + dx * i / n, lastY + dy * i / n, 0, 0);
                m.hostTime(lastT + dt * i / n);
                deliver(m);
            }
        }
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) { lastX = e.getRawX(); lastY = e.getRawY(); lastT = e.getEventTime(); }
        deliver(e);
    }
    private void deliver(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_MOVE) moves++; else if (a != MotionEvent.ACTION_SCROLL) note("touch " + a + " at " + (int) e.getX() + "," + (int) e.getY());
        if (a == MotionEvent.ACTION_DOWN) touched = press(e.getX(), e.getY());
        Layer l = a == MotionEvent.ACTION_SCROLL ? target() : touched;
        if (l == null || !layers.contains(l)) return;
        e.offsetLocation(-l.x, -l.y);
        if (a == MotionEvent.ACTION_SCROLL && swipe(l, e)) return;
        if (a == MotionEvent.ACTION_SCROLL) l.view.dispatchGenericMotionEvent(e);
        else if (l.activity != null) l.activity.dispatchTouchEvent(e);
        else if (l.dialog != null) { var c = l.dialog.getWindow().getCallback(); if (c != null) c.dispatchTouchEvent(e); else l.dialog.dispatchTouchEvent(e); }
        else l.popup.touch(e);
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) touched = null;
    }

    private boolean swiping;
    /** Pagers have no way to stop at a page after a wheel, so there it makes the gesture that turns a page. */
    private boolean swipe(Layer l, MotionEvent e) {
        float turn = e.getAxisValue(MotionEvent.AXIS_VSCROLL);
        if (turn == 0) return false;
        View p = pager(l.view, e.getX(), e.getY(), turn > 0 ? -1 : 1);
        if (p == null) return false;
        if (swiping) return true;
        swiping = true;
        int[] at = new int[2];
        p.getLocationInWindow(at);
        float x = at[0] + p.getWidth() / 2f + l.x, y0 = at[1] + p.getHeight() * (turn > 0 ? .35f : .65f) + l.y, far = p.getHeight() * .35f * (turn > 0 ? 1 : -1);
        android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        touch(new MotionEvent(MotionEvent.ACTION_DOWN, x, y0, 0, 0));
        for (int i = 1; i <= 9; i++) {
            int n = i;
            h.postDelayed(() -> touch(new MotionEvent(n == 9 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE, x, y0 + far * Math.min(8, n) / 8, 0, 0)), 14L * i);
        }
        h.postDelayed(() -> swiping = false, 420);
        return true;
    }
    private static View pager(View v, float x, float y, int dir) {
        if (v.getVisibility() != View.VISIBLE || x < 0 || y < 0 || x >= v.getWidth() || y >= v.getHeight()) return null;
        if (v instanceof ViewGroup g) for (int i = g.getChildCount() - 1; i >= 0; i--) {
            View c = g.getChildAt(i);
            View r = pager(c, x + v.getScrollX() - c.getX(), y + v.getScrollY() - c.getY(), dir);
            if (r != null) return r;
        }
        for (Class<?> k = v.getClass(); k != View.class && k != null; k = k.getSuperclass()) if (k.getSimpleName().endsWith("ViewPager2")) return v.canScrollVertically(1) || v.canScrollVertically(-1) ? v : null;
        return null;
    }

    /** Logs the view tree; bound to F12. */
    /** Writes every window's view tree to the log (F12, or dump.txt). */
    public void dumpAll() {
        for (Layer x : layers) dump(x.view, "");
        synchronized (NOTES) { for (String s : NOTES) android.util.Log.i("tree", "event " + s); }
        android.util.Log.i("tree", "frames " + android.view.Choreographer.getInstance().describe());
        try {
            java.lang.reflect.Field f = android.animation.AnimationHandler.class.getDeclaredField("mAnimationCallbacks");
            f.setAccessible(true);
            for (Object o : (java.util.List<?>) f.get(android.animation.AnimationHandler.getInstance())) {
                if (!(o instanceof android.animation.ValueAnimator a)) { android.util.Log.i("tree", "animator " + o); continue; }
                Object t = a instanceof android.animation.ObjectAnimator x ? x.getTarget() : null;
                android.util.Log.i("tree", "animator " + a.getClass().getName() + (t == null ? "" : " on " + t.getClass().getName()) + " fraction=" + a.getAnimatedFraction()
                    + " value=" + a.getAnimatedValue() + " running=" + a.isRunning() + " paused=" + a.isPaused() + " time=" + a.getCurrentPlayTime() + "/" + a.getDuration());
            }
        } catch (ReflectiveOperationException | RuntimeException x) { android.util.Log.i("tree", "animators: " + x); }
    }
    private static void dump(View v, String in) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        String id = v.getId() > 0 ? Native.resName(v.getId()) : null;
        android.util.Log.i("tree", in + v.getClass().getName() + (id == null ? "" : " " + id.substring(id.indexOf('/') + 1)) + " [" + v.getLeft() + "," + v.getTop() + " " + v.getWidth() + "x" + v.getHeight() + "] lp=" + (p == null ? "-" : p.width + "x" + p.height + " " + p.getClass().getSimpleName())
            + (v.getTranslationX() == 0 && v.getTranslationY() == 0 ? "" : " t=" + v.getTranslationX() + "," + v.getTranslationY())
            + (v.getScrollX() == 0 && v.getScrollY() == 0 ? "" : " scroll=" + v.getScrollX() + "," + v.getScrollY())
            + (v.getScaleX() == 1 && v.getScaleY() == 1 ? "" : " scale=" + v.getScaleX() + "," + v.getScaleY())
            + (v.getAlpha() == 1 ? "" : " alpha=" + v.getAlpha()) + (v.getAnimation() == null ? "" : " anim=" + v.getAnimation()) + (v.isEnabled() ? "" : " disabled") + (v.getBackground() == null ? "" : " bg=" + v.getBackground().getClass().getSimpleName() + "/" + v.getBackground().getAlpha() + " " + v.getBackground())
            + (v.getVisibility() == 0 ? "" : " vis=" + v.getVisibility()) + (v instanceof android.widget.TextView t ? " \"" + t.getText() + "\"" : ""));
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) dump(g.getChildAt(i), in + "  ");
    }

    public void key(KeyEvent e) {
        if (e.getKeyCode() == 142 && e.getAction() == 0) { dumpAll(); return; }
        Layer l = target();
        if (l == null) return;
        if (l.popup != null) {
            if (e.getKeyCode() != KeyEvent.KEYCODE_BACK) l.view.dispatchKeyEvent(e);
            else if (e.getAction() == KeyEvent.ACTION_UP) l.popup.dismiss();
        } else if (l.dialog != null) {
            l.dialog.key(e);
        } else l.activity.dispatchKeyEvent(e);
    }

    public void text(String s) {
        if (focused instanceof EditText t && t.isEnabled()) t.commitText(s);
    }

    public View focused() { return focused; }
    public void focus(View v) {
        if (focused == v) return;
        View old = focused;
        focused = v;
        if (old != null) old.focusChanged(false);
        if (v != null) v.focusChanged(true);
        View at = v != null ? v : old;
        if (at != null) at.getRootView().getViewTreeObserver().hostFocus(old, v);
        invalidate();
    }
}
