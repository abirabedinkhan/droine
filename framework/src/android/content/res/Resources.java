package android.content.res;

import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import dev.droine.host.Native;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class Resources {
    public static class NotFoundException extends RuntimeException {
        public NotFoundException() {}
        public NotFoundException(String m) { super(m); }
    }
    /** A bag: style, array or plurals. */
    static final class Bag { int parent; final Map<Integer, TypedValue> items = new java.util.LinkedHashMap<>(); }
    /** One configuration for the app: subclasses (apps wrap Resources) see the same night mode and size. */
    private static final Configuration CONFIG = new Configuration();
    private static final Resources SYSTEM = new Resources();
    private final DisplayMetrics metrics = new DisplayMetrics();
    private final Configuration config = CONFIG;
    private final AssetManager assets = new AssetManager();
    /** Android's field; some apps set it by reflection on their Resources subclasses. */
    @SuppressWarnings("unused") private ClassLoader mClassLoader = Resources.class.getClassLoader();

    private Resources() {}
    /** All instances share the app's resources. */
    public Resources(AssetManager a, DisplayMetrics m, Configuration c) { update(m.widthPixels, m.heightPixels, m.density); }
    public static Resources getSystem() { return SYSTEM; }
    /**
     * Applies the night bits of a configuration an app asks for (AppCompat's night mode). Resources
     * are shared by the whole app, so this switches all of it, as setDefaultNightMode does.
     */
    public static void night(Configuration c) {
        if (c == null || (c.uiMode & Configuration.UI_MODE_NIGHT_MASK) == 0) return;
        int want = c.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        Configuration now = SYSTEM.config;
        if ((now.uiMode & Configuration.UI_MODE_NIGHT_MASK) == want) return;
        now.uiMode = now.uiMode & ~Configuration.UI_MODE_NIGHT_MASK | want;
        try { Native.setNight(want == Configuration.UI_MODE_NIGHT_YES); } catch (Throwable t) { /* tests without a host */ }
    }
    public DisplayMetrics getDisplayMetrics() { return metrics; }
    public Configuration getConfiguration() { return config; }
    public AssetManager getAssets() { return assets; }
    /** Called by the host when the window size or density changes. */
    public void update(int w, int h, float density) {
        metrics.set(w, h, density);
        config.screenWidthDp = (int) (w / density);
        config.screenHeightDp = (int) (h / density);
        config.smallestScreenWidthDp = Math.min(config.screenWidthDp, config.screenHeightDp);
        config.orientation = w > h ? 2 : 1;
        config.densityDpi = metrics.densityDpi;
    }

    static String str(ByteBuffer b) {
        int n = b.getInt();
        if (n < 0) return null;
        byte[] s = new byte[n];
        b.get(s);
        return new String(s, StandardCharsets.UTF_8);
    }
    static TypedValue value(ByteBuffer b) {
        int t = b.get() & 255, d = b.getInt();
        return new TypedValue(t, d, str(b));
    }
    /** A TypedValue, a Bag, or null. */
    static Object raw(int id) {
        if (id >>> 24 == 1) return FrameworkRes.value(id);
        byte[] r = Native.resValue(id);
        if (r == null) return null;
        ByteBuffer b = ByteBuffer.wrap(r).order(ByteOrder.LITTLE_ENDIAN);
        int kind = b.get(), density = b.getChar();
        if (kind == 1) {
            TypedValue v = value(b);
            v.density = density;
            v.resourceId = id;
            return v;
        }
        Bag g = new Bag();
        g.parent = b.getInt();
        for (int n = b.getInt(); n > 0; n--) { int k = b.getInt(); g.items.put(k, value(b)); }
        return g;
    }
    private static NotFoundException missing(int id) {
        String n = id >>> 24 == 1 ? " (framework resource not provided by Droine)" : " " + Native.resName(id);
        return new NotFoundException("Resource ID #0x" + Integer.toHexString(id) + n);
    }
    static TypedValue resolve(int id, Theme t) {
        int cur = id;
        for (int i = 0; i < 20; i++) {
            if (!(raw(cur) instanceof TypedValue v)) throw missing(cur);
            if (v.type == TypedValue.TYPE_REFERENCE && v.data != 0) { cur = v.data; continue; }
            if (v.type == TypedValue.TYPE_ATTRIBUTE && t != null) {
                TypedValue o = t.attr(v.data);
                if (o == null) throw missing(v.data);
                return o;
            }
            v.resourceId = cur;
            return v;
        }
        throw missing(id);
    }
    private Bag bag(int id) {
        for (int i = 0; i < 20; i++) {
            Object o = raw(id);
            if (o instanceof Bag b) return b;
            if (o instanceof TypedValue v && v.type == TypedValue.TYPE_REFERENCE) { id = v.data; continue; }
            break;
        }
        throw missing(id);
    }
    public void getValue(int id, TypedValue out, boolean resolve) { out.setTo(resolve(id, null)); }
    public CharSequence getText(int id) { CharSequence s = resolve(id, null).coerceToString(); if (s == null) throw missing(id); return s; }
    public CharSequence getText(int id, CharSequence d) { try { return getText(id); } catch (NotFoundException e) { return d; } }
    public String getString(int id) { return getText(id).toString(); }
    public String getString(int id, Object... a) { return String.format(getString(id), a); }
    public int getInteger(int id) { return resolve(id, null).data; }
    public boolean getBoolean(int id) { return resolve(id, null).data != 0; }
    public float getDimension(int id) { return resolve(id, null).getDimension(metrics); }
    public int getDimensionPixelSize(int id) { return TypedValue.complexToDimensionPixelSize(resolve(id, null).data, metrics); }
    public int getDimensionPixelOffset(int id) { return (int) getDimension(id); }
    public float getFloat(int id) { return resolve(id, null).getFloat(); }
    public int getColor(int id) { return getColor(id, null); }
    public int getColor(int id, Theme t) { return getColorStateList(id, t).getDefaultColor(); }
    public ColorStateList getColorStateList(int id) { return getColorStateList(id, null); }
    public ColorStateList getColorStateList(int id, Theme t) { return colors(resolve(id, t), t); }
    ColorStateList colors(TypedValue v, Theme t) {
        if (v.isColorType()) return ColorStateList.valueOf(v.data);
        if (v.string != null && v.string.toString().endsWith(".xml")) return ColorStateList.inflate(this, xml(v.string.toString()), t);
        throw new NotFoundException("not a color: type 0x" + Integer.toHexString(v.type));
    }
    public Drawable getDrawable(int id) { return getDrawable(id, null); }
    public Drawable getDrawable(int id, Theme t) { return drawable(resolve(id, t), t); }
    public Drawable drawable(TypedValue v, Theme t) { return Drawable.load(this, v, t); }
    public String[] getStringArray(int id) { return bag(id).items.values().stream().map(v -> deref(v).coerceToString()).map(s -> s == null ? null : s.toString()).toArray(String[]::new); }
    public CharSequence[] getTextArray(int id) { return bag(id).items.values().stream().map(v -> deref(v).coerceToString()).toArray(CharSequence[]::new); }
    public int[] getIntArray(int id) { return bag(id).items.values().stream().mapToInt(v -> deref(v).data).toArray(); }
    public TypedArray obtainTypedArray(int id) { return new TypedArray(this, bag(id).items.values().stream().map(this::deref).toArray(TypedValue[]::new), null); }
    /** Follows a reference to its value; one to a bag (another array, a style) stays a reference, as on Android. */
    private TypedValue deref(TypedValue v) {
        if (v.type != TypedValue.TYPE_REFERENCE || v.data == 0) return v;
        int cur = v.data;
        for (int i = 0; i < 20 && raw(cur) instanceof TypedValue r && r.type == TypedValue.TYPE_REFERENCE && r.data != 0; i++) cur = r.data;
        if (raw(cur) instanceof Bag) { TypedValue o = new TypedValue(TypedValue.TYPE_REFERENCE, cur, null); o.resourceId = cur; return o; }
        return resolve(cur, null);
    }
    /** The lookup; the other forms call it, as on Android, so subclasses can override either. */
    public CharSequence getQuantityText(int id, int n) {
        Bag b = bag(id);
        // ResTable_map::ATTR_ONE and ATTR_OTHER. Only the English rule is implemented.
        TypedValue v = n == 1 ? b.items.get(0x01000006) : null;
        if (v == null) v = b.items.get(0x01000004);
        if (v == null) throw missing(id);
        return deref(v).coerceToString();
    }
    public String getQuantityString(int id, int n) { return getQuantityText(id, n).toString(); }
    public String getQuantityString(int id, int n, Object... a) { return String.format(getQuantityText(id, n).toString(), a); }
    public XmlResourceParser getAnimation(int id) { return getXml(id); }
    public Drawable getDrawableForDensity(int id, int d) { return getDrawable(id); }
    public Drawable getDrawableForDensity(int id, int d, Theme t) { return getDrawable(id, t); }
    public void getValueForDensity(int id, int d, TypedValue out, boolean r) { getValue(id, out, r); }
    public void getValue(String n, TypedValue out, boolean r) { int id = getIdentifier(n, "string", null); if (id == 0) throw new NotFoundException(n); getValue(id, out, r); }
    public float getFraction(int id, int base, int pbase) { int c = resolve(id, null).data; return TypedValue.complexToFloat(c) * ((c & 15) == 0 ? base : pbase); }
    public android.graphics.Typeface getFont(int id) { return android.graphics.Typeface.DEFAULT; }
    public InputStream openRawResource(int id, TypedValue v) { getValue(id, v, true); return openRawResource(id); }
    /** Apps change language this way; the window's size and density stay. */
    public void updateConfiguration(Configuration c, DisplayMetrics m) { night(c); if (c != null && c.locale != null) { config.locale = c.locale; java.util.Locale.setDefault(c.locale); } }
    public XmlResourceParser getLayout(int id) { return getXml(id); }
    public XmlResourceParser getXml(int id) { return xml(resolve(id, null).string.toString()); }
    public XmlResourceParser xml(String path) {
        byte[] b = path.startsWith("droine:") ? FrameworkRes.xml(path.substring(7)) : Native.resXml(path);
        if (b == null) throw new NotFoundException("File " + path);
        return new XmlBlockParser(b, this);
    }
    public AssetFileDescriptor openRawResourceFd(int id) {
        String path = resolve(id, null).string.toString();
        byte[] b = Native.readEntry(path);
        if (b == null) throw missing(id);
        try {
            return AssetFileDescriptor.of(path, b);
        } catch (java.io.IOException e) {
            throw (NotFoundException) new NotFoundException("File " + path).initCause(e);
        }
    }
    public InputStream openRawResource(int id) {
        byte[] b = Native.readEntry(resolve(id, null).string.toString());
        if (b == null) throw missing(id);
        return new ByteArrayInputStream(b);
    }
    public String getResourceName(int id) { String n = Native.resName(id); if (n == null) throw missing(id); return n; }
    public String getResourceEntryName(int id) { String n = getResourceName(id); return n.substring(n.indexOf('/') + 1); }
    public String getResourceTypeName(int id) { String n = getResourceName(id); return n.substring(n.indexOf(':') + 1, n.indexOf('/')); }
    public String getResourcePackageName(int id) { String n = getResourceName(id); return n.substring(0, n.indexOf(':')); }
    public int getIdentifier(String name, String type, String pkg) {
        // A number is an id already, as on Android.
        try { return Integer.parseInt(name); } catch (NumberFormatException e) { /* a name */ }
        if (name.contains(":")) name = name.substring(name.indexOf(':') + 1);
        if (name.contains("/")) { type = name.substring(0, name.indexOf('/')); name = name.substring(name.indexOf('/') + 1); }
        return "android".equals(pkg) ? 0 : Native.resFind(type, name);
    }
    public final Theme newTheme() { return new Theme(); }
    public TypedArray obtainAttributes(AttributeSet set, int[] attrs) { return newTheme().obtainStyledAttributes(set, attrs, 0, 0); }

    public final class Theme {
        private final Map<Integer, TypedValue> map = new HashMap<>();
        private boolean dark, bar = true;
        public void rebase() {}
        public int getChangingConfigurations() { return 0; }
        public Resources getResources() { return Resources.this; }
        /** Host hook: whether windows with this theme have an action bar. */
        public boolean wantsActionBar() {
            TypedValue no = attr(android.R.attr.windowNoTitle), ab = attr(android.R.attr.windowActionBar);
            return (no == null || no.data == 0) && (ab == null ? bar : ab.data != 0);
        }
        public void setTo(Theme t) { map.clear(); map.putAll(t.map); dark = t.dark; bar = t.bar; }
        public void applyStyle(int id, boolean force) {
            Map<Integer, TypedValue> s = new HashMap<>();
            collect(id, s, 0, true);
            s.forEach((k, v) -> { if (force) map.put(k, v); else map.putIfAbsent(k, v); });
        }
        private void collect(int id, Map<Integer, TypedValue> out, int depth, boolean isTheme) {
            if (id == 0 || depth > 40) return;
            if (id >>> 24 == 1) { if (isTheme) { dark = FrameworkRes.isDark(id); bar = FrameworkRes.hasBar(id); } return; }
            if (!(raw(id) instanceof Bag b)) return;
            collect(b.parent, out, depth + 1, isTheme);
            out.putAll(b.items);
        }
        TypedValue attr(int id) {
            for (int i = 0; i < 20; i++) {
                TypedValue v = map.get(id);
                if (v == null) v = FrameworkRes.themeAttr(id, dark);
                if (v == null) return null;
                if (v.type == TypedValue.TYPE_ATTRIBUTE) { id = v.data; continue; }
                return follow(v);
            }
            return null;
        }
        private TypedValue follow(TypedValue v) {
            if (v.type == TypedValue.TYPE_ATTRIBUTE) return attr(v.data);
            if (v.type != TypedValue.TYPE_REFERENCE) return v;
            if (v.data == 0) return new TypedValue(0, 0, null);
            Object o = raw(v.data);
            if (o instanceof TypedValue t && t.type == TypedValue.TYPE_REFERENCE) return follow(t);
            if (o instanceof TypedValue t && t.type == TypedValue.TYPE_ATTRIBUTE) return attr(t.data);
            if (o instanceof TypedValue t) { t.resourceId = v.data; return t; }
            // Styles, ids and unknown framework resources stay references.
            TypedValue r = new TypedValue(TypedValue.TYPE_REFERENCE, v.data, null);
            r.resourceId = v.data;
            return r;
        }
        public boolean resolveAttribute(int id, TypedValue out, boolean resolveRefs) {
            TypedValue v = attr(id);
            if (v == null) return false;
            out.setTo(v);
            return true;
        }
        public Drawable getDrawable(int id) { return Resources.this.getDrawable(id, this); }
        public TypedArray obtainStyledAttributes(int[] attrs) { return obtainStyledAttributes(null, attrs, 0, 0); }
        public TypedArray obtainStyledAttributes(int style, int[] attrs) { return obtainStyledAttributes(null, attrs, 0, style); }
        public TypedArray obtainStyledAttributes(AttributeSet set, int[] attrs, int defAttr, int defRes) {
            Map<Integer, TypedValue> st = new HashMap<>();
            if (defAttr != 0) {
                TypedValue v = attr(defAttr);
                collect(v != null && v.type == TypedValue.TYPE_REFERENCE ? v.data : defRes, st, 0, false);
            } else collect(defRes, st, 0, false);
            XmlBlockParser x = set instanceof XmlBlockParser b ? b : null;
            if (x != null && x.getStyleAttribute() != 0) {
                int style = x.getStyleAttribute();
                if (x.styleFromTheme()) { TypedValue v = attr(style); style = v != null && v.type == TypedValue.TYPE_REFERENCE ? v.data : 0; }
                collect(style, st, 0, false);
            }
            TypedValue[] out = new TypedValue[attrs.length];
            for (int i = 0; i < attrs.length; i++) {
                TypedValue v = x == null ? null : x.typed(attrs[i]);
                if (v == null) v = st.get(attrs[i]);
                TypedValue r = v != null ? follow(v) : attr(attrs[i]);
                // A theme reference the theme cannot resolve stays a reference, as on Android:
                // getString gives "?id" (skin libraries look for it).
                if (r == null && v != null && v.type == TypedValue.TYPE_ATTRIBUTE) r = v;
                out[i] = r;
            }
            return new TypedArray(Resources.this, out, this);
        }
    }
}
