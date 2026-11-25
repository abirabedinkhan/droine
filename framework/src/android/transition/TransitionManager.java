package android.transition;

import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import java.util.HashMap;
import java.util.Map;

/** Changes scenes, fading the new content in. */
public class TransitionManager {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private final Map<Scene, Transition> byScene = new HashMap<>();
    public TransitionManager() {}
    public static Transition getDefaultTransition() { return new AutoTransition(); }
    public void setDefaultTransition(Transition t) {}
    public void setTransition(Scene s, Transition t) { byScene.put(s, t); }
    public void setTransition(Scene from, Scene to, Transition t) { byScene.put(to, t); }
    public Transition getTransition(Scene s) { return byScene.getOrDefault(s, getDefaultTransition()); }
    public void transitionTo(Scene s) { go(s, getTransition(s)); }
    public static void go(Scene s) { go(s, getDefaultTransition()); }
    public static void go(Scene s, Transition t) {
        Scene old = Scene.getCurrentScene(s.getSceneRoot());
        if (old != null) old.exit();
        s.enter();
        run(s.getSceneRoot(), t, true);
    }
    public static void beginDelayedTransition(ViewGroup r) { beginDelayedTransition(r, null); }
    public static void beginDelayedTransition(ViewGroup r, Transition t) { run(r, t, false); }
    public static void endTransitions(ViewGroup r) {}
    private static void run(ViewGroup r, Transition t, boolean fade) {
        if (t == null) return;
        Transition c = t.clone();
        c.started();
        if (fade) {
            AlphaAnimation a = new AlphaAnimation(0, 1);
            a.setDuration(c.span());
            for (int i = 0; i < r.getChildCount(); i++) r.getChildAt(i).startAnimation(a);
        }
        MAIN.postDelayed(c::ended, c.span());
    }
}
