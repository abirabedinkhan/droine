package android.view.animation;

public class AccelerateInterpolator implements Interpolator {
    private final float k;
    public AccelerateInterpolator() { this(1); }
    public AccelerateInterpolator(float k) { this.k = k; }
    public float getInterpolation(float f) { return (float) Math.pow(f, 2 * k); }
}
