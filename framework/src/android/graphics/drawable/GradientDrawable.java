package android.graphics.drawable;

import android.content.res.*;
import android.graphics.*;

public class GradientDrawable extends Drawable {
    public static final int RECTANGLE = 0, OVAL = 1, LINE = 2;
    public enum Orientation { TOP_BOTTOM, TR_BL, RIGHT_LEFT, BR_TL, BOTTOM_TOP, BL_TR, LEFT_RIGHT, TL_BR }
    private int shape, strokeColor, w = -1, h = -1;
    private float radius, stroke;
    private float[] radii;
    private ColorStateList color = ColorStateList.valueOf(0);
    private int[] grad;
    private int alpha = 255;
    private Orientation dir = Orientation.TOP_BOTTOM;
    private Rect pad;
    public GradientDrawable() {}
    public GradientDrawable(Orientation o, int[] c) { dir = o; grad = c; }
    public void setColor(int c) { color = ColorStateList.valueOf(c); grad = null; invalidateSelf(); }
    public void setColor(ColorStateList c) { color = c; grad = null; invalidateSelf(); }
    public void setColors(int[] c) { grad = c; invalidateSelf(); }
    public void setOrientation(Orientation o) { dir = o; }
    public void setShape(int s) { shape = s; invalidateSelf(); }
    public void setCornerRadius(float r) { radius = r; radii = null; invalidateSelf(); }
    public void setCornerRadii(float[] r) { radii = r; if (r == null) radius = 0; invalidateSelf(); }
    public void setStroke(int width, int c) { stroke = width; strokeColor = c; invalidateSelf(); }
    public void setSize(int w, int h) { this.w = w; this.h = h; }
    @Override public void setTintList(ColorStateList c) { if (c != null) setColor(c); }
    @Override public boolean isStateful() { return color.isStateful(); }
    @Override protected boolean onStateChange(int[] s) { return color.isStateful(); }
    @Override public int getIntrinsicWidth() { return w; }
    @Override public int getIntrinsicHeight() { return h; }
    @Override public boolean getPadding(Rect r) { if (pad == null) return super.getPadding(r); r.set(pad); return true; }
    @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
    private ColorFilter filter;
    @Override public void setColorFilter(ColorFilter f) { filter = f; invalidateSelf(); }
    @Override public int getAlpha() { return alpha; }
    @Override Drawable copy() { return shallow(); }
    @Override public void getOutline(Outline o) { Path p = outline(); if (p == null) o.setRect(getBounds()); else o.setPath(p); }
    public void setStroke(int width, ColorStateList c) { setStroke(width, c == null ? 0 : c.getDefaultColor()); }
    public void setStroke(int width, int c, float dash, float gap) { setStroke(width, c); }
    public void setStroke(int width, ColorStateList c, float dash, float gap) { setStroke(width, c); }
    /** Outline for ripples; null means the bounds. */
    Path outline() {
        RectF r = new RectF(getBounds());
        if (r.isEmpty()) return null;
        Path p = new Path();
        if (shape == OVAL) p.addOval(r, Path.Direction.CW);
        else if (radii != null) p.addRoundRect(r, radii, Path.Direction.CW);
        else if (radius > 0) { float k = Math.min(radius, Math.min(r.width(), r.height()) / 2); p.addRoundRect(r, k, k, Path.Direction.CW); }
        else return null;
        return p;
    }
    @Override public void draw(Canvas c) {
        RectF r = new RectF(getBounds());
        if (r.isEmpty()) return;
        Paint p = new Paint();
        p.setColorFilter(filter);
        if (grad != null && grad.length > 1) {
            boolean hor = dir == Orientation.LEFT_RIGHT || dir == Orientation.RIGHT_LEFT, ver = dir == Orientation.TOP_BOTTOM || dir == Orientation.BOTTOM_TOP;
            boolean fx = dir == Orientation.RIGHT_LEFT || dir == Orientation.TR_BL || dir == Orientation.BR_TL, fy = dir == Orientation.BOTTOM_TOP || dir == Orientation.BL_TR || dir == Orientation.BR_TL;
            p.setShader(new LinearGradient(ver ? r.left : fx ? r.right : r.left, hor ? r.top : fy ? r.bottom : r.top, ver ? r.left : fx ? r.left : r.right, hor ? r.top : fy ? r.top : r.bottom, grad, null, Shader.TileMode.CLAMP));
        } else p.setColor(color.getColorForState(getState(), color.getDefaultColor()));
        p.setAlpha(p.getAlpha() * alpha / 255);
        if (p.getAlpha() > 0 || p.getShader() != null) shape(c, r, p);
        if (stroke > 0) {
            p.setShader(null);
            p.setColor(strokeColor);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(stroke);
            r.inset(stroke / 2, stroke / 2);
            shape(c, r, p);
        }
    }
    private void shape(Canvas c, RectF r, Paint p) {
        if (shape == OVAL) c.drawOval(r, p);
        else if (shape == LINE) c.drawLine(r.left, r.centerY(), r.right, r.centerY(), p);
        else if (radii != null) { Path q = new Path(); q.addRoundRect(r, radii, Path.Direction.CW); c.drawPath(q, p); }
        else if (radius > 0) c.drawRoundRect(r, radius, radius, p);
        else c.drawRect(r, p);
    }
    private static final int[] A = {android.R.attr.shape, android.R.attr.color, android.R.attr.radius, android.R.attr.width, android.R.attr.height, android.R.attr.startColor, android.R.attr.centerColor, android.R.attr.endColor, android.R.attr.angle,
        android.R.attr.left, android.R.attr.top, android.R.attr.right, android.R.attr.bottom, android.R.attr.topLeftRadius};
    static GradientDrawable inflate(Resources r, XmlResourceParser p, Resources.Theme t) {
        GradientDrawable g = new GradientDrawable();
        TypedArray a = t.obtainStyledAttributes(p, A, 0, 0);
        g.shape = a.getInt(0, 0);
        int depth = p.getDepth();
        while (next(p, depth)) {
            a = t.obtainStyledAttributes(p, A, 0, 0);
            switch (p.getName()) {
                case "solid" -> { if (a.getColorStateList(1) != null) g.color = a.getColorStateList(1); }
                case "corners" -> g.radius = a.getDimension(2, a.getDimension(13, 0));
                case "stroke" -> g.setStroke(a.getDimensionPixelSize(3, 0), a.getColor(1, 0));
                case "size" -> g.setSize(a.getDimensionPixelSize(3, -1), a.getDimensionPixelSize(4, -1));
                case "padding" -> g.pad = new Rect(a.getDimensionPixelOffset(9, 0), a.getDimensionPixelOffset(10, 0), a.getDimensionPixelOffset(11, 0), a.getDimensionPixelOffset(12, 0));
                case "gradient" -> {
                    g.grad = a.hasValue(6) ? new int[] {a.getColor(5, 0), a.getColor(6, 0), a.getColor(7, 0)} : new int[] {a.getColor(5, 0), a.getColor(7, 0)};
                    g.dir = new Orientation[] {Orientation.LEFT_RIGHT, Orientation.BL_TR, Orientation.BOTTOM_TOP, Orientation.BR_TL, Orientation.RIGHT_LEFT, Orientation.TR_BL, Orientation.TOP_BOTTOM, Orientation.TL_BR}[((int) a.getFloat(8, 0) / 45 % 8 + 8) % 8];
                }
                default -> { }
            }
        }
        return g;
    }
    @Override public String toString() { return "shape" + shape + " #" + Integer.toHexString(color.getDefaultColor()) + " alpha " + alpha + " radius " + radius; }
    public ColorStateList getColor() { return grad == null ? color : null; }
    public int[] getColors() { return grad == null ? null : grad.clone(); }
    public float getCornerRadius() { return radius; }
    public float[] getCornerRadii() { return radii == null ? null : radii.clone(); }
    public int getShape() { return shape; }
    public Orientation getOrientation() { return dir; }
    public void setPadding(int l, int t, int r, int b) { pad = new Rect(l, t, r, b); invalidateSelf(); }
    public void setColors(int[] c, float[] at) { setColors(c); }
}
