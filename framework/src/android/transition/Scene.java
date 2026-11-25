package android.transition;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import java.util.Map;
import java.util.WeakHashMap;

/** Content that replaces what a root shows. */
public final class Scene {
    private static final Map<ViewGroup, Scene> CURRENT = new WeakHashMap<>();
    private final ViewGroup root;
    private View layout;
    private int id = -1;
    private Context ctx;
    private Runnable enter, exit;
    public Scene(ViewGroup r) { root = r; }
    public Scene(ViewGroup r, View l) { root = r; layout = l; }
    public Scene(ViewGroup r, ViewGroup l) { this(r, (View) l); }
    public static Scene getSceneForLayout(ViewGroup r, int id, Context c) {
        Scene s = new Scene(r);
        s.id = id;
        s.ctx = c;
        return s;
    }
    public ViewGroup getSceneRoot() { return root; }
    public static Scene getCurrentScene(ViewGroup v) { return CURRENT.get(v); }
    public void enter() {
        if (id > 0 || layout != null) {
            root.removeAllViews();
            if (id > 0) LayoutInflater.from(ctx).inflate(id, root);
            else {
                if (layout.getParent() instanceof ViewGroup g) g.removeView(layout);
                root.addView(layout);
            }
        }
        if (enter != null) enter.run();
        CURRENT.put(root, this);
    }
    public void exit() { if (CURRENT.get(root) == this && exit != null) exit.run(); }
    public void setEnterAction(Runnable r) { enter = r; }
    public void setExitAction(Runnable r) { exit = r; }
}
