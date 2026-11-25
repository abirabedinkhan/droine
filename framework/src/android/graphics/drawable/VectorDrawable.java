package android.graphics.drawable;

import android.content.res.*;
import android.graphics.*;
import java.util.ArrayList;
import java.util.List;

/** Vector drawables: paths and groups, without trimming, gradients or clip paths. */
public class VectorDrawable extends Drawable {
    private record Item(Path path, Paint paint, boolean stroke) {}
    private final List<Item> items = new ArrayList<>();
    private int w, h, tint, alpha = 255;
    private float vw, vh;
    private static final int[] V = {android.R.attr.width, android.R.attr.height, android.R.attr.viewportWidth, android.R.attr.viewportHeight, android.R.attr.tint};
    private static final int[] P = {android.R.attr.pathData, android.R.attr.fillColor, android.R.attr.strokeColor, android.R.attr.strokeWidth, android.R.attr.fillAlpha, android.R.attr.fillType, android.R.attr.strokeAlpha};
    private static final int[] G = {android.R.attr.translateX, android.R.attr.translateY, android.R.attr.scaleX, android.R.attr.scaleY, android.R.attr.rotation, android.R.attr.pivotX, android.R.attr.pivotY};
    static VectorDrawable inflate(Resources r, XmlResourceParser p, Resources.Theme t) {
        VectorDrawable v = new VectorDrawable();
        TypedArray a = t.obtainStyledAttributes(p, V, 0, 0);
        v.w = a.getDimensionPixelSize(0, 24);
        v.h = a.getDimensionPixelSize(1, 24);
        v.vw = a.getFloat(2, 24);
        v.vh = a.getFloat(3, 24);
        v.tint = a.getColor(4, 0);
        v.group(p, t, new Matrix());
        return v;
    }
    private void group(XmlResourceParser p, Resources.Theme t, Matrix m) {
        int depth = p.getDepth();
        while (next(p, depth)) {
            if (p.getName().equals("group")) {
                TypedArray a = t.obtainStyledAttributes(p, G, 0, 0);
                Matrix g = new Matrix(m);
                float px = a.getFloat(5, 0), py = a.getFloat(6, 0);
                g.preTranslate(a.getFloat(0, 0) + px, a.getFloat(1, 0) + py);
                g.preRotate(a.getFloat(4, 0));
                g.preScale(a.getFloat(2, 1), a.getFloat(3, 1));
                g.preTranslate(-px, -py);
                group(p, t, g);
            } else if (p.getName().equals("path")) {
                TypedArray a = t.obtainStyledAttributes(p, P, 0, 0);
                String d = a.getString(0);
                if (d == null) continue;
                Path path = parse(d);
                path.transform(m);
                if (a.getInt(5, 0) == 1) path.setFillType(Path.FillType.EVEN_ODD);
                if (a.hasValue(1)) { Paint f = new Paint(); f.setColor(a.getColor(1, 0)); f.setAlpha((int) (f.getAlpha() * a.getFloat(4, 1))); items.add(new Item(path, f, false)); }
                if (a.hasValue(2)) { Paint s = new Paint(); s.setColor(a.getColor(2, 0)); s.setStyle(Paint.Style.STROKE); s.setStrokeWidth(a.getFloat(3, 0)); s.setAlpha((int) (s.getAlpha() * a.getFloat(6, 1))); items.add(new Item(path, s, true)); }
            }
        }
    }
    @Override public int getIntrinsicWidth() { return w; }
    @Override public int getIntrinsicHeight() { return h; }
    @Override public void setTintList(ColorStateList c) { tints = c; tint = c == null ? 0 : c.getColorForState(getState(), c.getDefaultColor()); invalidateSelf(); }
    @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
    private ColorFilter filter;
    @Override public void setColorFilter(ColorFilter f) { filter = f; invalidateSelf(); }
    @Override public ColorFilter getColorFilter() { return filter; }
    @Override public int getAlpha() { return alpha; }
    @Override Drawable copy() { return shallow(); }
    private ColorStateList tints;
    @Override public boolean isStateful() { return tints != null && tints.isStateful(); }
    @Override protected boolean onStateChange(int[] s) { if (!isStateful()) return false; tint = tints.getColorForState(s, tints.getDefaultColor()); return true; }
    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        c.save();
        c.translate(b.left, b.top);
        c.scale(b.width() / vw, b.height() / vh);
        for (Item i : items) {
            Paint p = new Paint(i.paint);
            p.setColorFilter(filter != null || tint == 0 ? filter : new PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN));
            p.setAlpha(p.getAlpha() * alpha / 255);
            if (p.getAlpha() > 0) c.drawPath(i.path, p);
        }
        c.restore();
    }

    /** Parses SVG path data. */
    static Path parse(String d) {
        Path p = new Path();
        int[] at = {0};
        char cmd = 'M', prev = ' ';
        float x = 0, y = 0, sx = 0, sy = 0, cx = 0, cy = 0;
        while (skip(d, at)) {
            char c = d.charAt(at[0]);
            if (Character.isLetter(c)) { cmd = c; at[0]++; } else if (cmd == 'M') cmd = 'L'; else if (cmd == 'm') cmd = 'l';
            boolean rel = Character.isLowerCase(cmd);
            float ox = rel ? x : 0, oy = rel ? y : 0;
            char k = Character.toUpperCase(cmd);
            switch (k) {
                case 'M' -> { x = sx = ox + num(d, at); y = sy = oy + num(d, at); p.moveTo(x, y); }
                case 'L' -> { x = ox + num(d, at); y = oy + num(d, at); p.lineTo(x, y); }
                case 'H' -> { x = ox + num(d, at); p.lineTo(x, y); }
                case 'V' -> { y = oy + num(d, at); p.lineTo(x, y); }
                case 'C' -> { float a = ox + num(d, at), b = oy + num(d, at); cx = ox + num(d, at); cy = oy + num(d, at); x = ox + num(d, at); y = oy + num(d, at); p.cubicTo(a, b, cx, cy, x, y); }
                case 'S' -> { float a = prev == 'C' || prev == 'S' ? 2 * x - cx : x, b = prev == 'C' || prev == 'S' ? 2 * y - cy : y; cx = ox + num(d, at); cy = oy + num(d, at); x = ox + num(d, at); y = oy + num(d, at); p.cubicTo(a, b, cx, cy, x, y); }
                case 'Q' -> { cx = ox + num(d, at); cy = oy + num(d, at); x = ox + num(d, at); y = oy + num(d, at); p.quadTo(cx, cy, x, y); }
                case 'T' -> { cx = prev == 'Q' || prev == 'T' ? 2 * x - cx : x; cy = prev == 'Q' || prev == 'T' ? 2 * y - cy : y; x = ox + num(d, at); y = oy + num(d, at); p.quadTo(cx, cy, x, y); }
                case 'A' -> {
                    float rx = num(d, at), ry = num(d, at), rot = num(d, at);
                    boolean large = flag(d, at), sweep = flag(d, at);
                    float ex = ox + num(d, at), ey = oy + num(d, at);
                    arc(p, x, y, rx, ry, rot, large, sweep, ex, ey);
                    x = ex;
                    y = ey;
                }
                case 'Z' -> { p.close(); x = sx; y = sy; }
                default -> throw new IllegalArgumentException("bad path command " + cmd);
            }
            prev = k;
        }
        return p;
    }
    private static boolean skip(String d, int[] at) { while (at[0] < d.length() && (d.charAt(at[0]) == ',' || d.charAt(at[0]) <= ' ')) at[0]++; return at[0] < d.length(); }
    private static boolean flag(String d, int[] at) { skip(d, at); return d.charAt(at[0]++) == '1'; }
    private static float num(String d, int[] at) {
        skip(d, at);
        int s = at[0], i = s;
        boolean dot = false, exp = false;
        for (; i < d.length(); i++) {
            char c = d.charAt(i);
            if (c == '.' && !dot && !exp) dot = true;
            else if ((c == 'e' || c == 'E') && !exp) exp = true;
            else if ((c == '-' || c == '+') && (i == s || d.charAt(i - 1) == 'e' || d.charAt(i - 1) == 'E')) continue;
            else if (c < '0' || c > '9') break;
        }
        at[0] = i;
        return Float.parseFloat(d.substring(s, i));
    }
    /** SVG endpoint arc to cubic segments (SVG 1.1 appendix F.6). */
    private static void arc(Path p, float x0, float y0, float rx, float ry, float rot, boolean large, boolean sweep, float x, float y) {
        if (rx == 0 || ry == 0) { p.lineTo(x, y); return; }
        double phi = Math.toRadians(rot), cp = Math.cos(phi), sp = Math.sin(phi), dx = (x0 - x) / 2, dy = (y0 - y) / 2, a = cp * dx + sp * dy, b = -sp * dx + cp * dy;
        rx = Math.abs(rx);
        ry = Math.abs(ry);
        double l = a * a / (rx * rx) + b * b / (ry * ry);
        if (l > 1) { rx *= Math.sqrt(l); ry *= Math.sqrt(l); }
        double n = Math.max(0, (double) rx * rx * ry * ry - (double) rx * rx * b * b - (double) ry * ry * a * a), q = Math.sqrt(n / ((double) rx * rx * b * b + (double) ry * ry * a * a)) * (large == sweep ? -1 : 1);
        if (Double.isNaN(q)) return;
        double ux = q * rx * b / ry, uy = -q * ry * a / rx, cx = cp * ux - sp * uy + (x0 + x) / 2, cy = sp * ux + cp * uy + (y0 + y) / 2;
        double t = Math.atan2((b - uy) / ry, (a - ux) / rx), e = Math.atan2((-b - uy) / ry, (-a - ux) / rx) - t;
        if (sweep && e < 0) e += 2 * Math.PI;
        if (!sweep && e > 0) e -= 2 * Math.PI;
        int seg = Math.max(1, (int) Math.ceil(Math.abs(e) / (Math.PI / 2)));
        double s = e / seg, k = 4.0 / 3 * Math.tan(s / 4);
        for (int i = 0; i < seg; i++, t += s) {
            double c0 = Math.cos(t), s0 = Math.sin(t), c1 = Math.cos(t + s), s1 = Math.sin(t + s);
            double[][] v = {{rx * (c0 - k * s0), ry * (s0 + k * c0)}, {rx * (c1 + k * s1), ry * (s1 - k * c1)}, {rx * c1, ry * s1}};
            float[] o = new float[6];
            for (int j = 0; j < 3; j++) { o[2 * j] = (float) (cx + cp * v[j][0] - sp * v[j][1]); o[2 * j + 1] = (float) (cy + sp * v[j][0] + cp * v[j][1]); }
            p.cubicTo(o[0], o[1], o[2], o[3], o[4], o[5]);
        }
    }
}
