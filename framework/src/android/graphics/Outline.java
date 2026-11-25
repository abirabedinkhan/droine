package android.graphics;

/** Shape of a view, for clipping. Shadows are not drawn. */
public final class Outline {
    private final Rect rect = new Rect();
    private Path path;
    private float radius, alpha = 1;
    private boolean empty = true;
    public Outline() {}
    public Outline(Outline o) { set(o); }
    public void setEmpty() { empty = true; path = null; rect.setEmpty(); }
    public boolean isEmpty() { return empty; }
    public boolean canClip() { return true; }
    public void set(Outline o) { rect.set(o.rect); path = o.path; radius = o.radius; alpha = o.alpha; empty = o.empty; }
    public float getAlpha() { return alpha; }
    public void setAlpha(float a) { alpha = a; }
    public void setRect(int l, int t, int r, int b) { setRoundRect(l, t, r, b, 0); }
    public void setRect(Rect r) { setRect(r.left, r.top, r.right, r.bottom); }
    public void setRoundRect(int l, int t, int r, int b, float k) {
        if (l >= r || t >= b) { setEmpty(); return; }
        empty = false;
        path = null;
        rect.set(l, t, r, b);
        radius = k;
    }
    public void setRoundRect(Rect r, float k) { setRoundRect(r.left, r.top, r.right, r.bottom, k); }
    public void setOval(int l, int t, int r, int b) {
        if (b - t == r - l) { setRoundRect(l, t, r, b, (b - t) / 2f); return; }
        Path p = new Path();
        p.addOval(new RectF(l, t, r, b), Path.Direction.CW);
        setPath(p);
    }
    public void setOval(Rect r) { setOval(r.left, r.top, r.right, r.bottom); }
    public void setConvexPath(Path p) { setPath(p); }
    public void setPath(Path p) { if (p.isEmpty()) { setEmpty(); return; } path = new Path(p); empty = false; }
    public boolean getRect(Rect r) { if (empty || path != null) return false; r.set(rect); return true; }
    public float getRadius() { return radius; }
    public void offset(int x, int y) { rect.offset(x, y); if (path != null) path.offset(x, y); }
    /** Host hook. */
    public void clip(Canvas c) {
        if (empty) return;
        if (path != null) { c.clipPath(path); return; }
        c.clipRect(rect);
        if (radius <= 0) return;
        Path p = new Path();
        float k = Math.min(radius, Math.min(rect.width(), rect.height()) / 2f);
        p.addRoundRect(new RectF(rect), k, k, Path.Direction.CW);
        c.clipPath(p);
    }
}
