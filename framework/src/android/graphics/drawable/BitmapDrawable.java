package android.graphics.drawable;

import android.content.res.Resources;
import android.graphics.*;

public class BitmapDrawable extends Drawable {
    private final Bitmap b;
    private final float k;
    private final Paint p = new Paint();
    public BitmapDrawable(Resources r, Bitmap b) { this(b, 1); }
    public BitmapDrawable(Bitmap b) { this(b, 1); }
    @Deprecated public BitmapDrawable() { this((Bitmap) null, 1); }
    @Deprecated public BitmapDrawable(Resources r) { this((Bitmap) null, 1); }
    public BitmapDrawable(Resources r, java.io.InputStream i) { this(BitmapFactory.decodeStream(i), 1); }
    @Deprecated public BitmapDrawable(java.io.InputStream i) { this(null, i); }
    public BitmapDrawable(Resources r, String path) { this(BitmapFactory.decodeFile(path), 1); }
    @Deprecated public BitmapDrawable(String path) { this(null, path); }
    BitmapDrawable(Bitmap b, float scale) { this.b = b; k = scale; }
    public final Bitmap getBitmap() { return b; }
    @Override public int getIntrinsicWidth() { return b == null ? -1 : Math.round(b.getWidth() * k); }
    @Override public int getIntrinsicHeight() { return b == null ? -1 : Math.round(b.getHeight() * k); }
    @Override public void draw(Canvas c) { if (b != null) c.drawBitmap(b, null, getBounds(), p); }
    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { filter = f; mix(); }
    private ColorFilter filter;
    private android.content.res.ColorStateList tint;
    private void mix() { p.setColorFilter(filter != null || tint == null ? filter : new PorterDuffColorFilter(tint.getColorForState(getState(), tint.getDefaultColor()), PorterDuff.Mode.SRC_IN)); invalidateSelf(); }
    @Override public ColorFilter getColorFilter() { return filter; }
    @Override public void setTintList(android.content.res.ColorStateList c) { tint = c; mix(); }
    @Override public boolean isStateful() { return tint != null && tint.isStateful(); }
    @Override protected boolean onStateChange(int[] s) { if (!isStateful()) return false; mix(); return true; }
    @Override public int getAlpha() { return p.getAlpha(); }
    private BitmapDrawable(BitmapDrawable o) { this(o.b, o.k); p.setAlpha(o.p.getAlpha()); filter = o.filter; tint = o.tint; mix(); }
    @Override Drawable copy() { return new BitmapDrawable(this); }
}
