package android.graphics;

import dev.droine.host.Native;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicInteger;

/** ARGB bitmap. Pixels live in Java and are uploaded to the renderer when drawn. */
public final class Bitmap {
    public enum Config { ALPHA_8, RGB_565, ARGB_4444, ARGB_8888, RGBA_F16, HARDWARE }
    public enum CompressFormat { JPEG, PNG, WEBP, WEBP_LOSSY, WEBP_LOSSLESS }
    private static final AtomicInteger IDS = new AtomicInteger(1);
    private static final java.lang.ref.Cleaner CLEANER = java.lang.ref.Cleaner.create();
    private final int id = IDS.getAndIncrement();
    private int w, h, capacity;
    private int[] px;
    private boolean dirty = true, recycled;
    private static int[] room(int w, int h) {
        if ((long) w * h * 4 > Integer.MAX_VALUE) throw new OutOfMemoryError("bitmap of " + w + " by " + h);
        return new int[w * h];
    }
    private Config config = Config.ARGB_8888;
    private int generation = id;
    /** Other formats than a mask are kept in full colour. */
    private Bitmap as(Config c) { if (c == Config.ALPHA_8) config = c; return this; }
    private Bitmap(int w, int h, int[] p) {
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("width and height must be > 0");
        if (p.length < (long) w * h) throw new ArrayIndexOutOfBoundsException();
        this.w = w; this.h = h; px = p; capacity = p.length * 4;
        int n = id;
        CLEANER.register(this, () -> Native.freeImage(n));
    }
    /** Pixels decoded for this bitmap alone, kept without a copy. */
    static Bitmap wrap(int w, int h, int[] p) { return new Bitmap(w, h, p); }
    public static Bitmap createBitmap(int w, int h, Config c) { if (w <= 0 || h <= 0) throw new IllegalArgumentException("width and height must be > 0"); return new Bitmap(w, h, room(w, h)).as(c); }
    public static Bitmap createBitmap(int[] p, int w, int h, Config c) { return new Bitmap(w, h, p.clone()); }
    public static Bitmap createBitmap(Bitmap s) { return s; }
    public static Bitmap createBitmap(Bitmap s, int x, int y, int w, int h) {
        s.sync();
        int[] p = new int[w * h];
        for (int j = 0; j < h; j++) System.arraycopy(s.px, (y + j) * s.w + x, p, j * w, w);
        return new Bitmap(w, h, p);
    }
    public static Bitmap createScaledBitmap(Bitmap s, int w, int h, boolean filter) {
        if (w == s.w && h == s.h) return s;
        s.sync();
        int[] p = new int[w * h];
        // Averages when shrinking, so that thin shapes stay.
        boolean shrink = filter && (w < s.w || h < s.h);
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
            int x0 = (int) ((long) i * s.w / w), y0 = (int) ((long) j * s.h / h);
            if (!shrink) { p[j * w + i] = s.px[y0 * s.w + x0]; continue; }
            int x1 = Math.max(x0 + 1, (int) ((long) (i + 1) * s.w / w)), y1 = Math.max(y0 + 1, (int) ((long) (j + 1) * s.h / h));
            long a = 0, r = 0, g = 0, b = 0;
            for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
                int c = s.px[y * s.w + x], k = c >>> 24;
                a += k;
                r += (long) (c >>> 16 & 255) * k;
                g += (long) (c >>> 8 & 255) * k;
                b += (long) (c & 255) * k;
            }
            if (a > 0) p[j * w + i] = (int) (a / ((x1 - x0) * (y1 - y0))) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
        }
        return new Bitmap(w, h, p).as(s.config);
    }
    private long locked;
    private int locks;
    /** Host hooks of native code: a lock gives it a copy, the last unlock takes it back. */
    public synchronized long hostLocked() { return locked; }
    public synchronized void hostLock(long p) { locked = p; locks++; }
    public synchronized long hostUnlock() {
        if (locks == 0 || --locks > 0) return 0;
        long p = locked;
        locked = 0;
        return p;
    }
    public int[] hostPixels() { sync(); return px; }
    public void hostPixels(int[] p) { if (p.length == w * h) { px = p; dirty = true; } }
    private Canvas canvas;
    void drawnBy(Canvas c) { if (canvas != null && canvas != c) sync(); canvas = c; }
    /** Applies recorded drawing. Unbalanced saves are kept open by not flushing between them. */
    void sync() {
        Canvas c = canvas;
        if (c == null) return;
        canvas = null;
        byte[] l = c.take();
        canvas = null;
        if (l.length > 0) { Native.rasterize(l, w, h, px); dirty = true; }
    }
    /** Renderer handle, uploading changed pixels first. */
    int handle() { sync(); if (dirty) { Native.putImage(id, w, h, px); dirty = false; generation = IDS.getAndIncrement(); } return id; }
    public int getWidth() { return w; }
    public int getHeight() { return h; }
    public int getByteCount() { return w * h * 4; }
    public Config getConfig() { return config; }
    public boolean isMutable() { return true; }
    public boolean hasAlpha() { return true; }
    public int getDensity() { return 160; }
    public int getPixel(int x, int y) { sync(); return px[y * w + x]; }
    public void setPixel(int x, int y, int c) { sync(); px[y * w + x] = c; dirty = true; }
    public void getPixels(int[] o, int off, int stride, int x, int y, int n, int m) { sync(); for (int j = 0; j < m; j++) System.arraycopy(px, (y + j) * w + x, o, off + j * stride, n); }
    public void setPixels(int[] s, int off, int stride, int x, int y, int n, int m) { sync(); for (int j = 0; j < m; j++) System.arraycopy(s, off + j * stride, px, (y + j) * w + x, n); dirty = true; }
    public void eraseColor(int c) { sync(); java.util.Arrays.fill(px, c); dirty = true; }
    public Bitmap copy(Config c, boolean m) { sync(); return new Bitmap(w, h, px.clone()).as(c); }
    public void recycle() { recycled = true; }
    public boolean isRecycled() { return recycled; }
    public boolean compress(CompressFormat f, int q, OutputStream o) {
        if (q < 0 || q > 100) throw new IllegalArgumentException("quality must be 0..100");
        sync();
        byte[] b = Native.encodeImage(w, h, px, Math.min(2, f.ordinal()), q);
        if (b == null) return false;
        try {
            o.write(b);
            return true;
        } catch (java.io.IOException e) {
            return false;
        }
    }
    public static Bitmap createBitmap(int w, int h, Config c, boolean alpha) { return createBitmap(w, h, c); }
    public static Bitmap createBitmap(android.util.DisplayMetrics m, int w, int h, Config c) { return createBitmap(w, h, c); }
    public static Bitmap createBitmap(int[] p, int off, int stride, int w, int h, Config c) { int[] o = new int[w * h]; for (int j = 0; j < h; j++) System.arraycopy(p, off + j * stride, o, j * w, w); return new Bitmap(w, h, o); }
    public static Bitmap createBitmap(Bitmap s, int x, int y, int w, int h, Matrix m, boolean f) {
        Bitmap b = x == 0 && y == 0 && w == s.w && h == s.h ? s : createBitmap(s, x, y, w, h);
        if (m == null || m.isIdentity()) return b;
        RectF r = new RectF(0, 0, w, h);
        m.mapRect(r);
        int nw = Math.max(1, Math.round(r.width())), nh = Math.max(1, Math.round(r.height()));
        if (m.b == 0 && m.c == 0 && m.a > 0 && m.d > 0) return createScaledBitmap(b, nw, nh, f);
        Bitmap o = createBitmap(nw, nh, b.config);
        Canvas c = new Canvas(o);
        c.translate(-r.left, -r.top);
        c.concat(m);
        c.drawBitmap(b, 0, 0, null);
        o.sync();
        return o;
    }
    public int getAllocationByteCount() { return capacity; }
    /** Changes the size; the pixels are undefined afterwards, as on Android. */
    public void reconfigure(int nw, int nh, Config c) { take(nw, nh, new int[nw * nh]); }
    public void setWidth(int n) { reconfigure(n, h, null); }
    public void setHeight(int n) { reconfigure(w, n, null); }
    public void setConfig(Config c) {}
    /** Host hook: becomes another bitmap's content. */
    Bitmap take(int nw, int nh, int[] p) {
        if (nw <= 0 || nh <= 0) throw new IllegalArgumentException("width and height must be > 0");
        sync();
        w = nw;
        h = nh;
        px = p;
        capacity = Math.max(capacity, p.length * 4);
        dirty = true;
        return this;
    }
    Bitmap into(Bitmap o) { sync(); return o.take(w, h, px); }
    public int getRowBytes() { return w * 4; }
    public void setDensity(int d) {}
    public void setHasAlpha(boolean b) {}
    public static Bitmap createBitmap(int w, int h, Config c, boolean alpha, ColorSpace s) { return createBitmap(w, h, c); }
    public static Bitmap createBitmap(android.util.DisplayMetrics m, int w, int h, Config c, boolean alpha, ColorSpace s) { return createBitmap(w, h, c); }
    public static Bitmap createBitmap(android.util.DisplayMetrics m, int[] p, int w, int h, Config c) { return createBitmap(p, w, h, c); }
    public static Bitmap createBitmap(android.util.DisplayMetrics m, int[] p, int off, int stride, int w, int h, Config c) { return createBitmap(p, off, stride, w, h, c); }
    public Bitmap asShared() { return this; }
    public ColorSpace getColorSpace() { return ColorSpace.get(ColorSpace.Named.SRGB); }
    public void setColorSpace(ColorSpace s) {}
    public void prepareToDraw() {}
    public boolean isPremultiplied() { return true; }
    public int getGenerationId() { sync(); if (dirty) handle(); return generation; }
    public byte[] getNinePatchChunk() { return null; }
    public int getScaledWidth(int d) { return w; }
    public int getScaledHeight(int d) { return h; }
    public boolean sameAs(Bitmap o) { return o != null && o.w == w && o.h == h && java.util.Arrays.equals(o.px, px); }
    /** Buffers hold premultiplied RGBA bytes, or one byte per pixel of a mask. */
    public void copyPixelsFromBuffer(java.nio.Buffer o) {
        sync();
        java.nio.ByteBuffer t = o instanceof java.nio.ByteBuffer x ? x : java.nio.ByteBuffer.allocate(px.length * 4).order(java.nio.ByteOrder.nativeOrder());
        if (o instanceof java.nio.IntBuffer x) { int[] v = new int[px.length]; x.get(v); t.asIntBuffer().put(v); }
        else if (o instanceof java.nio.ShortBuffer x) { short[] v = new short[px.length * 2]; x.get(v); t.asShortBuffer().put(v); }
        for (int i = 0; i < px.length; i++) {
            if (config == Config.ALPHA_8) { px[i] = t.get() << 24; continue; }
            int r = t.get() & 255, g = t.get() & 255, l = t.get() & 255, a = t.get() & 255;
            if (a != 0 && a != 255) { r = Math.min(255, r * 255 / a); g = Math.min(255, g * 255 / a); l = Math.min(255, l * 255 / a); }
            px[i] = a << 24 | r << 16 | g << 8 | l;
        }
        dirty = true;
    }
    public void copyPixelsToBuffer(java.nio.Buffer o) {
        sync();
        java.nio.ByteBuffer t = o instanceof java.nio.ByteBuffer x ? x : java.nio.ByteBuffer.allocate(px.length * 4).order(java.nio.ByteOrder.nativeOrder());
        for (int c : px) {
            int a = c >>> 24;
            if (config == Config.ALPHA_8) { t.put((byte) a); continue; }
            t.put((byte) ((c >>> 16 & 255) * a / 255)).put((byte) ((c >>> 8 & 255) * a / 255)).put((byte) ((c & 255) * a / 255)).put((byte) a);
        }
        if (o instanceof java.nio.IntBuffer x) x.put(t.flip().order(java.nio.ByteOrder.nativeOrder()).asIntBuffer());
        else if (o instanceof java.nio.ShortBuffer x) x.put(t.flip().order(java.nio.ByteOrder.nativeOrder()).asShortBuffer());
    }
    public Bitmap extractAlpha() { return copy(Config.ALPHA_8, true); }
    public Bitmap extractAlpha(Paint p, int[] xy) { if (xy != null) xy[0] = xy[1] = 0; return extractAlpha(); }
}
