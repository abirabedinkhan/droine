package android.graphics;

/** A recorded drawing with properties. Shadows and rotation into depth are not drawn. */
public final class RenderNode {
    public static final int USAGE_UNKNOWN = 0, USAGE_BACKGROUND = 1;
    private static long next = 1;
    private final long id = next++;
    private RecordingCanvas canvas;
    private byte[] list;
    private int[] at = {};
    private RenderNode[] nodes = {};
    private int left, top, right, bottom, spot = 0xff000000, ambient = 0xff000000;
    private float alpha = 1, elevation, tx, ty, tz, rx, ry, rz, sx = 1, sy = 1, px = Float.NaN, py = Float.NaN, camera;
    private boolean clipBounds = true, clipOutline, overlapping = true, forceDark = true, layer;
    private Paint layerPaint;
    private Outline outline;
    private Rect clip;
    public RenderNode(String name) {}
    public static RenderNode create(String name, AnimationHost h) { return new RenderNode(name); }
    /** Host hook of AOSP's animations, which are not used. */
    public interface AnimationHost {}

    public RecordingCanvas beginRecording(int w, int h) {
        if (canvas != null) throw new IllegalStateException("Recording currently in progress - missing #endRecording() call?");
        return canvas = new RecordingCanvas(this, w, h);
    }
    public RecordingCanvas beginRecording() { return beginRecording(getWidth(), getHeight()); }
    public void endRecording() {
        if (canvas == null) throw new IllegalStateException("No recording in progress, forgot to call #beginRecording()?");
        canvas.restoreToCount(1);
        list = canvas.finish();
        at = canvas.at.stream().mapToInt(Integer::intValue).toArray();
        nodes = canvas.nodes.toArray(new RenderNode[0]);
        canvas = null;
    }
    public void discardDisplayList() { list = null; at = new int[0]; nodes = new RenderNode[0]; }
    public boolean hasDisplayList() { return list != null; }
    /** Draws the node with its properties as they are now. */
    void draw(Canvas c) {
        if (list == null || alpha < .004f) return;
        int n = c.save();
        c.translate(left, top);
        c.concat(matrix());
        if (layer && layerPaint != null) c.saveLayer(null, layerPaint);
        c.opacity(alpha);
        if (clipBounds) c.clipRect(0, 0, getWidth(), getHeight());
        if (clip != null) c.clipRect(clip);
        if (clipOutline && outline != null) outline.clip(c);
        int from = 0;
        for (int i = 0; i <= nodes.length; i++) {
            int to = i < nodes.length ? at[i] : list.length;
            c.append(list, from, to - from);
            if (i < nodes.length) nodes[i].draw(c);
            from = to;
        }
        c.restoreToCount(n);
    }
    private Matrix matrix() {
        float x = Float.isNaN(px) ? getWidth() / 2f : px, y = Float.isNaN(py) ? getHeight() / 2f : py;
        Matrix m = new Matrix();
        m.preTranslate(tx + x, ty + y);
        m.preRotate(rz);
        // Seen from the front, a turn into depth narrows the node.
        m.preScale(sx * (float) Math.cos(Math.toRadians(ry)), sy * (float) Math.cos(Math.toRadians(rx)));
        m.preTranslate(-x, -y);
        return m;
    }
    public boolean hasIdentityMatrix() { return matrix().isIdentity(); }
    public void getMatrix(Matrix m) { m.set(matrix()); }
    public void getInverseMatrix(Matrix m) { matrix().invert(m); }
    private boolean changed(boolean b) { if (b && list != null) dev.droine.host.Screen.get().invalidate(); return b; }
    private static boolean diff(float a, float b) { return Float.compare(a, b) != 0; }

    public boolean setAlpha(float v) { boolean c = diff(alpha, v); alpha = v; return changed(c); }
    public float getAlpha() { return alpha; }
    public boolean setTranslationX(float v) { boolean c = diff(tx, v); tx = v; return changed(c); }
    public float getTranslationX() { return tx; }
    public boolean setTranslationY(float v) { boolean c = diff(ty, v); ty = v; return changed(c); }
    public float getTranslationY() { return ty; }
    public boolean setTranslationZ(float v) { boolean c = diff(tz, v); tz = v; return c; }
    public float getTranslationZ() { return tz; }
    public boolean setElevation(float v) { boolean c = diff(elevation, v); elevation = v; return c; }
    public float getElevation() { return elevation; }
    public boolean hasShadow() { return false; }
    public boolean setRotationX(float v) { boolean c = diff(rx, v); rx = v; return changed(c); }
    public float getRotationX() { return rx; }
    public boolean setRotationY(float v) { boolean c = diff(ry, v); ry = v; return changed(c); }
    public float getRotationY() { return ry; }
    public boolean setRotationZ(float v) { boolean c = diff(rz, v); rz = v; return changed(c); }
    public float getRotationZ() { return rz; }
    public boolean setScaleX(float v) { boolean c = diff(sx, v); sx = v; return changed(c); }
    public float getScaleX() { return sx; }
    public boolean setScaleY(float v) { boolean c = diff(sy, v); sy = v; return changed(c); }
    public float getScaleY() { return sy; }
    public boolean setPivotX(float v) { boolean c = diff(px, v); px = v; return changed(c); }
    public float getPivotX() { return Float.isNaN(px) ? getWidth() / 2f : px; }
    public boolean setPivotY(float v) { boolean c = diff(py, v); py = v; return changed(c); }
    public float getPivotY() { return Float.isNaN(py) ? getHeight() / 2f : py; }
    public boolean isPivotExplicitlySet() { return !Float.isNaN(px) || !Float.isNaN(py); }
    public boolean resetPivot() { boolean c = isPivotExplicitlySet(); px = py = Float.NaN; return changed(c); }
    public boolean setCameraDistance(float v) { boolean c = diff(camera, v); camera = v; return c; }
    public float getCameraDistance() { return camera; }
    public boolean setPosition(int l, int t, int r, int b) {
        boolean c = l != left || t != top || r != right || b != bottom;
        left = l;
        top = t;
        right = r;
        bottom = b;
        return changed(c);
    }
    public boolean setPosition(Rect r) { return setPosition(r.left, r.top, r.right, r.bottom); }
    public boolean setLeftTopRightBottom(int l, int t, int r, int b) { return setPosition(l, t, r, b); }
    public boolean setLeft(int v) { return setPosition(v, top, right, bottom); }
    public boolean setTop(int v) { return setPosition(left, v, right, bottom); }
    public boolean setRight(int v) { return setPosition(left, top, v, bottom); }
    public boolean setBottom(int v) { return setPosition(left, top, right, v); }
    public boolean offsetLeftAndRight(int d) { return setPosition(left + d, top, right + d, bottom); }
    public boolean offsetTopAndBottom(int d) { return setPosition(left, top + d, right, bottom + d); }
    public int getLeft() { return left; }
    public int getTop() { return top; }
    public int getRight() { return right; }
    public int getBottom() { return bottom; }
    public int getWidth() { return right - left; }
    public int getHeight() { return bottom - top; }
    public boolean setClipToBounds(boolean b) { boolean c = b != clipBounds; clipBounds = b; return changed(c); }
    public boolean getClipToBounds() { return clipBounds; }
    public boolean setClipRect(Rect r) { clip = r == null ? null : new Rect(r); return changed(true); }
    public boolean setClipToOutline(boolean b) { boolean c = b != clipOutline; clipOutline = b; return changed(c); }
    public boolean getClipToOutline() { return clipOutline; }
    public boolean setOutline(Outline o) { outline = o == null ? null : new Outline(o); return changed(true); }
    public boolean setUseCompositingLayer(boolean b, Paint p) { layer = b; layerPaint = p; return changed(true); }
    public boolean getUseCompositingLayer() { return layer; }
    public boolean setHasOverlappingRendering(boolean b) { boolean c = b != overlapping; overlapping = b; return c; }
    public boolean hasOverlappingRendering() { return overlapping; }
    public boolean setSpotShadowColor(int c) { boolean d = c != spot; spot = c; return d; }
    public int getSpotShadowColor() { return spot; }
    public boolean setAmbientShadowColor(int c) { boolean d = c != ambient; ambient = c; return d; }
    public int getAmbientShadowColor() { return ambient; }
    public boolean setForceDarkAllowed(boolean b) { boolean c = b != forceDark; forceDark = b; return c; }
    public boolean isForceDarkAllowed() { return forceDark; }
    public boolean setProjectBackwards(boolean b) { return false; }
    public boolean setProjectionReceiver(boolean b) { return false; }
    public boolean setRenderEffect(RenderEffect e) { return false; }
    public void setUsageHint(int u) {}
    public long computeApproximateMemoryUsage() { return list == null ? 0 : list.length; }
    public long getUniqueId() { return id; }
}
