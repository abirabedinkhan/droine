package android.graphics;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;

/** Length and points along a path; curves are taken as short lines. */
public class PathMeasure {
    public static final int POSITION_MATRIX_FLAG = 1, TANGENT_MATRIX_FLAG = 2;
    private final ArrayList<float[]> contours = new ArrayList<>();
    private int at;
    public PathMeasure() {}
    public PathMeasure(Path x, boolean close) { setPath(x, close); }
    public void setPath(Path x, boolean close) {
        contours.clear();
        at = 0;
        if (x == null) return;
        ByteBuffer s = ByteBuffer.wrap(x.data()).order(ByteOrder.LITTLE_ENDIAN);
        s.getInt();
        ArrayList<Float> pts = new ArrayList<>();
        float px = 0, py = 0, sx = 0, sy = 0;
        while (s.hasRemaining()) {
            int v = s.get();
            float[] f = new float[new int[] {2, 2, 4, 6, 0}[v]];
            for (int i = 0; i < f.length; i++) f[i] = s.getFloat();
            if (v == 0 || v == 4) {
                end(pts, v == 4 || close, sx, sy);
                if (v == 0) { sx = f[0]; sy = f[1]; }
                px = sx;
                py = sy;
                continue;
            }
            if (pts.isEmpty()) { pts.add(px); pts.add(py); }
            int steps = v == 1 ? 1 : 24;
            for (int i = 1; i <= steps; i++) {
                float t = i / (float) steps, u = 1 - t, qx = f[0], qy = f[1];
                if (v == 2) { qx = u * u * px + 2 * u * t * f[0] + t * t * f[2]; qy = u * u * py + 2 * u * t * f[1] + t * t * f[3]; }
                if (v == 3) {
                    qx = u * u * u * px + 3 * u * u * t * f[0] + 3 * u * t * t * f[2] + t * t * t * f[4];
                    qy = u * u * u * py + 3 * u * u * t * f[1] + 3 * u * t * t * f[3] + t * t * t * f[5];
                }
                pts.add(qx);
                pts.add(qy);
            }
            px = f[f.length - 2];
            py = f[f.length - 1];
        }
        end(pts, close, sx, sy);
    }
    private void end(ArrayList<Float> pts, boolean close, float sx, float sy) {
        int n = pts.size();
        if (n >= 4) {
            if (close && (pts.get(n - 2) != sx || pts.get(n - 1) != sy)) { pts.add(sx); pts.add(sy); }
            float[] p = new float[pts.size()];
            for (int i = 0; i < p.length; i++) p[i] = pts.get(i);
            contours.add(p);
        }
        pts.clear();
    }
    private float[] now() { return at < contours.size() ? contours.get(at) : new float[0]; }
    private static float step(float[] p, int i) { return (float) Math.hypot(p[i + 2] - p[i], p[i + 3] - p[i + 1]); }
    public float getLength() {
        float[] p = now();
        float l = 0;
        for (int i = 0; i + 3 < p.length; i += 2) l += step(p, i);
        return l;
    }
    public boolean isClosed() {
        float[] p = now();
        return p.length > 4 && p[0] == p[p.length - 2] && p[1] == p[p.length - 1];
    }
    public boolean nextContour() {
        if (at + 1 >= contours.size()) return false;
        at++;
        return true;
    }
    public boolean getPosTan(float d, float[] pos, float[] tan) {
        float[] p = now();
        if (p.length < 4) return false;
        d = Math.max(0, d);
        for (int i = 0; ; i += 2) {
            float l = step(p, i);
            boolean last = i + 5 >= p.length;
            if (!last && (d > l || l == 0)) { d -= l; continue; }
            float t = l == 0 ? 0 : Math.min(1, d / l), x = p[i + 2] - p[i], y = p[i + 3] - p[i + 1];
            if (pos != null) { pos[0] = p[i] + t * x; pos[1] = p[i + 1] + t * y; }
            if (tan != null) { tan[0] = l == 0 ? 1 : x / l; tan[1] = l == 0 ? 0 : y / l; }
            return true;
        }
    }
    public boolean getMatrix(float d, Matrix m, int flags) {
        float[] a = new float[2], t = new float[2];
        if (!getPosTan(d, a, t)) return false;
        m.reset();
        if ((flags & TANGENT_MATRIX_FLAG) != 0) m.postRotate((float) Math.toDegrees(Math.atan2(t[1], t[0])));
        if ((flags & POSITION_MATRIX_FLAG) != 0) m.postTranslate(a[0], a[1]);
        return true;
    }
    public boolean getSegment(float from, float to, Path o, boolean move) {
        from = Math.max(0, from);
        to = Math.min(getLength(), to);
        if (from >= to) return false;
        float[] p = now(), q = new float[2];
        getPosTan(from, q, null);
        if (move || o.isEmpty()) o.moveTo(q[0], q[1]); else o.lineTo(q[0], q[1]);
        float l = 0;
        for (int i = 0; i + 3 < p.length; i += 2) {
            l += step(p, i);
            if (l > from && l < to) o.lineTo(p[i + 2], p[i + 3]);
        }
        getPosTan(to, q, null);
        o.lineTo(q[0], q[1]);
        return true;
    }
}
