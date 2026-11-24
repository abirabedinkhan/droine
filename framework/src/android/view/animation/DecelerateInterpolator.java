package android.view.animation;

public class DecelerateInterpolator implements Interpolator {
    private final float k;
    public DecelerateInterpolator() { this(1); }
    public DecelerateInterpolator(float k) { this.k = k; }
    public DecelerateInterpolator(android.content.Context c, android.util.AttributeSet a) { this(c.getResources(), c.getTheme(), a); }
    public DecelerateInterpolator(android.content.res.Resources r, android.content.res.Resources.Theme t, android.util.AttributeSet a) { k = a.getAttributeFloatValue("http://schemas.android.com/apk/res/android", "factor", 1); }
    public float getInterpolation(float f) { return (float) (1 - Math.pow(1 - f, 2 * k)); }
}
