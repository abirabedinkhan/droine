package android.animation;

public abstract class Animator {
    public interface AnimatorListener {
        void onAnimationStart(Animator a);
        void onAnimationEnd(Animator a);
        void onAnimationCancel(Animator a);
        void onAnimationRepeat(Animator a);
    }
    protected final java.util.List<AnimatorListener> listeners = new java.util.ArrayList<>();
    public void addListener(AnimatorListener l) { listeners.add(l); }
    public void removeListener(AnimatorListener l) { listeners.remove(l); }
    public void removeAllListeners() { listeners.clear(); }
    public abstract void start();
    public abstract void cancel();
    public abstract void end();
    public abstract boolean isRunning();
    public abstract Animator setDuration(long d);
    public abstract long getDuration();
    public abstract void setInterpolator(TimeInterpolator i);
}
