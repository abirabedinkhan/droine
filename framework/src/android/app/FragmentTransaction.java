package android.app;

import java.util.ArrayList;
import java.util.List;

public class FragmentTransaction {
    private final FragmentManager fm;
    private final List<Runnable> ops = new ArrayList<>();
    FragmentTransaction(FragmentManager f) { fm = f; }
    public FragmentTransaction add(Fragment f, String t) { ops.add(() -> fm.put(f, t)); return this; }
    public FragmentTransaction add(int id, Fragment f) { return add(id, f, null); }
    public FragmentTransaction add(int id, Fragment f, String t) { throw new dev.droine.rt.UnsupportedError("android.app.Fragment with a view", "not implemented"); }
    public FragmentTransaction replace(int id, Fragment f) { return add(id, f, null); }
    public FragmentTransaction replace(int id, Fragment f, String t) { return add(id, f, t); }
    public FragmentTransaction remove(Fragment f) { ops.add(() -> fm.drop(f)); return this; }
    public FragmentTransaction addToBackStack(String n) { return this; }
    public FragmentTransaction disallowAddToBackStack() { return this; }
    public boolean isEmpty() { return ops.isEmpty(); }
    public int commit() { new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> run()); return 1; }
    public int commitAllowingStateLoss() { return commit(); }
    public void commitNow() { run(); }
    public void commitNowAllowingStateLoss() { run(); }
    private void run() { List<Runnable> l = new ArrayList<>(ops); ops.clear(); l.forEach(Runnable::run); fm.pending.remove(this); }
    void flush() { run(); }
}
