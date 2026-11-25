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
    private Bitmap(int w, int h, int[] p) {
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("width and height must be > 0");
        this.w = w; this.h = h; px = p; capacity = p.length * 4;
        int n = id;
        CLEANER.register(this, () -> Native.freeImage(n));
    }
    static Bitmap of(int[] d) { return new Bitmap(d[0], d[1], java.util.Arrays.copyOfRange(d, 2, d.length)); }
    public static Bitmap createBitmap(int w, int h, Config c) { return new Bitmap(w, h, new int[w * h]); }
    public static Bitmap createBitmap(int[] p, int w, int h, Config c) { return new Bitmap(w, h, p.clone()); }
    public static Bitmap createBitmap(Bitmap s) { return s; }
    public static Bitmap createBitmap(Bitmap s, int x, int y, int w, int h) {
        s.sync();
        int[] p = new int[w * h];
        for (int j = 0; j < h; j++) System.arraycopy(s.px, (y + j) * s.w + x, p, j * w, w);
        return new Bitmap(w, h, p);
    }
    public static Bitmap createScaledBitmap(Bitmap s, int w, int h, boolean filter) {
        s.sync();
        int[] p = new int[w * h];
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) p[j * w + i] = s.px[j * s.h / h * s.w + i * s.w / w];
        return new Bitmap(w, h, p);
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
    int handle() { sync(); if (dirty) { Native.putImage(id, w, h, px); dirty = false; } return id; }
    public int getWidth() { return w; }
    public int getHeight() { return h; }
    public int getByteCount() { return w * h * 4; }
    public Config getConfig() { return Config.ARGB_8888; }
    public boolean isMutable() { return true; }
    public boolean hasAlpha() { return true; }
    public int getDensity() { return 160; }
    public int getPixel(int x, int y) { sync(); return px[y * w + x]; }
    public void setPixel(int x, int y, int c) { sync(); px[y * w + x] = c; dirty = true; }
    public void getPixels(int[] o, int off, int stride, int x, int y, int n, int m) { sync(); for (int j = 0; j < m; j++) System.arraycopy(px, (y + j) * w + x, o, off + j * stride, n); }
    public void setPixels(int[] s, int off, int stride, int x, int y, int n, int m) { sync(); for (int j = 0; j < m; j++) System.arraycopy(s, off + j * stride, px, (y + j) * w + x, n); dirty = true; }
    public void eraseColor(int c) { sync(); java.util.Arrays.fill(px, c); dirty = true; }
    public Bitmap copy(Config c, boolean m) { sync(); return new Bitmap(w, h, px.clone()); }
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
    /** Scales only; rotation and skew are ignored. */
    public static Bitmap createBitmap(Bitmap s, int x, int y, int w, int h, Matrix m, boolean f) {
        Bitmap b = x == 0 && y == 0 && w == s.w && h == s.h ? s : createBitmap(s, x, y, w, h);
        return m == null || m.isIdentity() ? b : createScaledBitmap(b, Math.max(1, Math.round(w * Math.abs(m.a == 0 ? 1 : m.a))), Math.max(1, Math.round(h * Math.abs(m.d == 0 ? 1 : m.d))), f);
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
    public int getGenerationId() { return id; }
    public byte[] getNinePatchChunk() { return null; }
    public int getScaledWidth(int d) { return w; }
    public int getScaledHeight(int d) { return h; }
    public boolean sameAs(Bitmap o) { return o != null && o.w == w && o.h == h && java.util.Arrays.equals(o.px, px); }
    public void copyPixelsFromBuffer(java.nio.Buffer b) { if (b instanceof java.nio.ByteBuffer x) { for (int i = 0; i < px.length; i++) { int r = x.get() & 255, g = x.get() & 255, l = x.get() & 255, a = x.get() & 255; px[i] = a << 24 | r << 16 | g << 8 | l; } } else if (b instanceof java.nio.IntBuffer x) x.get(px); dirty = true; }
}
