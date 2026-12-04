package android.view;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import java.util.ArrayList;

/** Shows the pictures of a surface at its place among the other views. */
public class SurfaceView extends View {
    private final ArrayList<SurfaceHolder.Callback> callbacks = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    /**
     * As on Android, the surface follows the view in the pre-draw of the next frame, after layout:
     * an app that is attached again gets to set itself up before surfaceCreated.
     */
    private final ViewTreeObserver.OnPreDrawListener preDraw = () -> {
        if (this.waiting) { this.waiting = false; update(); }
        return true;
    };
    private SurfaceTexture texture;
    private Surface surface = new Surface((dev.droine.host.Gl.Sink) null);
    private Bitmap picture;
    private boolean top, waiting;
    private float radius;
    private int fw, fh, sw, sh;
    private final SurfaceHolder holder = new SurfaceHolder() {
        public void addCallback(Callback c) { synchronized (callbacks) { if (!callbacks.contains(c)) callbacks.add(c); } }
        public void removeCallback(Callback c) { synchronized (callbacks) { callbacks.remove(c); } }
        public boolean isCreating() { return false; }
        public void setType(int t) {}
        public void setFixedSize(int w, int h) { fw = w; fh = h; ask(); }
        public void setSizeFromLayout() { fw = fh = 0; ask(); }
        public void setFormat(int f) {}
        public void setKeepScreenOn(boolean b) {}
        public Canvas lockCanvas() { return lockCanvas(null); }
        public Canvas lockCanvas(Rect r) { return surface.isValid() ? surface.lockCanvas(r) : null; }
        @Override public Canvas lockHardwareCanvas() { return lockCanvas(null); }
        public void unlockCanvasAndPost(Canvas c) { surface.unlockCanvasAndPost(c); }
        public Rect getSurfaceFrame() { return new Rect(0, 0, sw, sh); }
        public Surface getSurface() { return surface; }
    };
    public SurfaceView(Context c) { super(c); }
    public SurfaceView(Context c, AttributeSet a) { super(c, a); }
    public SurfaceView(Context c, AttributeSet a, int d) { super(c, a, d); }
    public SurfaceView(Context c, AttributeSet a, int d, int r) { super(c, a, d); }
    public SurfaceHolder getHolder() { return holder; }
    private SurfaceHolder.Callback[] listeners() { synchronized (callbacks) { return callbacks.toArray(new SurfaceHolder.Callback[0]); } }
    private void ask() {
        if (waiting) return;
        waiting = true;
        postInvalidate();
    }
    private void update() {
        boolean want = isAttachedToWindow() && getVisibility() == VISIBLE && getWidth() > 0 && getHeight() > 0;
        if (!want) { end(); return; }
        int w = fw > 0 ? fw : getWidth(), h = fh > 0 ? fh : getHeight();
        boolean made = texture == null;
        if (made) {
            texture = new SurfaceTexture(false);
            texture.hostShown(this::postInvalidate);
            surface = new Surface(texture);
        }
        texture.setDefaultBufferSize(w, h);
        boolean changed = made || w != sw || h != sh;
        sw = w;
        sh = h;
        if (made) for (var c : listeners()) c.surfaceCreated(holder);
        if (changed) for (var c : listeners()) c.surfaceChanged(holder, 1, w, h);
        if (made) for (var c : listeners()) if (c instanceof SurfaceHolder.Callback2 x) x.surfaceRedrawNeeded(holder);
    }
    private void end() {
        if (texture == null) return;
        SurfaceTexture t = texture;
        for (var c : listeners()) c.surfaceDestroyed(holder);
        texture = null;
        surface.release();
        t.release();
        picture = null;
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); getViewTreeObserver().addOnPreDrawListener(preDraw); ask(); }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); ask(); }
    @Override public void setVisibility(int v) {
        super.setVisibility(v);
        // Hiding destroys the surface at once, as on Android; showing waits for the next frame.
        if (v != VISIBLE && Looper.myLooper() == Looper.getMainLooper()) update(); else ask();
    }
    @Override protected void onDetachedFromWindow() { getViewTreeObserver().removeOnPreDrawListener(preDraw); waiting = false; super.onDetachedFromWindow(); end(); }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (texture != null) {
            picture = texture.hostBitmap(picture);
            if (picture != null) c.drawBitmap(picture, null, new RectF(0, 0, getWidth(), getHeight()), null);
        }
        // Layers placed under this view's one.
        if (control == null) return;
        ArrayList<SurfaceTexture> l = new ArrayList<>();
        control.collect(l);
        layers.keySet().retainAll(l);
        for (SurfaceTexture t : l) {
            Bitmap b = t.hostBitmap(layers.get(t));
            if (b == null) continue;
            layers.put(t, b);
            c.drawBitmap(b, null, new RectF(0, 0, getWidth(), getHeight()), null);
        }
    }
    private SurfaceControl control;
    private final java.util.IdentityHashMap<SurfaceTexture, Bitmap> layers = new java.util.IdentityHashMap<>();
    public SurfaceControl getSurfaceControl() {
        if (control == null) control = new SurfaceControl("SurfaceView", this);
        return control;
    }
    public void setSurfaceLifecycle(int l) {}
    public void setDesiredHdrHeadroom(float h) {}
    public void setZOrderOnTop(boolean b) { top = b; }
    public boolean isZOrderedOnTop() { return top; }
    public void setZOrderMediaOverlay(boolean b) {}
    public void setSecure(boolean b) {}
    public void setCornerRadius(float r) { radius = r; }
    public float getCornerRadius() { return radius; }
}
