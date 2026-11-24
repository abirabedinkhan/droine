package android.graphics.drawable;

import android.content.res.Resources;
import android.graphics.*;

public class BitmapDrawable extends Drawable {
    private final Bitmap b;
    private final float k;
    private final Paint p = new Paint();
    public BitmapDrawable(Resources r, Bitmap b) { this(b, 1); }
    public BitmapDrawable(Bitmap b) { this(b, 1); }
    BitmapDrawable(Bitmap b, float scale) { this.b = b; k = scale; }
    public final Bitmap getBitmap() { return b; }
    @Override public int getIntrinsicWidth() { return Math.round(b.getWidth() * k); }
    @Override public int getIntrinsicHeight() { return Math.round(b.getHeight() * k); }
    @Override public void draw(Canvas c) { c.drawBitmap(b, null, getBounds(), p); }
    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) {}
}
