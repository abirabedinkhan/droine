package android.view.animation;

public class DecelerateInterpolator implements Interpolator {
    private final float k;
    public DecelerateInterpolator() { this(1); }
    public DecelerateInterpolator(float k) { this.k = k; }
    public float getInterpolation(float f) { return (float) (1 - Math.pow(1 - f, 2 * k)); }
}
