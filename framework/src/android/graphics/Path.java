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
        // Radii too large shrink together, as Skia does: a huge radius makes a pill, not an ellipse.
        float k = 1;
        if (rx * 2 > r.width() && rx > 0) k = Math.min(k, r.width() / (rx * 2));
        if (ry * 2 > r.height() && ry > 0) k = Math.min(k, r.height() / (ry * 2));
        float a = Math.max(0, rx * k), c = Math.max(0, ry * k);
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
    public void addRoundRect(RectF r, float[] radii, Direction d) {
        // Corners that do not fit shrink together.
        float k = 1, w = r.width(), h = r.height();
        for (float[] e : new float[][] {{w, radii[0] + radii[2]}, {w, radii[4] + radii[6]}, {h, radii[1] + radii[7]}, {h, radii[3] + radii[5]}}) if (e[1] > e[0] && e[1] > 0) k = Math.min(k, Math.max(0, e[0]) / e[1]);
        float[] q = radii.clone();
        for (int i = 0; i < q.length; i++) q[i] *= k;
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
    /** Points along the path as (fraction of the length, x, y), close enough to the curve. */
    public float[] approximate(float error) {
        java.util.List<float[]> pts = new java.util.ArrayList<>();
        ByteBuffer s = ByteBuffer.wrap(b.array(), 0, b.position()).order(ByteOrder.LITTLE_ENDIAN);
        float px = 0, py = 0, sx = 0, sy = 0;
        while (s.hasRemaining()) {
            int v = s.get();
            float[] f = new float[new int[] {2, 2, 4, 6, 0}[v]];
            for (int i = 0; i < f.length; i++) f[i] = s.getFloat();
            int n = v == 2 || v == 3 ? 32 : 1;
            if (v == 4) f = new float[] {sx, sy};
            if (v == 0) { sx = f[0]; sy = f[1]; }
            for (int i = 1; i <= n; i++) {
                float t = i / (float) n, u = 1 - t, x, y;
                if (v == 2) { x = u * u * px + 2 * u * t * f[0] + t * t * f[2]; y = u * u * py + 2 * u * t * f[1] + t * t * f[3]; }
                else if (v == 3) { x = u * u * u * px + 3 * u * u * t * f[0] + 3 * u * t * t * f[2] + t * t * t * f[4]; y = u * u * u * py + 3 * u * u * t * f[1] + 3 * u * t * t * f[3] + t * t * t * f[5]; }
                else { x = f[0]; y = f[1]; }
                pts.add(new float[] {v == 0 ? 0 : 1, x, y});
            }
            px = f[f.length - 2];
            py = f[f.length - 1];
        }
        if (pts.isEmpty()) return new float[] {0, 0, 0, 1, 0, 0};
        float total = 0;
        float[] at = new float[pts.size()];
        for (int i = 1; i < at.length; i++) {
            // Moving the pen adds no length.
            if (pts.get(i)[0] != 0) total += (float) Math.hypot(pts.get(i)[1] - pts.get(i - 1)[1], pts.get(i)[2] - pts.get(i - 1)[2]);
            at[i] = total;
        }
        boolean one = at.length == 1;
        float[] r = new float[(one ? 2 : at.length) * 3];
        for (int i = 0; i < at.length; i++) { r[i * 3] = total == 0 ? i == at.length - 1 && !one ? 1 : 0 : at[i] / total; r[i * 3 + 1] = pts.get(i)[1]; r[i * 3 + 2] = pts.get(i)[2]; }
        if (one) { r[3] = 1; r[4] = r[1]; r[5] = r[2]; }
        else r[r.length - 3] = 1;
        return r;
    }
    public enum Op { DIFFERENCE, INTERSECT, UNION, XOR, REVERSE_DIFFERENCE }
    /** Straight pieces of every contour: the points, and how many each contour has. */
    private Object[] flat() {
        java.util.ArrayList<Float> pts = new java.util.ArrayList<>();
        java.util.ArrayList<Integer> counts = new java.util.ArrayList<>();
        ByteBuffer s = ByteBuffer.wrap(b.array(), 0, b.position()).order(ByteOrder.LITTLE_ENDIAN);
        float px = 0, py = 0, sx = 0, sy = 0;
        int n = 0;
        while (s.hasRemaining()) {
            int v = s.get();
            float[] f = new float[new int[] {2, 2, 4, 6, 0}[v]];
            for (int i = 0; i < f.length; i++) f[i] = s.getFloat();
            if (v == 0 || v == 4) {
                if (n > 2) counts.add(n); else pts.subList(pts.size() - 2 * n, pts.size()).clear();
                n = 0;
                if (v == 0) { sx = f[0]; sy = f[1]; }
                px = sx;
                py = sy;
                continue;
            }
            if (n == 0) { pts.add(px); pts.add(py); n = 1; }
            int steps = v == 1 ? 1 : 16;
            for (int i = 1; i <= steps; i++) {
                float t = i / (float) steps, u = 1 - t, x = f[0], y = f[1];
                if (v == 2) { x = u * u * px + 2 * u * t * f[0] + t * t * f[2]; y = u * u * py + 2 * u * t * f[1] + t * t * f[3]; }
                if (v == 3) { x = u * u * u * px + 3 * u * u * t * f[0] + 3 * u * t * t * f[2] + t * t * t * f[4]; y = u * u * u * py + 3 * u * u * t * f[1] + 3 * u * t * t * f[3] + t * t * t * f[5]; }
                pts.add(x);
                pts.add(y);
                n++;
            }
            px = f[f.length - 2];
            py = f[f.length - 1];
        }
        if (n > 2) counts.add(n); else pts.subList(pts.size() - 2 * n, pts.size()).clear();
        float[] p = new float[pts.size()];
        for (int i = 0; i < p.length; i++) p[i] = pts.get(i);
        return new Object[] {p, counts.stream().mapToInt(Integer::intValue).toArray()};
    }
    public boolean op(Path o, Op op) { return op(this, o, op); }
    /** Becomes the combination of two paths; curves become short lines. */
    public boolean op(Path x, Path y, Op op) {
        Object[] p = x.flat(), q = y.flat();
        float[] r = dev.droine.host.Native.pathOp((float[]) p[0], (int[]) p[1], x.evenOdd(), (float[]) q[0], (int[]) q[1], y.evenOdd(), op.ordinal());
        if (r == null) return false;
        reset();
        fillType = FillType.EVEN_ODD;
        for (int i = 0; i < r.length; ) {
            int n = (int) r[i++];
            for (int k = 0; k < n; k++, i += 2) { if (k == 0) moveTo(r[i], r[i + 1]); else lineTo(r[i], r[i + 1]); }
            close();
        }
        return true;
    }
}
