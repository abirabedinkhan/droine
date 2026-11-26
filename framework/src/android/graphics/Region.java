package android.graphics;

import android.os.Parcel;
import android.os.Parcelable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/**
 * An area made of rectangles. Android's is native (Skia); this one keeps disjoint rectangles,
 * sorted by row, and does set operations on the grid of all their edges.
 */
public class Region implements Parcelable {
    public enum Op { DIFFERENCE, INTERSECT, UNION, XOR, REVERSE_DIFFERENCE, REPLACE }

    /** Disjoint rectangles: left, top, right, bottom each. */
    int[] r = new int[0];

    public Region() {}
    public Region(Region o) { set(o); }
    public Region(Rect o) { set(o); }
    public Region(int l, int t, int rt, int b) { set(l, t, rt, b); }

    public void setEmpty() { r = new int[0]; }
    public boolean set(Region o) { r = o.r.clone(); return !isEmpty(); }
    public boolean set(Rect o) { return set(o.left, o.top, o.right, o.bottom); }
    public boolean set(int l, int t, int rt, int b) { r = l < rt && t < b ? new int[] {l, t, rt, b} : new int[0]; return !isEmpty(); }
    /** The area of a path inside a clip, from the path's bounds (curves are not followed). */
    public boolean setPath(Path p, Region clip) {
        RectF f = new RectF();
        p.computeBounds(f, true);
        set((int) Math.floor(f.left), (int) Math.floor(f.top), (int) Math.ceil(f.right), (int) Math.ceil(f.bottom));
        return op(clip, Op.INTERSECT);
    }
    public boolean isEmpty() { return r.length == 0; }
    public boolean isRect() { return r.length == 4; }
    public boolean isComplex() { return r.length > 4; }
    public Rect getBounds() { Rect b = new Rect(); getBounds(b); return b; }
    public boolean getBounds(Rect b) {
        if (b == null) throw new NullPointerException();
        if (isEmpty()) { b.setEmpty(); return false; }
        int l = Integer.MAX_VALUE, t = Integer.MAX_VALUE, rt = Integer.MIN_VALUE, bt = Integer.MIN_VALUE;
        for (int i = 0; i < r.length; i += 4) { l = Math.min(l, r[i]); t = Math.min(t, r[i + 1]); rt = Math.max(rt, r[i + 2]); bt = Math.max(bt, r[i + 3]); }
        b.set(l, t, rt, bt);
        return true;
    }
    public Path getBoundaryPath() { Path p = new Path(); getBoundaryPath(p); return p; }
    public boolean getBoundaryPath(Path p) {
        p.reset();
        for (int i = 0; i < r.length; i += 4) p.addRect(r[i], r[i + 1], r[i + 2], r[i + 3], Path.Direction.CW);
        return !isEmpty();
    }
    public boolean contains(int x, int y) {
        for (int i = 0; i < r.length; i += 4) if (x >= r[i] && x < r[i + 2] && y >= r[i + 1] && y < r[i + 3]) return true;
        return false;
    }
    public boolean quickContains(Rect o) { return quickContains(o.left, o.top, o.right, o.bottom); }
    public boolean quickContains(int l, int t, int rt, int b) { return isRect() && l < rt && t < b && r[0] <= l && r[1] <= t && r[2] >= rt && r[3] >= b; }
    public boolean quickReject(Rect o) { return quickReject(o.left, o.top, o.right, o.bottom); }
    public boolean quickReject(int l, int t, int rt, int b) {
        if (isEmpty() || l >= rt || t >= b) return true;
        Rect k = getBounds();
        return l >= k.right || rt <= k.left || t >= k.bottom || b <= k.top;
    }
    public boolean quickReject(Region o) { Rect k = o.getBounds(); return o.isEmpty() || quickReject(k); }
    public void translate(int dx, int dy) { translate(dx, dy, this); }
    public void translate(int dx, int dy, Region dst) {
        int[] n = r.clone();
        for (int i = 0; i < n.length; i += 4) { n[i] += dx; n[i + 1] += dy; n[i + 2] += dx; n[i + 3] += dy; }
        dst.r = n;
    }
    public final boolean union(Rect o) { return op(o, Op.UNION); }
    public boolean op(Rect o, Op op) { return op(new Region(o), op); }
    public boolean op(int l, int t, int rt, int b, Op op) { return op(new Region(l, t, rt, b), op); }
    public boolean op(Region o, Op op) { return op(this, o, op); }
    public boolean op(Rect a, Region b, Op op) { return op(new Region(a), b, op); }
    /** Sets this region to a op b. */
    public boolean op(Region a, Region b, Op op) {
        if (op == Op.REPLACE) { r = b.r.clone(); return !isEmpty(); }
        TreeSet<Integer> xs = new TreeSet<>(), ys = new TreeSet<>();
        for (Region g : new Region[] {a, b}) for (int i = 0; i < g.r.length; i += 4) { xs.add(g.r[i]); xs.add(g.r[i + 2]); ys.add(g.r[i + 1]); ys.add(g.r[i + 3]); }
        Integer[] x = xs.toArray(new Integer[0]), y = ys.toArray(new Integer[0]);
        List<int[]> rows = new ArrayList<>();
        for (int j = 0; j + 1 < y.length; j++) {
            List<int[]> row = new ArrayList<>();
            for (int i = 0; i + 1 < x.length; i++) {
                boolean ia = a.contains(x[i], y[j]), ib = b.contains(x[i], y[j]);
                boolean in = switch (op) {
                    case DIFFERENCE -> ia && !ib;
                    case INTERSECT -> ia && ib;
                    case UNION -> ia || ib;
                    case XOR -> ia != ib;
                    case REVERSE_DIFFERENCE -> ib && !ia;
                    case REPLACE -> ib;
                };
                if (!in) continue;
                int[] last = row.isEmpty() ? null : row.get(row.size() - 1);
                if (last != null && last[2] == x[i]) last[2] = x[i + 1];
                else row.add(new int[] {x[i], y[j], x[i + 1], y[j + 1]});
            }
            // A row the same as the one above it grows that one down.
            List<int[]> above = new ArrayList<>();
            for (int[] q : rows) if (q[3] == y[j]) above.add(q);
            if (above.size() == row.size() && !row.isEmpty() && same(above, row)) for (int[] q : above) q[3] = y[j + 1];
            else rows.addAll(row);
        }
        int[] n = new int[rows.size() * 4];
        for (int i = 0; i < rows.size(); i++) System.arraycopy(rows.get(i), 0, n, i * 4, 4);
        r = n;
        return !isEmpty();
    }
    private static boolean same(List<int[]> a, List<int[]> b) {
        for (int i = 0; i < a.size(); i++) if (a.get(i)[0] != b.get(i)[0] || a.get(i)[2] != b.get(i)[2]) return false;
        return true;
    }
    @Override public boolean equals(Object o) { return o instanceof Region g && Arrays.equals(r, g.r); }
    @Override public int hashCode() { return Arrays.hashCode(r); }
    @Override public String toString() { return "Region" + getBounds(); }
    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(Parcel p, int f) { p.writeIntArray(r); }
    public static final Parcelable.Creator<Region> CREATOR = new Parcelable.Creator<>() {
        public Region createFromParcel(Parcel p) { Region g = new Region(); int[] v = p.createIntArray(); g.r = v == null ? new int[0] : v; return g; }
        public Region[] newArray(int n) { return new Region[n]; }
    };
}
