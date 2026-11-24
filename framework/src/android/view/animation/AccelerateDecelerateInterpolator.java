package android.view.animation;

public class AccelerateDecelerateInterpolator implements Interpolator {
    public AccelerateDecelerateInterpolator() {}
    public AccelerateDecelerateInterpolator(android.content.Context c, android.util.AttributeSet a) {}
    public float getInterpolation(float f) { return (float) (Math.cos((f + 1) * Math.PI) / 2 + .5); } }
