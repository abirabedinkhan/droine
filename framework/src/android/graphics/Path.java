package android.graphics;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class Path {
    public enum Direction { CW, CCW }
    public enum FillType { WINDING, EVEN_ODD, INVERSE_WINDING, INVERSE_EVEN_ODD }
    private static final float K = 0.552285f;
    private ByteBuffer b = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN);
    private int count;
    private float x, y;
    private boolean open;
    private final RectF box = new RectF();
    public Path() {}
    public Path(Path p) { set(p); }
    public void set(Path p) { reset(); addPath(p); }
    public void reset() { b.clear(); count = 0; open = false; box.set(0, 0, 0, 0); x = y = 0; }
    public void rewind() { reset(); }
    public boolean isEmpty() { return count == 0; }
    public void setFillType(FillType t) { fillType = t; }
    boolean evenOdd() { return fillType == FillType.EVEN_ODD; }
    byte[] data() { byte[] r = new byte[b.position() + 4]; ByteBuffer o = ByteBuffer.wrap(r).order(ByteOrder.LITTLE_ENDIAN); o.putInt(count); o.put(b.array(), 0, b.position()); return r; }
    private void verb(int v, float... f) {
        if (b.remaining() < 32) { ByteBuffer n = ByteBuffer.allocate(b.capacity() * 2).order(ByteOrder.LITTLE_ENDIAN); b.flip(); n.put(b); b = n; }
        b.put((byte) v);
        for (float p : f) b.putFloat(p);
        for (int i = 0; i + 1 < f.length; i += 2) {
            if (count == 0 && i == 0) box.set(f[0], f[1], f[0], f[1]);
            box.set(Math.min(box.left, f[i]), Math.min(box.top, f[i + 1]), Math.max(box.right, f[i]), Math.max(box.bottom, f[i + 1]));
        }
        count++;
        if (f.length > 1) { x = f[f.length - 2]; y = f[f.length - 1]; }
        open = v != 4;
    }
    private void begin() { if (!open) verb(0, x, y); }
    public void moveTo(float x, float y) { verb(0, x, y); }
    public void rMoveTo(float dx, float dy) { verb(0, x + dx, y + dy); }
    public void lineTo(float x, float y) { begin(); verb(1, x, y); }
    public void rLineTo(float dx, float dy) { lineTo(x + dx, y + dy); }
    public void quadTo(float a, float c, float d, float e) { begin(); verb(2, a, c, d, e); }
    public void rQuadTo(float a, float c, float d, float e) { quadTo(x + a, y + c, x + d, y + e); }
    public void cubicTo(float a, float c, float d, float e, float f, float g) { begin(); verb(3, a, c, d, e, f, g); }
    public void close() { if (count > 0) verb(4); }
    public void addRect(RectF r, Direction d) { addRect(r.left, r.top, r.right, r.bottom, d); }
    public void addRect(float l, float t, float r, float m, Direction d) {
        verb(0, l, t);
        if (d == Direction.CW) { verb(1, r, t); verb(1, r, m); verb(1, l, m); } else { verb(1, l, m); verb(1, r, m); verb(1, r, t); }
        verb(4);
    }
    public void addCircle(float cx, float cy, float r, Direction d) { addOval(new RectF(cx - r, cy - r, cx + r, cy + r), d); }
    public void addOval(RectF r, Direction d) { addArc(r, 0, d == Direction.CW ? 360 : -360); verb(4); }
    public void addRoundRect(RectF r, float rx, float ry, Direction d) {
        float a = Math.min(rx, r.width() / 2), c = Math.min(ry, r.height() / 2);
        verb(0, r.left + a, r.top);
        verb(1, r.right - a, r.top);
        verb(3, r.right - a + a * K, r.top, r.right, r.top + c - c * K, r.right, r.top + c);
        verb(1, r.right, r.bottom - c);
        verb(3, r.right, r.bottom - c + c * K, r.right - a + a * K, r.bottom, r.right - a, r.bottom);
        verb(1, r.left + a, r.bottom);
        verb(3, r.left + a - a * K, r.bottom, r.left, r.bottom - c + c * K, r.left, r.bottom - c);
        verb(1, r.left, r.top + c);
        verb(3, r.left, r.top + c - c * K, r.left + a - a * K, r.top, r.left + a, r.top);
        verb(4);
    }
    public void addArc(RectF r, float start, float sweep) { arc(r, start, sweep, true); }
    public void arcTo(RectF r, float start, float sweep) { arc(r, start, sweep, false); }
    public void arcTo(RectF r, float start, float sweep, boolean move) { arc(r, start, sweep, move); }
    private void arc(RectF r, float start, float sweep, boolean move) {
        float cx = r.centerX(), cy = r.centerY(), rx = r.width() / 2, ry = r.height() / 2;
        int n = Math.max(1, (int) Math.ceil(Math.abs(sweep) / 90));
        double t = Math.toRadians(start), s = Math.toRadians(sweep) / n, k = 4.0 / 3 * Math.tan(s / 4);
        float px = (float) (cx + rx * Math.cos(t)), py = (float) (cy + ry * Math.sin(t));
        if (move || count == 0) verb(0, px, py); else lineTo(px, py);
        for (int i = 0; i < n; i++, t += s) {
            double c0 = Math.cos(t), s0 = Math.sin(t), c1 = Math.cos(t + s), s1 = Math.sin(t + s);
            verb(3, (float) (cx + rx * (c0 - k * s0)), (float) (cy + ry * (s0 + k * c0)), (float) (cx + rx * (c1 + k * s1)), (float) (cy + ry * (s1 - k * c1)), (float) (cx + rx * c1), (float) (cy + ry * s1));
        }
    }
    public void addPath(Path p) { transformInto(p, new Matrix()); }
    public void addPath(Path p, float dx, float dy) { transformInto(p, Matrix.of(1, 0, 0, 1, dx, dy)); }
    public void transform(Matrix m) { Path c = new Path(this); reset(); transformInto(c, m); }
    public void transform(Matrix m, Path out) { out.reset(); out.transformInto(this, m); }
    public void offset(float dx, float dy) { transform(Matrix.of(1, 0, 0, 1, dx, dy)); }
    private void transformInto(Path p, Matrix m) {
        ByteBuffer s = ByteBuffer.wrap(p.b.array(), 0, p.b.position()).order(ByteOrder.LITTLE_ENDIAN);
        while (s.hasRemaining()) {
            int v = s.get();
            float[] f = new float[new int[] {2, 2, 4, 6, 0}[v]];
            for (int i = 0; i < f.length; i++) f[i] = s.getFloat();
            m.mapPoints(f);
            verb(v, f);
        }
    }
    public void computeBounds(RectF r, boolean exact) { r.set(box); }
    private FillType fillType = FillType.WINDING;
    public FillType getFillType() { return fillType; }
    public void addPath(Path p, Matrix m) { transformInto(p, m); }
    public void addRoundRect(float l, float t, float r, float b, float rx, float ry, Direction d) { addRoundRect(new RectF(l, t, r, b), rx, ry, d); }
    /** Four corner radii, clockwise from the top left. */
    public void addRoundRect(RectF r, float[] q, Direction d) {
        verb(0, r.left + q[0], r.top);
        verb(1, r.right - q[2], r.top);
        verb(3, r.right - q[2] * (1 - K), r.top, r.right, r.top + q[3] * (1 - K), r.right, r.top + q[3]);
        verb(1, r.right, r.bottom - q[5]);
        verb(3, r.right, r.bottom - q[5] * (1 - K), r.right - q[4] * (1 - K), r.bottom, r.right - q[4], r.bottom);
        verb(1, r.left + q[6], r.bottom);
        verb(3, r.left + q[6] * (1 - K), r.bottom, r.left, r.bottom - q[7] * (1 - K), r.left, r.bottom - q[7]);
        verb(1, r.left, r.top + q[1]);
        verb(3, r.left, r.top + q[1] * (1 - K), r.left + q[0] * (1 - K), r.top, r.left + q[0], r.top);
        verb(4);
    }
    public void arcTo(float l, float t, float r, float b, float s, float a, boolean m) { arcTo(new RectF(l, t, r, b), s, a, m); }
    public void addArc(float l, float t, float r, float b, float s, float a) { addArc(new RectF(l, t, r, b), s, a); }
    public void rCubicTo(float a, float c, float d, float e, float f, float g) { cubicTo(x + a, y + c, x + d, y + e, x + f, y + g); }
    public boolean isConvex() { return true; }
    public void offset(float dx, float dy, Path out) { if (out == null) offset(dx, dy); else { out.reset(); out.transformInto(this, Matrix.of(1, 0, 0, 1, dx, dy)); } }
    public void addOval(float l, float t, float r, float b, Direction d) { addOval(new RectF(l, t, r, b), d); }
    public void addRoundRect(float l, float t, float r, float b, float[] q, Direction d) { addRoundRect(new RectF(l, t, r, b), q, d); }
    public boolean isInverseFillType() { return fillType.ordinal() >= 2; }
}
