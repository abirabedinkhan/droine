package android.view;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;

/** Shows the pictures of a SurfaceTexture. */
public class TextureView extends View {
    public interface SurfaceTextureListener {
        void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h);
        void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h);
        boolean onSurfaceTextureDestroyed(SurfaceTexture s);
        void onSurfaceTextureUpdated(SurfaceTexture s);
    }
    private SurfaceTextureListener listener;
    private final Matrix matrix = new Matrix();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.atomic.AtomicBoolean due = new java.util.concurrent.atomic.AtomicBoolean();
    private SurfaceTexture texture;
    private Bitmap picture;
    private Canvas locked;
    private Surface own;
    private boolean opaque = true, told, waiting;
    public TextureView(Context c) { super(c); }
    public TextureView(Context c, AttributeSet a) { super(c, a); }
    public TextureView(Context c, AttributeSet a, int d) { super(c, a, d); }
    public TextureView(Context c, AttributeSet a, int d, int r) { super(c, a, d); }
    public boolean isOpaque() { return opaque; }
    public void setOpaque(boolean b) { opaque = b; invalidate(); }
    public void setTransform(Matrix m) { matrix.set(m); invalidate(); }
    public Matrix getTransform(Matrix m) { if (m == null) m = new Matrix(); m.set(matrix); return m; }
    /** Makes the texture soon, not within a layout pass. */
    private void ask() {
        if (waiting || told || !isAttachedToWindow() || getWidth() <= 0 || getHeight() <= 0) return;
        waiting = true;
        main.post(() -> { waiting = false; make(); });
    }
    private void make() {
        if (told || !isAttachedToWindow() || getWidth() <= 0 || getHeight() <= 0) return;
        if (texture == null) hook(new SurfaceTexture(false));
        texture.setDefaultBufferSize(getWidth(), getHeight());
        told = true;
        if (listener != null) listener.onSurfaceTextureAvailable(texture, getWidth(), getHeight());
        invalidate();
    }
    private void hook(SurfaceTexture t) {
        texture = t;
        picture = null;
        t.hostShown(() -> {
            if (!due.compareAndSet(false, true)) return;
            main.post(() -> {
                due.set(false);
                if (texture != t) return;
                invalidate();
                if (listener != null) listener.onSurfaceTextureUpdated(t);
            });
        });
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ask(); }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (told && texture != null && w > 0 && h > 0) {
            texture.setDefaultBufferSize(w, h);
            if (listener != null) listener.onSurfaceTextureSizeChanged(texture, w, h);
        } else ask();
    }
    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (texture == null) return;
        SurfaceTexture t = texture;
        boolean free = !told || listener == null || listener.onSurfaceTextureDestroyed(t);
        told = false;
        texture = null;
        t.hostShown(null);
        if (free) t.release();
        picture = null;
        own = null;
    }
    @Override public void draw(Canvas c) { onDraw(c); }
    @Override protected void onDraw(Canvas c) {
        ask();
        if (texture == null) return;
        picture = texture.hostBitmap(picture);
        if (picture == null) return;
        int n = c.save();
        c.concat(matrix);
        c.drawBitmap(picture, null, new RectF(0, 0, getWidth(), getHeight()), null);
        c.restoreToCount(n);
    }
    public Bitmap getBitmap() { return getBitmap(getWidth(), getHeight()); }
    public Bitmap getBitmap(int w, int h) { return isAvailable() && w > 0 && h > 0 ? getBitmap(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)) : null; }
    public Bitmap getBitmap(Bitmap b) {
        if (b == null || texture == null) return b;
        Bitmap p = texture.hostBitmap(picture);
        picture = p;
        if (p != null) new Canvas(b).drawBitmap(p, null, new RectF(0, 0, b.getWidth(), b.getHeight()), null);
        return b;
    }
    public boolean isAvailable() { return texture != null; }
    public Canvas lockCanvas() { return lockCanvas(null); }
    public Canvas lockCanvas(android.graphics.Rect r) {
        if (texture == null) return null;
        if (own == null) own = new Surface(texture);
        return locked = own.lockCanvas(r);
    }
    public void unlockCanvasAndPost(Canvas c) { if (c != null && c == locked) { locked = null; own.unlockCanvasAndPost(c); } }
    public SurfaceTexture getSurfaceTexture() { return texture; }
    public void setSurfaceTexture(SurfaceTexture s) {
        if (s == null) throw new NullPointerException("surfaceTexture must not be null");
        if (s == texture) throw new IllegalArgumentException("Trying to setSurfaceTexture to the same SurfaceTexture that's already set.");
        if (s.isReleased()) throw new IllegalArgumentException("Cannot setSurfaceTexture to a released SurfaceTexture");
        if (texture != null) { texture.hostShown(null); texture.release(); }
        hook(s);
        told = true;
        if (getWidth() > 0) s.setDefaultBufferSize(getWidth(), getHeight());
        invalidate();
    }
    public SurfaceTextureListener getSurfaceTextureListener() { return listener; }
    public void setSurfaceTextureListener(SurfaceTextureListener l) { listener = l; }
}
