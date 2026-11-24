package android.app;

import android.os.Bundle;
import java.util.ArrayList;
import java.util.List;

public class FragmentManager {
    private final Activity host;
    private final List<Fragment> list = new ArrayList<>();
    final List<FragmentTransaction> pending = new ArrayList<>();
    private int state;
    FragmentManager(Activity a) { host = a; }
    public FragmentTransaction beginTransaction() { FragmentTransaction t = new FragmentTransaction(this); pending.add(t); return t; }
    public boolean executePendingTransactions() { boolean any = !pending.isEmpty(); for (FragmentTransaction t : new ArrayList<>(pending)) t.flush(); return any; }
    public Fragment findFragmentByTag(String t) { for (Fragment f : list) if (t != null && t.equals(f.tag)) return f; return null; }
    public Fragment findFragmentById(int id) { return null; }
    public List<Fragment> getFragments() { return new ArrayList<>(list); }
    public boolean isDestroyed() { return host.isDestroyed(); }
    public boolean isStateSaved() { return false; }
    public int getBackStackEntryCount() { return 0; }
    public void popBackStack() {}
    public boolean popBackStackImmediate() { return false; }
    void put(Fragment f, String t) { f.host = host; f.tag = t; list.add(f); f.to(state, null); }
    void drop(Fragment f) { if (list.remove(f)) { f.to(0, null); f.host = null; } }
    void move(int s, Bundle b) { state = s; for (Fragment f : new ArrayList<>(list)) f.to(s, b); }
}
