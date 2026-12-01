package android.graphics;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;

/** Records a display list for the host renderer. */
public class Canvas {
    private ByteBuffer b = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN);
    private int w, h, saves;
    private Matrix m = new Matrix();
    private final ArrayDeque<Object[]> stack = new ArrayDeque<>();
    /** Device-space clip, used for quickReject. */
    private RectF clip = new RectF();
    public Canvas() {}
    public Canvas(Bitmap x) { setBitmap(x); }
    private Bitmap target;
    /** Drawing is recorded and applied when the bitmap is next read or shown. */
    public void setBitmap(Bitmap x) {
        target = x;
        b.clear();
        stack.clear();
        saves = 0;
        m = new Matrix();
        if (x == null) return;
        w = x.getWidth();
        h = x.getHeight();
        clip.set(0, 0, w, h);
        x.drawnBy(this);
    }
    /** Takes what was recorded since the last call. State set up before is replayed. */
    byte[] take() {
        byte[] r = finish();
        b.clear();
        if (stack.isEmpty()) {
            if (!m.isIdentity()) { Matrix k = m; m = new Matrix(); concat(k); }
        }
        return r;
    }
    /** Host hook: starts a frame. */
    public void begin(int w, int h) { this.w = w; this.h = h; clip.set(0, 0, w, h); drawColor(0xff000000); }
    /** Host hook: returns the recorded list. */
    public byte[] finish() { byte[] r = new byte[b.position()]; System.arraycopy(b.array(), 0, r, 0, r.length); return r; }
    final void size(int w, int h) { this.w = w; this.h = h; clip.set(0, 0, w, h); }
    /** Adds operations recorded elsewhere. */
    final void append(byte[] l, int from, int n) {
        if (n <= 0) return;
        // Parts between nested nodes are only balanced together, so they go in as they are.
        if (target != null) target.drawnBy(this);
        if (b.remaining() < n + 80) { ByteBuffer x = ByteBuffer.allocate(b.capacity() * 2 + n).order(ByteOrder.LITTLE_ENDIAN); b.flip(); x.put(b); b = x; }
        b.put(l, from, n);
    }
    public void drawRenderNode(RenderNode n) { n.draw(this); }
    private ByteBuffer op(int o, int room) {
        if (target != null) target.drawnBy(this);
        if (b.remaining() < room + 80) { ByteBuffer n = ByteBuffer.allocate(b.capacity() * 2 + room).order(ByteOrder.LITTLE_ENDIAN); b.flip(); n.put(b); b = n; }
        return b.put((byte) o);
    }
    private ByteBuffer rect(int o, float l, float t, float r, float m, int extra) { return op(o, 64 + extra).putFloat(l).putFloat(t).putFloat(r).putFloat(m); }
    private static Shader shader(Paint p) {
        Shader s = p.getShader();
        while (s instanceof ComposeShader c) s = c.a;
        return s;
    }
    /** Room for the shader. A bitmap goes to the renderer before its shader is written. */
    private static int extra(Paint p) {
        Shader s = shader(p);
        if (s instanceof BitmapShader b) b.bitmap.handle();
        return s instanceof LinearGradient g ? 64 + g.colors.length * 8 : s instanceof RadialGradient r ? 64 + r.colors.length * 8 : s instanceof SweepGradient w ? 64 + w.colors.length * 8 : 64;
    }
    private void stops(int[] c, float[] pos) {
        b.putInt(c.length);
        for (int i = 0; i < c.length; i++) b.putInt(c[i]).putFloat(pos[i]);
    }
    private static byte tile(Shader.TileMode t) { return (byte) (t == null ? 0 : t.ordinal()); }
    /** Colour, style, blend mode, stroke width, then the shader: kind, matrix, tile mode and its own values. */
    private void paint(Paint p) {
        b.putInt(p.filtered()).put((byte) p.getStyle().ordinal()).put(p.mode()).putFloat(p.getStrokeWidth());
        Shader s = shader(p);
        int kind = s instanceof LinearGradient ? 1 : s instanceof RadialGradient ? 2 : s instanceof SweepGradient ? 3 : s instanceof BitmapShader ? 4 : 0;
        b.put((byte) kind);
        if (kind == 0) return;
        Matrix k = s.local();
        b.putFloat(k.a).putFloat(k.b).putFloat(k.c).putFloat(k.d).putFloat(k.e).putFloat(k.f);
        if (s instanceof LinearGradient g) {
            b.put(tile(g.tile)).putFloat(g.x0).putFloat(g.y0).putFloat(g.x1).putFloat(g.y1);
            stops(g.colors, g.pos);
        } else if (s instanceof RadialGradient g) {
            b.put(tile(g.tile)).putFloat(g.x).putFloat(g.y).putFloat(g.r);
            stops(g.colors, g.pos);
        } else if (s instanceof SweepGradient g) {
            b.put((byte) 0).putFloat(g.x).putFloat(g.y);
            stops(g.colors, g.pos);
        } else if (s instanceof BitmapShader x) b.put(tile(x.tx)).putInt(x.bitmap.handle());
    }
    public int getWidth() { return w; }
    public int getHeight() { return h; }
    public boolean isHardwareAccelerated() { return false; }
    public int getSaveCount() { return saves + 1; }
    public int save() { op(1, 0); stack.push(new Object[] {new Matrix(m), new RectF(clip)}); return ++saves; }
    public int saveLayer(RectF r, Paint p) { return layer(p); }
    private int layer(Paint p) {
        op(16, 5).putFloat(p == null ? 1 : p.getAlpha() / 255f).put(p == null ? (byte) 3 : p.mode());
        stack.push(new Object[] {new Matrix(m), new RectF(clip)});
        return ++saves;
    }
    /** Host hook: scales the opacity of what follows, until the matching restore. */
    public void opacity(float a) { if (a < 1) op(14, 4).putFloat(a); }
    public int saveLayerAlpha(float l, float t, float r, float bt, int a) { int n = save(); opacity(a / 255f); return n; }
    public void restore() {
        if (saves == 0) throw new IllegalStateException("Underflow in restore - more restores than saves");
        op(2, 0);
        Object[] s = stack.pop();
        m = (Matrix) s[0];
        clip = (RectF) s[1];
        saves--;
    }
    public void restoreToCount(int n) { while (saves >= n && saves > 0) restore(); }
    public void concat(Matrix x) { op(3, 24).putFloat(x.a).putFloat(x.b).putFloat(x.c).putFloat(x.d).putFloat(x.e).putFloat(x.f); m.preConcat(x); }
    public void translate(float x, float y) { if (x != 0 || y != 0) concat(Matrix.of(1, 0, 0, 1, x, y)); }
    public void scale(float x, float y) { concat(Matrix.of(x, 0, 0, y, 0, 0)); }
    public void scale(float x, float y, float px, float py) { translate(px, py); scale(x, y); translate(-px, -py); }
    public void rotate(float d) { concat(Matrix.rot(d)); }
    public void rotate(float d, float px, float py) { translate(px, py); rotate(d); translate(-px, -py); }
    public void skew(float x, float y) { concat(Matrix.of(1, y, x, 1, 0, 0)); }
    private RectF device(float l, float t, float r, float bt) {
        float[] p = {l, t, r, t, r, bt, l, bt};
        m.mapPoints(p);
        return new RectF(Math.min(Math.min(p[0], p[2]), Math.min(p[4], p[6])), Math.min(Math.min(p[1], p[3]), Math.min(p[5], p[7])),
            Math.max(Math.max(p[0], p[2]), Math.max(p[4], p[6])), Math.max(Math.max(p[1], p[3]), Math.max(p[5], p[7])));
    }
    public boolean clipRect(float l, float t, float r, float bt) {
        rect(4, l, t, r, bt, 0);
        if (!clip.intersect(device(l, t, r, bt))) clip.set(0, 0, 0, 0);
        return !clip.isEmpty();
    }
    public boolean clipRect(int l, int t, int r, int bt) { return clipRect((float) l, t, r, bt); }
    public boolean clipRect(Rect r) { return clipRect(r.left, r.top, r.right, r.bottom); }
    public boolean clipRect(RectF r) { return clipRect(r.left, r.top, r.right, r.bottom); }
    public boolean clipPath(Path p) { byte[] d = p.data(); op(13, d.length).put(d); return true; }
    public boolean quickReject(float l, float t, float r, float bt) { return !RectF.intersects(clip, device(l, t, r, bt)); }
    public boolean getClipBounds(Rect r) {
        Matrix inv = new Matrix();
        if (clip.isEmpty() || !m.invert(inv)) { r.setEmpty(); return false; }
        float[] p = {clip.left, clip.top, clip.right, clip.bottom};
        inv.mapPoints(p);
        r.set((int) Math.floor(Math.min(p[0], p[2])), (int) Math.floor(Math.min(p[1], p[3])), (int) Math.ceil(Math.max(p[0], p[2])), (int) Math.ceil(Math.max(p[1], p[3])));
        return true;
    }
    public Rect getClipBounds() { Rect r = new Rect(); getClipBounds(r); return r; }
    public void drawColor(int c) {
        if (m.isIdentity() && c >>> 24 == 255 && clip.width() >= w && clip.height() >= h) { op(12, 4).putInt(c); return; }
        Paint p = new Paint();
        p.setColor(c);
        Rect r = getClipBounds();
        if (!r.isEmpty()) drawRect(r, p);
    }
    public void drawARGB(int a, int r, int g, int bl) { drawColor(Color.argb(a, r, g, bl)); }
    public void drawRGB(int r, int g, int bl) { drawColor(Color.rgb(r, g, bl)); }
    public void drawPaint(Paint p) { drawRect(getClipBounds(), p); }
    public void drawRect(float l, float t, float r, float bt, Paint p) { rect(5, l, t, r, bt, extra(p)); paint(p); }
    public void drawRect(Rect r, Paint p) { drawRect(r.left, r.top, r.right, r.bottom, p); }
    public void drawRect(RectF r, Paint p) { drawRect(r.left, r.top, r.right, r.bottom, p); }
    public void drawRoundRect(float l, float t, float r, float bt, float rx, float ry, Paint p) { rect(6, l, t, r, bt, extra(p)).putFloat(rx).putFloat(ry); paint(p); }
    public void drawRoundRect(RectF r, float rx, float ry, Paint p) { drawRoundRect(r.left, r.top, r.right, r.bottom, rx, ry, p); }
    public void drawOval(float l, float t, float r, float bt, Paint p) { rect(7, l, t, r, bt, extra(p)); paint(p); }
    public void drawOval(RectF r, Paint p) { drawOval(r.left, r.top, r.right, r.bottom, p); }
    public void drawCircle(float x, float y, float r, Paint p) { drawOval(x - r, y - r, x + r, y + r, p); }
    public void drawArc(RectF r, float s, float a, boolean center, Paint p) {
        Path q = new Path();
        if (center) q.moveTo(r.centerX(), r.centerY());
        q.arcTo(r, s, a, !center);
        if (center) q.close();
        drawPath(q, p);
    }
    public void drawArc(float l, float t, float r, float bt, float s, float a, boolean c, Paint p) { drawArc(new RectF(l, t, r, bt), s, a, c, p); }
    public void drawLine(float x0, float y0, float x1, float y1, Paint p) {
        Path q = new Path();
        q.moveTo(x0, y0);
        q.lineTo(x1, y1);
        Paint s = new Paint(p);
        s.setStyle(Paint.Style.STROKE);
        drawPath(q, s);
    }
    public void drawLines(float[] v, Paint p) { for (int i = 0; i + 3 < v.length; i += 4) drawLine(v[i], v[i + 1], v[i + 2], v[i + 3], p); }
    public void drawPoint(float x, float y, Paint p) { float r = Math.max(1, p.getStrokeWidth()) / 2; Paint f = new Paint(p); f.setStyle(Paint.Style.FILL); drawRect(x - r, y - r, x + r, y + r, f); }
    public void drawPath(Path q, Paint p) { byte[] d = q.data(); op(q.evenOdd() ? 15 : 9, d.length + 64 + extra(p)).put(d); paint(p); }
    public void drawText(String s, float x, float y, Paint p) {
        if (s.isEmpty()) return;
        if (p.getTextAlign() != Paint.Align.LEFT) x -= p.measureText(s) / (p.getTextAlign() == Paint.Align.CENTER ? 2 : 1);
        byte[] u = s.getBytes(StandardCharsets.UTF_8);
        op(10, u.length + 32).putFloat(x).putFloat(y).putFloat(p.getTextSize()).putInt(p.fontFlags()).putInt(p.filtered()).putInt(u.length).put(u);
    }
    public void drawText(String s, int b0, int e, float x, float y, Paint p) { drawText(s.substring(b0, e), x, y, p); }
    public void drawText(CharSequence s, int b0, int e, float x, float y, Paint p) { drawText(s.subSequence(b0, e).toString(), x, y, p); }
    public void drawText(char[] c, int off, int n, float x, float y, Paint p) { drawText(new String(c, off, n), x, y, p); }
    public void drawBitmap(Bitmap i, float x, float y, Paint p) { drawBitmap(i, null, new RectF(x, y, x + i.getWidth(), y + i.getHeight()), p); }
    public void drawBitmap(Bitmap i, Rect s, Rect d, Paint p) { drawBitmap(i, s, new RectF(d), p); }
    public void drawBitmap(Bitmap i, Rect s, RectF d, Paint p) {
        int id = i.handle();
        boolean mask = i.getConfig() == Bitmap.Config.ALPHA_8;
        float[] k = p == null || p.getColorFilter() == null || mask ? null : p.getColorFilter().matrix();
        if (k != null) { op(18, 80); for (int n = 0; n < 20; n++) b.putFloat(k[n]); }
        op(11, 64).putInt(id);
        if (s == null) b.putFloat(0).putFloat(0).putFloat(i.getWidth()).putFloat(i.getHeight());
        else b.putFloat(s.left).putFloat(s.top).putFloat(s.right).putFloat(s.bottom);
        b.putFloat(d.left).putFloat(d.top).putFloat(d.right).putFloat(d.bottom).putFloat(p == null ? 1 : p.getAlpha() / 255f).putInt(mask ? (p == null ? 0xff000000 : p.filtered() | 0xff000000) : p != null && p.getColorFilter() != null && p.getColorFilter().tint() instanceof PorterDuffColorFilter f && f.covers() ? f.getColor() : 0).put(p == null ? (byte) 3 : p.mode());
    }
    public void drawBitmap(Bitmap i, Matrix x, Paint p) { save(); concat(x); drawBitmap(i, 0, 0, p); restore(); }
    public int getDensity() { return 160; }
    public int getMaximumBitmapWidth() { return 16384; }
    public int getMaximumBitmapHeight() { return 16384; }
    public Matrix getMatrix() { return new Matrix(m); }
    public void getMatrix(Matrix o) { o.set(m); }
    public void setMatrix(Matrix x) { Matrix inv = new Matrix(); if (m.invert(inv)) concat(inv); if (x != null) concat(x); }
    public boolean quickReject(RectF r) { return quickReject(r.left, r.top, r.right, r.bottom); }
    public boolean quickReject(Path p) { return false; }
    public int saveLayer(float l, float t, float r, float b, Paint p) { return layer(p); }
    public int saveLayer(float l, float t, float r, float b, Paint p, int f) { return layer(p); }
    public int saveLayer(RectF r, Paint p, int f) { return layer(p); }
    public int saveLayerAlpha(RectF r, int a) { return saveLayerAlpha(0, 0, 0, 0, a); }
    public int saveLayerAlpha(RectF r, int a, int f) { return saveLayerAlpha(0, 0, 0, 0, a); }
    public int saveLayerAlpha(float l, float t, float r, float b, int a, int f) { return saveLayerAlpha(0, 0, 0, 0, a); }
    public void drawColor(int c, PorterDuff.Mode mode) {
        if (mode == PorterDuff.Mode.SRC_OVER) { drawColor(c); return; }
        Paint p = new Paint();
        p.setColor(c);
        p.setXfermode(new PorterDuffXfermode(mode));
        Rect r = getClipBounds();
        if (!r.isEmpty()) drawRect(r, p);
    }
    public void drawPoints(float[] v, Paint p) { for (int i = 0; i + 1 < v.length; i += 2) drawPoint(v[i], v[i + 1], p); }
    public void drawLines(float[] v, int off, int n, Paint p) { for (int i = off; i + 3 < off + n; i += 4) drawLine(v[i], v[i + 1], v[i + 2], v[i + 3], p); }
    public void drawTextRun(CharSequence s, int b0, int e, int cs, int ce, float x, float y, boolean rtl, Paint p) { drawText(s, b0, e, x, y, p); }
    public void drawTextRun(char[] s, int i, int n, int ci, int cn, float x, float y, boolean rtl, Paint p) { drawText(s, i, n, x, y, p); }
    public void drawDoubleRoundRect(RectF o, float ox, float oy, RectF i, float ix, float iy, Paint p) { Paint s = new Paint(p); s.setStyle(Paint.Style.STROKE); float w = i.left - o.left; s.setStrokeWidth(w); RectF r = new RectF(o); r.inset(w / 2, w / 2); drawRoundRect(r, ox - w / 2, oy - w / 2, s); }
    public boolean clipRect(RectF r, Region.Op o) { return clipRect(r); }
    public boolean clipRect(Rect r, Region.Op o) { return clipRect(r); }
    public boolean clipRect(float l, float t, float r, float m, Region.Op o) { return clipRect(l, t, r, m); }
    public boolean clipPath(Path p, Region.Op o) {
        if (o != Region.Op.DIFFERENCE) return clipPath(p);
        return clipOutPath(p);
    }
    public boolean clipOutPath(Path p) {
        Rect b0 = getClipBounds();
        Path q = new Path();
        q.addRect(b0.left, b0.top, b0.right, b0.bottom, Path.Direction.CW);
        q.addPath(p);
        q.setFillType(Path.FillType.EVEN_ODD);
        byte[] d = q.data();
        op(17, d.length).put(d);
        return true;
    }
    public boolean clipOutRect(float l, float t, float r, float m) { Path p = new Path(); p.addRect(l, t, r, m, Path.Direction.CW); return clipOutPath(p); }
    public boolean clipOutRect(int l, int t, int r, int m) { return clipOutRect((float) l, t, r, m); }
    public boolean clipOutRect(Rect r) { return clipOutRect(r.left, r.top, r.right, r.bottom); }
    public boolean clipOutRect(RectF r) { return clipOutRect(r.left, r.top, r.right, r.bottom); }
    public boolean quickReject(float l, float t, float r, float m, EdgeType e) { return quickReject(l, t, r, m); }
    public boolean quickReject(RectF r, EdgeType e) { return quickReject(r); }
    public enum EdgeType { BW, AA }
    public void drawPicture(Picture p) { p.draw(this); }
    public void drawPicture(Picture p, RectF dst) {
        save();
        translate(dst.left, dst.top);
        if (p.getWidth() > 0 && p.getHeight() > 0) scale(dst.width() / p.getWidth(), dst.height() / p.getHeight());
        p.draw(this);
        restore();
    }
    public void drawPicture(Picture p, Rect dst) { drawPicture(p, new RectF(dst)); }
}
