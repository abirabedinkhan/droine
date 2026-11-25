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
    private static final class Layer { View view; Activity activity; Dialog dialog; boolean toast, ghost; int x, y; }
    private final List<Layer> layers = new ArrayList<>();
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
    public void requestLayout() { layoutDirty = true; invalidate(); }
    public void resize() { for (Layer l : layers) l.view.forceLayout(); requestLayout(); }

    private void add(Layer l) {
        // An activity that returns while its exit animation runs.
        layers.removeIf(x -> x.ghost && x.view == l.view);
        // Activities sit below dialogs, and dialogs below toasts.
        int at = layers.size();
        while (at > 0 && rank(layers.get(at - 1)) > rank(l)) at--;
        layers.add(at, l);
        l.view.dispatchAttachedToWindow();
        requestLayout();
    }
    /** Shows a removed activity's last content while it animates away. */
    public void leave(View v, android.view.animation.Animation a, boolean above) {
        Layer l = new Layer();
        l.view = v;
        l.ghost = true;
        remove(v);
        int at = 0;
        for (int i = 0; i < layers.size(); i++) if (layers.get(i).activity != null) at = above ? i + 1 : i;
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
    private static int rank(Layer l) { return l.toast ? 2 : l.dialog != null ? 1 : 0; }
    public void addActivity(Activity a) { Layer l = new Layer(); l.view = a.getWindow().getDecorView(); l.activity = a; add(l); }
    public void addDialog(Dialog d, View v) { Layer l = new Layer(); l.view = v; l.dialog = d; add(l); }
    public void addToast(View v, long ms) { Layer l = new Layer(); l.view = v; l.toast = true; add(l); handler.postDelayed(() -> remove(v), ms); }
    public void addOverlay(View v) { Layer l = new Layer(); l.view = v; l.toast = true; add(l); }
    public boolean has(View v) { return layers.stream().anyMatch(l -> l.view == v && !l.ghost); }
    public void remove(View v) {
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
            layoutDirty = false;
            for (Layer l : new ArrayList<>(layers)) layout(l, w, h);
        }
        Canvas c = new Canvas();
        c.begin(w, h);
        for (Layer l : new ArrayList<>(layers)) {
            if (l.dialog != null) c.drawColor(0x80000000);
            c.save();
            c.translate(l.x, l.y);
            l.view.drawWindow(c);
            c.restore();
        }
        Native.submit(c.finish());
        if (layoutDirty) invalidate();
    }

    private static void layout(Layer l, int w, int h) {
        View v = l.view;
        if (l.ghost) return;
        if (l.activity != null) {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, w, h);
            return;
        }
        int m = (int) (24 * Resources.getSystem().getDisplayMetrics().density);
        ViewGroup.LayoutParams p = l.dialog == null ? null : l.dialog.getWindow().getAttributes();
        boolean fw = p != null && p.width == -1, fh = p != null && p.height == -1;
        v.measure(View.MeasureSpec.makeMeasureSpec(fw ? w : w - 2 * m, fw ? View.MeasureSpec.EXACTLY : View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(fh ? h : h - 2 * m, fh ? View.MeasureSpec.EXACTLY : View.MeasureSpec.AT_MOST));
        int mw = v.getMeasuredWidth(), mh = v.getMeasuredHeight();
        l.x = (w - mw) / 2;
        l.y = l.toast ? h - mh - 3 * m : (h - mh) / 2;
        v.layout(0, 0, mw, mh);
    }

    private Layer target() {
        for (int i = layers.size() - 1; i >= 0; i--) if (!layers.get(i).toast && !layers.get(i).ghost) return layers.get(i);
        return null;
    }

    public void touch(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) touched = target();
        Layer l = a == MotionEvent.ACTION_SCROLL ? target() : touched;
        if (l == null || !layers.contains(l)) return;
        e.offsetLocation(-l.x, -l.y);
        if (a == MotionEvent.ACTION_SCROLL) l.view.dispatchGenericMotionEvent(e);
        else if (l.activity != null) l.activity.dispatchTouchEvent(e);
        else l.view.dispatchTouchEvent(e);
        if (a == MotionEvent.ACTION_UP) touched = null;
    }

    /** Logs the view tree; bound to F12. */
    private static void dump(View v, String in) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        String id = v.getId() > 0 ? Native.resName(v.getId()) : null;
        android.util.Log.i("tree", in + v.getClass().getName() + (id == null ? "" : " " + id.substring(id.indexOf('/') + 1)) + " [" + v.getLeft() + "," + v.getTop() + " " + v.getWidth() + "x" + v.getHeight() + "] lp=" + (p == null ? "-" : p.width + "x" + p.height + " " + p.getClass().getSimpleName())
            + (v.getAlpha() == 1 ? "" : " alpha=" + v.getAlpha()) + (v.getAnimation() == null ? "" : " anim=" + v.getAnimation()) + (v.isEnabled() ? "" : " disabled") + (v.getBackground() == null ? "" : " bg=" + v.getBackground().getClass().getSimpleName() + "/" + v.getBackground().getAlpha() + " " + v.getBackground())
            + (v.getVisibility() == 0 ? "" : " vis=" + v.getVisibility()) + (v instanceof android.widget.TextView t ? " \"" + t.getText() + "\"" : ""));
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) dump(g.getChildAt(i), in + "  ");
    }

    public void key(KeyEvent e) {
        if (e.getKeyCode() == 142 && e.getAction() == 0) { for (Layer x : layers) dump(x.view, ""); return; }
        Layer l = target();
        if (l == null) return;
        if (l.dialog != null) {
            if (e.getKeyCode() != KeyEvent.KEYCODE_BACK) l.view.dispatchKeyEvent(e);
            else if (e.getAction() == KeyEvent.ACTION_UP) l.dialog.onBackPressed();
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
        invalidate();
    }
}
