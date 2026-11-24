package android.graphics.drawable;

public class TransitionDrawable extends LayerDrawable {
    public TransitionDrawable(Drawable[] d) { super(d); }
    public void startTransition(int ms) { invalidateSelf(); }
    public void resetTransition() {}
    public void reverseTransition(int ms) {}
    public void setCrossFadeEnabled(boolean b) {}
}
