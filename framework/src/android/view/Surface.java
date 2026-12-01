package android.view;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.os.Parcel;
import android.os.Parcelable;
import dev.droine.host.Gl;

/** Where pictures go. */
public class Surface implements Parcelable {
    public static final int ROTATION_0 = 0, ROTATION_90 = 1, ROTATION_180 = 2, ROTATION_270 = 3;
    public static final int FRAME_RATE_COMPATIBILITY_DEFAULT = 0, FRAME_RATE_COMPATIBILITY_FIXED_SOURCE = 1, CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS = 0, CHANGE_FRAME_RATE_ALWAYS = 1;
    public static class OutOfResourcesException extends RuntimeException {
        public OutOfResourcesException() {}
        public OutOfResourcesException(String n) { super(n); }
    }
    private volatile Gl.Sink sink;
    private Bitmap drawn;
    public Surface(SurfaceTexture t) {
        if (t == null) throw new IllegalArgumentException("surfaceTexture must not be null");
        if (t.isReleased()) throw new IllegalArgumentException("SurfaceTexture has been released");
        sink = t.hostSink();
    }
    public Surface(SurfaceControl c) {
        SurfaceTexture t = c == null ? null : c.texture();
        if (t == null) throw new IllegalArgumentException("SurfaceControl is not valid");
        sink = t.hostSink();
    }
    /** Host hook. */
    public Surface(Gl.Sink s) { sink = s; }
    /** Host hook: null once released. */
    public Gl.Sink hostSink() { return sink; }
    public boolean isValid() { return sink != null; }
    public void release() { sink = null; }
    public Canvas lockCanvas(Rect r) {
        Gl.Sink s = sink;
        if (s == null) throw new IllegalStateException("Surface has already been released.");
        if (drawn != null) throw new IllegalArgumentException("Surface was already locked");
        drawn = Bitmap.createBitmap(Math.max(1, s.width()), Math.max(1, s.height()), Bitmap.Config.ARGB_8888);
        return new Canvas(drawn);
    }
    public Canvas lockHardwareCanvas() { return lockCanvas(null); }
    public void unlockCanvasAndPost(Canvas c) {
        Bitmap b = drawn;
        drawn = null;
        Gl.Sink s = sink;
        if (b != null && s != null) s.frame(b.hostPixels(), b.getWidth(), b.getHeight(), System.nanoTime());
    }
    public void unlockCanvas(Canvas c) { throw new UnsupportedOperationException(); }
    public void setFrameRate(float f, int c) {}
    public void setFrameRate(float f, int c, int s) {}
    public void clearFrameRate() {}
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) {}
    public static int rotationToDegrees(int r) { return r * 90; }
}
