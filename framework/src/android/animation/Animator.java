package android.animation;

public abstract class Animator implements Cloneable {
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
    public interface AnimatorPauseListener { void onAnimationPause(Animator a); void onAnimationResume(Animator a); }
    public static final long DURATION_INFINITE = -1;
    public java.util.ArrayList<AnimatorListener> getListeners() { return listeners.isEmpty() ? null : new java.util.ArrayList<>(listeners); }
    public long getStartDelay() { return 0; }
    public void setStartDelay(long d) {}
    public boolean isStarted() { return isRunning(); }
    public boolean isPaused() { return false; }
    public void pause() {}
    public void resume() {}
    public void addPauseListener(AnimatorPauseListener l) {}
    public void removePauseListener(AnimatorPauseListener l) {}
    public void setTarget(Object o) {}
    public void setupStartValues() {}
    public void setupEndValues() {}
    public TimeInterpolator getInterpolator() { return null; }
    public long getTotalDuration() { return getDuration(); }
    @Override public Animator clone() { throw new dev.droine.rt.UnsupportedError("Animator.clone", "not implemented"); }
}
