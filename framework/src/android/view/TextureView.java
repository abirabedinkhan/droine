package android.view;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.util.AttributeSet;

/** Takes its place in the layout, but its texture never becomes available. */
public class TextureView extends View {
    public interface SurfaceTextureListener {
        void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h);
        void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h);
        boolean onSurfaceTextureDestroyed(SurfaceTexture s);
        void onSurfaceTextureUpdated(SurfaceTexture s);
    }
    private SurfaceTextureListener listener;
    private final Matrix matrix = new Matrix();
    private boolean opaque = true;
    public TextureView(Context c) { super(c); }
    public TextureView(Context c, AttributeSet a) { super(c, a); }
    public TextureView(Context c, AttributeSet a, int d) { super(c, a, d); }
    public TextureView(Context c, AttributeSet a, int d, int r) { super(c, a, d); }
    public boolean isOpaque() { return opaque; }
    public void setOpaque(boolean b) { opaque = b; }
    public void setTransform(Matrix m) { matrix.set(m); }
    public Matrix getTransform(Matrix m) { if (m == null) m = new Matrix(); m.set(matrix); return m; }
    public Bitmap getBitmap() { return null; }
    public Bitmap getBitmap(int w, int h) { return null; }
    public Bitmap getBitmap(Bitmap b) { return b; }
    public boolean isAvailable() { return false; }
    public Canvas lockCanvas() { return null; }
    public void unlockCanvasAndPost(Canvas c) {}
    public SurfaceTexture getSurfaceTexture() { return null; }
    public void setSurfaceTexture(SurfaceTexture s) {}
    public SurfaceTextureListener getSurfaceTextureListener() { return listener; }
    public void setSurfaceTextureListener(SurfaceTextureListener l) { listener = l; }
}
