package android.media;

import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import dev.droine.host.Gl;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;

/** Pictures written to a surface, kept for the app to read. */
public class ImageReader implements AutoCloseable {
    public interface OnImageAvailableListener { void onImageAvailable(ImageReader r); }
    private static final int RGBA_8888 = 1, JPEG = 0x100;
    private final int width, height, format, max;
    private final long usage;
    private final ArrayDeque<Picture> queue = new ArrayDeque<>();
    private int acquired;
    private boolean closed;
    private OnImageAvailableListener listener;
    private Handler on;
    private final HostSink sink = new HostSink();
    private final Surface surface = new Surface(sink);

    protected ImageReader(int w, int h, int format, int max, long usage) {
        if (w < 1 || h < 1) throw new IllegalArgumentException("The image dimensions must be positive");
        if (max < 1) throw new IllegalArgumentException("Maximum outstanding image count must be at least 1");
        width = w; height = h; this.format = format; this.max = max; this.usage = usage;
    }
    public static ImageReader newInstance(int w, int h, int format, int max) { return new ImageReader(w, h, format, max, 3); }
    public static ImageReader newInstance(int w, int h, int format, int max, long usage) { return new ImageReader(w, h, format, max, usage); }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public int getImageFormat() { return format; }
    public int getHardwareBufferFormat() { return format; }
    public int getDataspace() { return 0; }
    public int getMaxImages() { return max; }
    public long getUsage() { return usage; }
    public Surface getSurface() { return surface; }
    public void setOnImageAvailableListener(OnImageAvailableListener l, Handler h) {
        synchronized (queue) {
            listener = l;
            on = l == null ? null : h != null ? h : new Handler(Looper.myLooper() != null ? Looper.myLooper() : Looper.getMainLooper());
        }
    }
    public Image acquireLatestImage() {
        synchronized (queue) {
            Picture p = queue.pollLast();
            queue.clear();
            return take(p);
        }
    }
    public Image acquireNextImage() { synchronized (queue) { return take(queue.pollFirst()); } }
    private Image take(Picture p) {
        if (p == null) return null;
        if (acquired >= max) throw new IllegalStateException("maxImages (" + max + ") has already been acquired, call #close before acquiring more.");
        acquired++;
        return p;
    }
    public void discardFreeBuffers() {}
    public void close() {
        synchronized (queue) { closed = true; queue.clear(); listener = null; }
        surface.release();
    }

    /** Where producers put pictures: the camera gives YUV or JPEG, others ARGB. */
    public final class HostSink implements Gl.Sink {
        public int format() { return format; }
        public int width() { return width; }
        public int height() { return height; }
        /** NV12: the luma, then U and V in turn. */
        public void hostYuv(byte[] nv12, int w, int h, long t) {
            ByteBuffer b = ByteBuffer.allocateDirect(nv12.length).put(nv12);
            int n = w * h;
            put(new Picture(w, h, t, new Plane[] {new Plane(b, 0, n, w, 1), new Plane(b, n, nv12.length - n - 1, w, 2), new Plane(b, n + 1, nv12.length - n - 1, w, 2)}));
        }
        public void hostJpeg(byte[] jpeg, long t) {
            ByteBuffer b = ByteBuffer.allocateDirect(jpeg.length).put(jpeg);
            put(new Picture(width, height, t, new Plane[] {new Plane(b, 0, jpeg.length, 0, 0)}));
        }
        @Override public void frame(int[] px, int w, int h, long t) {
            if (format == JPEG) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, o);
                hostJpeg(o.toByteArray(), t);
            } else if (format == RGBA_8888) {
                ByteBuffer b = ByteBuffer.allocateDirect(px.length * 4);
                for (int p : px) b.put((byte) (p >> 16)).put((byte) (p >> 8)).put((byte) p).put((byte) (p >>> 24));
                put(new Picture(w, h, t, new Plane[] {new Plane(b, 0, px.length * 4, w * 4, 4)}));
            } else {
                hostYuv(nv12(px, w & ~1, h & ~1), w & ~1, h & ~1, t);
            }
        }
    }
    /** ARGB to NV12, BT.601. */
    private static byte[] nv12(int[] px, int w, int h) {
        byte[] o = new byte[w * h * 3 / 2];
        int n = w * h;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = px[y * w + x], r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
            o[y * w + x] = (byte) (((66 * r + 129 * g + 25 * b + 128) >> 8) + 16);
            if ((x & 1) == 0 && (y & 1) == 0) {
                int at = n + y / 2 * w + x;
                o[at] = (byte) (((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128);
                o[at + 1] = (byte) (((112 * r - 94 * g - 18 * b + 128) >> 8) + 128);
            }
        }
        return o;
    }
    private void put(Picture p) {
        OnImageAvailableListener l;
        Handler h;
        synchronized (queue) {
            if (closed) return;
            // A producer does not wait for the app: the oldest unread picture makes room.
            while (!queue.isEmpty() && queue.size() + acquired >= max) queue.pollFirst();
            if (queue.size() + acquired >= max) return;
            queue.addLast(p);
            l = listener;
            h = on;
        }
        if (l != null) h.post(() -> { if (!closed) l.onImageAvailable(this); });
    }
    private static final class Plane extends Image.Plane {
        private final ByteBuffer buffer;
        private final int row, pixel;
        Plane(ByteBuffer b, int at, int length, int row, int pixel) {
            ByteBuffer d = b.duplicate();
            d.position(at).limit(at + length);
            buffer = d.slice();
            this.row = row;
            this.pixel = pixel;
        }
        public int getRowStride() { return row; }
        public int getPixelStride() { return pixel; }
        public ByteBuffer getBuffer() { return buffer; }
    }
    private final class Picture extends Image {
        private final int w, h;
        private long time;
        private final Plane[] planes;
        private boolean done;
        Picture(int w, int h, long t, Plane[] p) { this.w = w; this.h = h; time = t; planes = p; }
        public int getFormat() { return format; }
        public int getWidth() { return w; }
        public int getHeight() { return h; }
        public long getTimestamp() { return time; }
        @Override public void setTimestamp(long t) { time = t; }
        public Image.Plane[] getPlanes() { if (done) throw new IllegalStateException("Image is already closed"); return planes.clone(); }
        public void close() { synchronized (queue) { if (!done) { done = true; acquired--; } } }
    }
}
