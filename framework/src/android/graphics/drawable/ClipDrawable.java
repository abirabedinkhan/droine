package android.graphics.drawable;

import android.graphics.*;
import android.view.Gravity;

/** Shows the part of a drawable given by its level (0 to 10000). */
public class ClipDrawable extends DrawableWrapper {
    public static final int HORIZONTAL = 1, VERTICAL = 2;
    private final int gravity, dir;
    public ClipDrawable(Drawable d, int g, int o) { super(d); gravity = g; dir = o; }
    @Override protected boolean onLevelChange(int l) { super.onLevelChange(l); invalidateSelf(); return true; }
    @Override public void draw(Canvas c) {
        if (getLevel() == 0) return;
        Rect b = getBounds(), r = new Rect();
        int w = (dir & HORIZONTAL) != 0 ? b.width() * getLevel() / 10000 : b.width(), h = (dir & VERTICAL) != 0 ? b.height() * getLevel() / 10000 : b.height();
        Gravity.apply(gravity, w, h, b, r);
        c.save();
        c.clipRect(r);
        super.draw(c);
        c.restore();
    }
}
