package android.content;

import java.util.ArrayList;
import java.util.List;

public class IntentFilter {
    private final List<String> actions = new ArrayList<>(), cats = new ArrayList<>(), schemes = new ArrayList<>();
    private int priority;
    public IntentFilter() {}
    public IntentFilter(String a) { actions.add(a); }
    public final void addAction(String a) { actions.add(a); }
    public final void addCategory(String c) { cats.add(c); }
    public final void addDataScheme(String s) { schemes.add(s); }
    public final boolean hasAction(String a) { return actions.contains(a); }
    public final boolean hasDataScheme(String s) { return schemes.contains(s); }
    public final boolean hasCategory(String c) { return cats.contains(c); }
    public final boolean matchAction(String a) { return hasAction(a); }
    public final int countActions() { return actions.size(); }
    public final String getAction(int i) { return actions.get(i); }
    public final void setPriority(int p) { priority = p; }
    public final int getPriority() { return priority; }
}
