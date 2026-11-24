package android.view.animation;

public class AccelerateInterpolator implements Interpolator {
    private final float k;
    public AccelerateInterpolator() { this(1); }
    public AccelerateInterpolator(float k) { this.k = k; }
    public AccelerateInterpolator(android.content.Context c, android.util.AttributeSet a) { this(c.getResources(), c.getTheme(), a); }
    public AccelerateInterpolator(android.content.res.Resources r, android.content.res.Resources.Theme t, android.util.AttributeSet a) { k = a.getAttributeFloatValue("http://schemas.android.com/apk/res/android", "factor", 1); }
    public float getInterpolation(float f) { return (float) Math.pow(f, 2 * k); }
}
