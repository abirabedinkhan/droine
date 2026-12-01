package android.graphics.drawable;

import android.content.res.*;
import android.graphics.*;

public class GradientDrawable extends Drawable {
    public static final int RECTANGLE = 0, OVAL = 1, LINE = 2, RING = 3, LINEAR_GRADIENT = 0, RADIAL_GRADIENT = 1, SWEEP_GRADIENT = 2;
    private int type;
    private float[] at;
    private float cx = .5f, cy = .5f, reach = .5f;
    private boolean share;
    public enum Orientation { TOP_BOTTOM, TR_BL, RIGHT_LEFT, BR_TL, BOTTOM_TOP, BL_TR, LEFT_RIGHT, TL_BR }
    private int shape, strokeColor, w = -1, h = -1;
    private float radius, stroke;
    private float[] radii;
    private ColorStateList color = ColorStateList.valueOf(0);
    private int[] grad;
    private int alpha = 255;
    private Orientation dir = Orientation.TOP_BOTTOM;
    private Rect pad;
    /** Ring geometry: absolute sizes (-1 when given as ratios of the width), and whether the
     *  level sets how much of the ring shows. */
    private float innerRadius = -1, thickness = -1, innerRatio = 3, thicknessRatio = 9;
    private boolean ringLevel;
    public GradientDrawable() {}
    public GradientDrawable(Orientation o, int[] c) { dir = o; grad = c; }
    public void setColor(int c) { color = ColorStateList.valueOf(c); grad = null; invalidateSelf(); }
    public void setColor(ColorStateList c) { color = c; grad = null; invalidateSelf(); }
    public void setColors(int[] c) { setColors(c, null); }
    public void setGradientType(int t) { type = t; invalidateSelf(); }
    public int getGradientType() { return type; }
    public void setGradientCenter(float x, float y) { cx = x; cy = y; invalidateSelf(); }
    public float getGradientCenterX() { return cx; }
    public float getGradientCenterY() { return cy; }
    public void setGradientRadius(float r) { reach = r; share = false; invalidateSelf(); }
    public float getGradientRadius() { return reach; }
    public void setUseLevel(boolean b) { ringLevel = b; invalidateSelf(); }
    public void setInnerRadius(int r) { innerRadius = r; invalidateSelf(); }
    public int getInnerRadius() { return (int) innerRadius; }
    public void setInnerRadiusRatio(float r) { innerRatio = r; innerRadius = -1; invalidateSelf(); }
    public float getInnerRadiusRatio() { return innerRatio; }
    public void setThickness(int t) { thickness = t; invalidateSelf(); }
    public int getThickness() { return (int) thickness; }
    public void setThicknessRatio(float r) { thicknessRatio = r; thickness = -1; invalidateSelf(); }
    public float getThicknessRatio() { return thicknessRatio; }
    @Override protected boolean onLevelChange(int level) { if (shape == RING && ringLevel) { invalidateSelf(); return true; } return false; }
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
        else if (shape == RING) return ring(r);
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
            float mx = r.left + cx * r.width(), my = r.top + cy * r.height(), far = share ? reach * Math.min(r.width(), r.height()) : reach;
            if (type == RADIAL_GRADIENT && far > 0) p.setShader(new RadialGradient(mx, my, far, grad, at, Shader.TileMode.CLAMP));
            else if (type == SWEEP_GRADIENT) p.setShader(new SweepGradient(mx, my, grad, at));
            else p.setShader(new LinearGradient(ver ? r.left : fx ? r.right : r.left, hor ? r.top : fy ? r.bottom : r.top, ver ? r.left : fx ? r.left : r.right, hor ? r.top : fy ? r.top : r.bottom, grad, at, Shader.TileMode.CLAMP));
        } else p.setColor(color.getColorForState(getState(), color.getDefaultColor()));
        p.setAlpha(p.getAlpha() * alpha / 255);
        if (p.getAlpha() > 0 || p.getShader() != null) shape(c, r, p);
        if (stroke > 0) {
            p.setShader(null);
            p.setColor(strokeColor);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(stroke);
            if (shape != RING) r.inset(stroke / 2, stroke / 2);
            shape(c, r, p);
        }
    }
    private void shape(Canvas c, RectF r, Paint p) {
        if (shape == RING) c.drawPath(ring(r), p);
        else if (shape == OVAL) c.drawOval(r, p);
        else if (shape == LINE) c.drawLine(r.left, r.centerY(), r.right, r.centerY(), p);
        else if (radii != null) { Path q = new Path(); q.addRoundRect(r, radii, Path.Direction.CW); c.drawPath(q, p); }
        else if (radius > 0) c.drawRoundRect(r, radius, radius, p);
        else c.drawRect(r, p);
    }
    /** A ring centred in the bounds, as Android builds it: a hole of the inner radius, the given
     *  thickness around it, and with useLevel only the part the level reaches (clockwise from 3 o'clock). */
    private Path ring(RectF b) {
        float x = b.centerX(), y = b.centerY();
        float t = thickness >= 0 ? thickness : b.width() / thicknessRatio;
        float in = innerRadius >= 0 ? innerRadius : b.width() / innerRatio;
        RectF inner = new RectF(x - in, y - in, x + in, y + in), outer = new RectF(inner);
        outer.inset(-t, -t);
        float sweep = ringLevel ? 360f * getLevel() / 10000f : 360f;
        Path p = new Path();
        p.setFillType(Path.FillType.EVEN_ODD);
        if (sweep < 360f && sweep > -360f) {
            p.moveTo(x + in, y);
            p.lineTo(x + in + t, y);
            p.arcTo(outer, 0, sweep, false);
            p.arcTo(inner, sweep, -sweep, false);
            p.close();
        } else {
            p.addOval(outer, Path.Direction.CW);
            p.addOval(inner, Path.Direction.CCW);
        }
        return p;
    }
    private static final int[] RING_ATTRS = {android.R.attr.innerRadius, android.R.attr.innerRadiusRatio, android.R.attr.thickness, android.R.attr.thicknessRatio, android.R.attr.useLevel};
    private static final int[] A = {android.R.attr.shape, android.R.attr.color, android.R.attr.radius, android.R.attr.width, android.R.attr.height, android.R.attr.startColor, android.R.attr.centerColor, android.R.attr.endColor, android.R.attr.angle,
        android.R.attr.left, android.R.attr.top, android.R.attr.right, android.R.attr.bottom, android.R.attr.topLeftRadius, android.R.attr.topRightRadius, android.R.attr.bottomRightRadius, android.R.attr.bottomLeftRadius, android.R.attr.type, android.R.attr.centerX, android.R.attr.centerY, android.R.attr.gradientRadius};
    static GradientDrawable inflate(Resources r, XmlResourceParser p, Resources.Theme t) {
        GradientDrawable g = new GradientDrawable();
        TypedArray a = t.obtainStyledAttributes(p, A, 0, 0);
        g.shape = a.getInt(0, 0);
        if (g.shape == RING) {
            TypedArray k = t.obtainStyledAttributes(p, RING_ATTRS, 0, 0);
            g.innerRadius = k.getDimensionPixelSize(0, -1);
            g.innerRatio = k.getFloat(1, 3);
            g.thickness = k.getDimensionPixelSize(2, -1);
            g.thicknessRatio = k.getFloat(3, 9);
            g.ringLevel = k.getBoolean(4, true);
            k.recycle();
        }
        int depth = p.getDepth();
        while (next(p, depth)) {
            a = t.obtainStyledAttributes(p, A, 0, 0);
            switch (p.getName()) {
                case "solid" -> { if (a.getColorStateList(1) != null) g.color = a.getColorStateList(1); }
                case "corners" -> {
                    g.radius = a.getDimension(2, 0);
                    float[] k = new float[8];
                    boolean own = false;
                    for (int i = 0; i < 4; i++) {
                        k[2 * i] = k[2 * i + 1] = a.getDimension(13 + i, g.radius);
                        own |= k[2 * i] != g.radius;
                    }
                    if (own) g.radii = k;
                }
                case "stroke" -> g.setStroke(a.getDimensionPixelSize(3, 0), a.getColor(1, 0));
                case "size" -> g.setSize(a.getDimensionPixelSize(3, -1), a.getDimensionPixelSize(4, -1));
                case "padding" -> g.pad = new Rect(a.getDimensionPixelOffset(9, 0), a.getDimensionPixelOffset(10, 0), a.getDimensionPixelOffset(11, 0), a.getDimensionPixelOffset(12, 0));
                case "gradient" -> {
                    g.type = a.getInt(17, 0);
                    g.cx = fraction(a, 18);
                    g.cy = fraction(a, 19);
                    if (a.hasValue(20)) {
                        g.share = a.peekValue(20).type == android.util.TypedValue.TYPE_FRACTION;
                        g.reach = g.share ? a.getFraction(20, 1, 1, .5f) : a.getDimension(20, 0);
                    }
                    g.grad = a.hasValue(6) ? new int[] {a.getColor(5, 0), a.getColor(6, 0), a.getColor(7, 0)} : new int[] {a.getColor(5, 0), a.getColor(7, 0)};
                    g.dir = new Orientation[] {Orientation.LEFT_RIGHT, Orientation.BL_TR, Orientation.BOTTOM_TOP, Orientation.BR_TL, Orientation.RIGHT_LEFT, Orientation.TR_BL, Orientation.TOP_BOTTOM, Orientation.TL_BR}[((int) a.getFloat(8, 0) / 45 % 8 + 8) % 8];
                }
                default -> { }
            }
        }
        return g;
    }
    private static float fraction(TypedArray a, int i) {
        if (!a.hasValue(i)) return .5f;
        return a.peekValue(i).type == android.util.TypedValue.TYPE_FRACTION ? a.getFraction(i, 1, 1, .5f) : a.getFloat(i, .5f);
    }
    @Override public String toString() { return "shape" + shape + " #" + Integer.toHexString(color.getDefaultColor()) + " alpha " + alpha + " radius " + radius; }
    public ColorStateList getColor() { return grad == null ? color : null; }
    public int[] getColors() { return grad == null ? null : grad.clone(); }
    public float getCornerRadius() { return radius; }
    public float[] getCornerRadii() { return radii == null ? null : radii.clone(); }
    public int getShape() { return shape; }
    public Orientation getOrientation() { return dir; }
    public void setPadding(int l, int t, int r, int b) { pad = new Rect(l, t, r, b); invalidateSelf(); }
    public void setColors(int[] c, float[] at) { grad = c; this.at = c != null && at != null && at.length == c.length ? at.clone() : null; invalidateSelf(); }
}
