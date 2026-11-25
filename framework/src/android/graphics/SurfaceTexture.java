package android.graphics;

import android.os.Handler;
import android.os.Looper;
import dev.droine.host.Gl;

/** Pictures that become a texture, or are shown by a TextureView. */
public class SurfaceTexture {
    public interface OnFrameAvailableListener { void onFrameAvailable(SurfaceTexture t); }
    public static class OutOfResourcesException extends Exception {
        public OutOfResourcesException() {}
        public OutOfResourcesException(String n) { super(n); }
    }
    private int texture, dw, dh, w, h;
    private int[] px;
    private long time, taken;
    private boolean released, fresh;
    private OnFrameAvailableListener listener;
    private Handler on;
    private Runnable shown;
    private final Gl.Sink sink = new Gl.Sink() {
        public void frame(int[] p, int x, int y, long t) { put(p, x, y, t); }
        public int width() { return dw; }
        public int height() { return dh; }
    };
    public SurfaceTexture(int name) { texture = name; }
    public SurfaceTexture(int name, boolean single) { texture = name; }
    public SurfaceTexture(boolean single) {}
    private void put(int[] p, int x, int y, long t) {
        OnFrameAvailableListener l;
        Handler k;
        Runnable v;
        synchronized (this) {
            if (released) return;
            px = p;
            w = x;
            h = y;
            time = t;
            fresh = true;
            l = listener;
            k = on;
            v = shown;
        }
        if (v != null) v.run();
        if (l != null) {
            if (k != null && k.getLooper() != Looper.myLooper()) k.post(() -> l.onFrameAvailable(this));
            else l.onFrameAvailable(this);
        }
    }
    /** Host hooks of surfaces and of TextureView. */
    public Gl.Sink hostSink() { return sink; }
    public synchronized void hostShown(Runnable r) { shown = r; }
    /** The last picture in a bitmap, or the given one if nothing changed. */
    public synchronized Bitmap hostBitmap(Bitmap old) {
        if (px == null || !fresh && old != null) return old;
        fresh = false;
        if (old != null && old.getWidth() == w && old.getHeight() == h) { old.hostPixels(px); return old; }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }
    public synchronized void setOnFrameAvailableListener(OnFrameAvailableListener l) { setOnFrameAvailableListener(l, null); }
    public synchronized void setOnFrameAvailableListener(OnFrameAvailableListener l, Handler h) {
        listener = l;
        on = l == null ? null : h != null ? h : new Handler(Looper.myLooper() != null ? Looper.myLooper() : Looper.getMainLooper());
    }
    public synchronized void setDefaultBufferSize(int x, int y) { dw = x; dh = y; }
    public void updateTexImage() {
        int[] p;
        synchronized (this) {
            if (px == null) return;
            p = px;
            taken = time;
            fresh = false;
        }
        Gl.call("glBindTexture", 0, 0x0DE1, texture);
        Gl.upload(p, w, h);
        for (int k : new int[] {0x2801, 0x2800}) Gl.call("glTexParameteri", 0, 0x0DE1, k, 0x2601);
        for (int k : new int[] {0x2802, 0x2803}) Gl.call("glTexParameteri", 0, 0x0DE1, k, 0x812F);
    }
    public void releaseTexImage() {}
    public void attachToGLContext(int t) { texture = t; }
    public void detachFromGLContext() { texture = 0; }
    /** Pictures begin with their top row, textures with the bottom one. */
    public void getTransformMatrix(float[] m) {
        if (m.length != 16) throw new IllegalArgumentException();
        float[] v = {1, 0, 0, 0, 0, -1, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1};
        System.arraycopy(v, 0, m, 0, 16);
    }
    public synchronized long getTimestamp() { return taken; }
    public int getDataSpace() { return 0; }
    public synchronized void release() { released = true; px = null; listener = null; shown = null; }
    public synchronized boolean isReleased() { return released; }
}
