package android.graphics;

/** The rectangles of a region, one after the other. */
public class RegionIterator {
    private final int[] r;
    private int i;
    public RegionIterator(Region g) { r = g.r.clone(); }
    public final boolean next(Rect out) {
        if (out == null) throw new NullPointerException("The Rect must be provided");
        if (i >= r.length) return false;
        out.set(r[i], r[i + 1], r[i + 2], r[i + 3]);
        i += 4;
        return true;
    }
}
