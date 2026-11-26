package android.view;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.XmlResourceParser;
import android.util.AttributeSet;
import android.widget.CheckedTextView;
import android.widget.TextView;
import java.lang.reflect.InvocationTargetException;

public class LayoutInflater {
    public interface Factory { View onCreateView(String n, Context c, AttributeSet a); }
    public interface Factory2 extends Factory { View onCreateView(View p, String n, Context c, AttributeSet a); }
    private static final int[] THEME = {android.R.attr.theme};
    private static final String[] PACKAGES = {"android.widget.", "android.view.", "android.webkit."};
    private final Context ctx;
    private Factory2 mFactory2;
    private Factory mFactory;
    /** Android's field: [context, attributes] of the view being made; factories set the context. */
    final Object[] mConstructorArgs = new Object[2];
    public LayoutInflater(Context c) { ctx = c; }
    public static LayoutInflater from(Context c) { return (LayoutInflater) c.getSystemService(Context.LAYOUT_INFLATER_SERVICE); }
    private boolean mFactorySet;
    public LayoutInflater cloneInContext(Context c) { LayoutInflater l = new LayoutInflater(c); l.mFactory = mFactory; l.mFactory2 = mFactory2; return l; }
    public Context getContext() { return ctx; }
    public final Factory getFactory() { return mFactory; }
    public final Factory2 getFactory2() { return mFactory2; }
    /** As on Android: once per inflater, and a factory set on a copy goes before the copied ones. */
    public void setFactory(Factory f) {
        if (mFactorySet) throw new IllegalStateException("A factory has already been set on this LayoutInflater");
        if (f == null) throw new NullPointerException("Given factory can not be null");
        mFactorySet = true;
        mFactory = mFactory == null ? f : new FactoryMerger(f, null, mFactory, mFactory2);
    }
    public void setFactory2(Factory2 f) {
        if (mFactorySet) throw new IllegalStateException("A factory has already been set on this LayoutInflater");
        if (f == null) throw new NullPointerException("Given factory can not be null");
        mFactorySet = true;
        if (mFactory == null) mFactory = mFactory2 = f;
        else mFactory = mFactory2 = new FactoryMerger(f, f, mFactory, mFactory2);
    }
    /** Android's merger of a new factory with the ones copied from another inflater (field names as there). */
    private static class FactoryMerger implements Factory2 {
        private final Factory mF1, mF2;
        private final Factory2 mF12, mF22;
        FactoryMerger(Factory f1, Factory2 f12, Factory f2, Factory2 f22) { mF1 = f1; mF2 = f2; mF12 = f12; mF22 = f22; }
        @Override public View onCreateView(String name, Context c, AttributeSet a) {
            View v = mF1.onCreateView(name, c, a);
            return v != null ? v : mF2.onCreateView(name, c, a);
        }
        @Override public View onCreateView(View parent, String name, Context c, AttributeSet a) {
            View v = mF12 != null ? mF12.onCreateView(parent, name, c, a) : mF1.onCreateView(name, c, a);
            if (v != null) return v;
            return mF22 != null ? mF22.onCreateView(parent, name, c, a) : mF2.onCreateView(name, c, a);
        }
    }
    public View inflate(int res, ViewGroup root) { return inflate(res, root, root != null); }
    public View inflate(int res, ViewGroup root, boolean attach) {
        View b = builtin(res);
        if (b != null) { if (root != null && attach) { root.addView(b); return root; } return b; }
        return inflate(ctx.getResources().getLayout(res), root, attach);
    }
    /** Framework list layouts. */
    private View builtin(int res) {
        if (res >>> 24 != 1) return null;
        float d = ctx.getResources().getDisplayMetrics().density;
        TextView t = res == android.R.layout.simple_list_item_1 || res == android.R.layout.simple_spinner_item || res == android.R.layout.simple_spinner_dropdown_item ? new TextView(ctx)
            : res == android.R.layout.simple_list_item_single_choice || res == android.R.layout.simple_list_item_multiple_choice || res == android.R.layout.simple_list_item_checked ? new CheckedTextView(ctx) : null;
        if (t == null) throw new dev.droine.rt.UnsupportedError("framework layout 0x" + Integer.toHexString(res), "not provided");
        t.setId(android.R.id.text1);
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinimumHeight((int) (48 * d));
        t.setPadding((int) (16 * d), 0, (int) (16 * d), 0);
        t.setLayoutParams(new ViewGroup.LayoutParams(-1, -2));
        return t;
    }
    public View inflate(XmlResourceParser p, ViewGroup root, boolean attach) {
        while (p.next() != XmlResourceParser.START_TAG) if (p.getEventType() == XmlResourceParser.END_DOCUMENT) throw new InflateException("No start tag found!");
        if (p.getName().equals("merge")) {
            if (root == null || !attach) throw new InflateException("<merge /> can be used only with a valid ViewGroup root and attachToRoot=true");
            children(p, root);
            return root;
        }
        View v = create(root, p.getName(), ctx, p);
        ViewGroup.LayoutParams lp = root == null ? null : root.generateLayoutParams(p);
        if (lp != null && !attach) v.setLayoutParams(lp);
        if (v instanceof ViewGroup g) children(p, g); else skip(p);
        v.onFinishInflate();
        if (root != null && attach) { root.addView(v, lp); return root; }
        return v;
    }
    private static void skip(XmlResourceParser p) {
        int d = p.getDepth();
        for (int e; (e = p.next()) != XmlResourceParser.END_DOCUMENT && !(e == XmlResourceParser.END_TAG && p.getDepth() <= d); ) { }
    }
    private void children(XmlResourceParser p, ViewGroup g) {
        int d = p.getDepth();
        for (int e; (e = p.next()) != XmlResourceParser.END_DOCUMENT && !(e == XmlResourceParser.END_TAG && p.getDepth() <= d); ) {
            if (e != XmlResourceParser.START_TAG) continue;
            switch (p.getName()) {
                case "include" -> {
                    int layout = p.getAttributeResourceValue("", "layout", 0), id = p.getAttributeResourceValue(null, "id", 0);
                    boolean own = p.getAttributeValue(null, "layout_width") != null;
                    ViewGroup.LayoutParams lp = own ? g.generateLayoutParams(p) : null;
                    int vis = g.getContext().obtainStyledAttributes(p, new int[] {android.R.attr.visibility}).getInt(0, -1);
                    skip(p);
                    int n = g.getChildCount();
                    inflate(layout, g, true);
                    View v = g.getChildAt(n);
                    if (v != null && g.getChildCount() == n + 1) { if (id != 0) v.setId(id); if (lp != null) v.setLayoutParams(lp); if (vis >= 0) v.setVisibility(vis == 0 ? View.VISIBLE : vis == 1 ? View.INVISIBLE : View.GONE); }
                }
                case "requestFocus" -> { skip(p); g.requestFocus(); }
                case "tag" -> skip(p);
                default -> {
                    View v = create(g, p.getName(), g.getContext(), p);
                    ViewGroup.LayoutParams lp = g.generateLayoutParams(p);
                    if (v instanceof ViewGroup x) children(p, x); else skip(p);
                    v.onFinishInflate();
                    g.addView(v, lp);
                }
            }
        }
    }
    private View create(View parent, String name, Context c, XmlResourceParser p) {
        if (name.equals("view")) name = p.getClassAttribute();
        int th = c.obtainStyledAttributes(p, THEME).getResourceId(0, 0);
        if (th != 0 && p.getAttributeResourceValue(null, "theme", 0) != 0) c = new ContextThemeWrapper(c, th);
        View v = mFactory2 != null ? mFactory2.onCreateView(parent, name, c, p) : mFactory != null ? mFactory.onCreateView(name, c, p) : null;
        if (v == null) {
            // Activities make the views of fragments, also for contexts that wrap them.
            Context at = ctx;
            while (!(at instanceof android.app.Activity) && at instanceof ContextWrapper w && w.getBaseContext() != null) at = w.getBaseContext();
            if (at instanceof Factory2 a) v = a.onCreateView(parent, name, c, p);
        }
        if (v != null) return v;
        if (name.equals("fragment")) throw new dev.droine.rt.UnsupportedError("<fragment>", "framework fragments are not implemented");
        if (name.indexOf('.') >= 0) return stub(make(name, c, p), c);
        for (String k : PACKAGES) {
            try {
                Class.forName(k + name);
            } catch (ClassNotFoundException e) {
                continue;
            }
            return stub(make(k + name, c, p), c);
        }
        throw new dev.droine.rt.UnsupportedError("<" + name + ">", "view class is not implemented");
    }
    /** As on Android, view stubs inflate with a copy of the inflater that made them. */
    private View stub(View v, Context c) {
        if (v instanceof ViewStub s && s.getLayoutInflater() == null) s.setLayoutInflater(cloneInContext(c));
        return v;
    }
    private static View make(String n, Context c, AttributeSet a) {
        try {
            return (View) Class.forName(n).getConstructor(Context.class, AttributeSet.class).newInstance(c, a);
        } catch (InvocationTargetException e) {
            throw new InflateException("Error inflating class " + n, e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new InflateException("Error inflating class " + n, e);
        }
    }
    protected LayoutInflater(LayoutInflater o, Context c) { ctx = c; mFactory = o.mFactory; mFactory2 = o.mFactory2; }
    /** Creates a view by class name; null when the class does not exist. */
    public final View createView(Context c, String name, String prefix, AttributeSet a) throws ClassNotFoundException { Class.forName(prefix == null ? name : prefix + name); return stub(make(prefix == null ? name : prefix + name, c, a), c); }
    public final View createView(String name, String prefix, AttributeSet a) throws ClassNotFoundException {
        return createView(mConstructorArgs[0] instanceof Context c ? c : ctx, name, prefix, a);
    }
    protected View onCreateView(String n, AttributeSet a) throws ClassNotFoundException { for (String p : PACKAGES) { try { return createView(n, p, a); } catch (ClassNotFoundException e) { continue; } } throw new ClassNotFoundException(n); }
    protected View onCreateView(View p, String n, AttributeSet a) throws ClassNotFoundException { return onCreateView(n, a); }
}
