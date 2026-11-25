package android.graphics.drawable;

import android.content.res.ColorStateList;
import android.graphics.*;
import android.os.SystemClock;
import android.view.animation.AnimationUtils;

/** A circle that grows from the touch point while pressed and fades afterwards. */
public class RippleDrawable extends LayerDrawable {
    public static final int RADIUS_AUTO = -1;
    private static final long GROW = 225, FADE = 180;
    private ColorStateList color;
    private Drawable mask;
    private int radius = RADIUS_AUTO;
    private float hx = Float.NaN, hy;
    private boolean pressed, focused;
    private long down, up = -1;
    public RippleDrawable(ColorStateList c, Drawable content, Drawable mask) { super(content == null ? new Drawable[0] : new Drawable[] {content}); color = c; this.mask = mask; }
    void setMask(Drawable d) { mask = d; }
    public void setColor(ColorStateList c) { color = c; invalidateSelf(); }
    public ColorStateList getEffectColor() { return color; }
    public void setRadius(int r) { radius = r; }
    public int getRadius() { return radius; }
    @Override public void setHotspot(float x, float y) { hx = x; hy = y; }
    @Override public boolean isStateful() { return true; }
    @Override protected void onBoundsChange(Rect r) { super.onBoundsChange(r); if (mask != null) mask.setBounds(r); }
    @Override protected boolean onStateChange(int[] s) {
        super.onStateChange(s);
        boolean p = false, on = false;
        focused = false;
        for (int x : s) { if (x == android.R.attr.state_pressed) p = true; if (x == android.R.attr.state_enabled) on = true; if (x == android.R.attr.state_focused || x == android.R.attr.state_hovered) focused = true; }
        p &= on;
        if (p && !pressed) { down = SystemClock.uptimeMillis(); up = -1; }
        if (!p && pressed) up = Math.max(SystemClock.uptimeMillis(), down + GROW);
        pressed = p;
        invalidateSelf();
        return true;
    }
    @Override public void jumpToCurrentState() { up = -1; if (!pressed) down = 0; }
    private Path outline() {
        Drawable d = mask != null ? mask : getNumberOfLayers() > 0 ? getDrawable(0) : null;
        while (d instanceof DrawableWrapper x) d = x.getDrawable();
        if (d instanceof LayerDrawable x && x.getNumberOfLayers() > 0) d = x.getDrawable(0);
        if (d instanceof StateListDrawable x) d = x.getCurrent();
        return d instanceof GradientDrawable g ? g.outline() : null;
    }
    @Override public void draw(Canvas c) {
        super.draw(c);
        long now = SystemClock.uptimeMillis();
        boolean fading = !pressed && up >= 0 && now < up + FADE;
        if (color == null || !pressed && !fading) return;
        Rect b = getBounds();
        boolean bounded = mask != null || getNumberOfLayers() > 0;
        float x = bounded && !Float.isNaN(hx) ? hx : b.exactCenterX(), y = bounded && !Float.isNaN(hy) && !Float.isNaN(hx) ? hy : b.exactCenterY();
        float full = radius > 0 ? radius : bounded ? (float) Math.hypot(Math.max(x - b.left, b.right - x), Math.max(y - b.top, b.bottom - y)) : (float) Math.hypot(b.width(), b.height()) / 2;
        float t = Math.min(1, (now - down) / (float) GROW), k = 1 - (1 - t) * (1 - t);
        Paint p = new Paint();
        int argb = color.getColorForState(getState(), color.getDefaultColor());
        // Like the platform, at most half as strong as a solid colour.
        float a = Math.min(argb >>> 24, 128);
        if (fading && now > up) a *= 1 - (now - up) / (float) FADE;
        p.setColor(argb & 0xffffff | (int) a << 24);
        c.save();
        if (bounded) { c.clipRect(b); Path o = outline(); if (o != null) c.clipPath(o); }
        c.drawCircle(x, y, full * (.3f + .7f * k), p);
        c.restore();
        if (t < 1 || fading) scheduleSelf(this::invalidateSelf, now + 16);
    }
    @Override Drawable copy() {
        RippleDrawable n = new RippleDrawable(color, null, mask == null ? null : mask.copy());
        copyInto(n);
        n.radius = radius;
        return n;
    }
}
