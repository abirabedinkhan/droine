package android.graphics.drawable;

import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.content.res.XmlResourceParser;
import android.graphics.*;
import android.util.TypedValue;

public abstract class Drawable implements Cloneable {
    public interface Callback {
        void invalidateDrawable(Drawable d);
        void scheduleDrawable(Drawable d, Runnable r, long when);
        void unscheduleDrawable(Drawable d, Runnable r);
    }
    private Rect bounds = new Rect();
    private Callback callback;
    private int[] state = {};
    private int level;
    private boolean visible = true;
    public abstract void draw(Canvas c);
    public abstract void setAlpha(int a);
    public abstract void setColorFilter(ColorFilter f);
    public int getOpacity() { return -3; }
    public void setColorFilter(int c, PorterDuff.Mode m) { setColorFilter(new PorterDuffColorFilter(c, m)); }
    public void clearColorFilter() { setColorFilter(null); }
    public void setTint(int c) { setTintList(ColorStateList.valueOf(c)); }
    public void setTintList(ColorStateList c) {}
    public void setTintMode(PorterDuff.Mode m) {}
    public static int resolveOpacity(int a, int b) { return a == b ? a : a == 0 || b == 0 ? 0 : a == -3 || b == -3 ? -3 : a == -2 || b == -2 ? -2 : -1; }
    public int getAlpha() { return 255; }
    public final Rect getBounds() { return bounds; }
    public void setBounds(int l, int t, int r, int b) { if (l != bounds.left || t != bounds.top || r != bounds.right || b != bounds.bottom) { bounds.set(l, t, r, b); onBoundsChange(bounds); } }
    public void setBounds(Rect r) { setBounds(r.left, r.top, r.right, r.bottom); }
    public final Rect copyBounds() { return new Rect(bounds); }
    protected void onBoundsChange(Rect r) {}
    public int getIntrinsicWidth() { return -1; }
    public int getIntrinsicHeight() { return -1; }
    public int getMinimumWidth() { return Math.max(0, getIntrinsicWidth()); }
    public int getMinimumHeight() { return Math.max(0, getIntrinsicHeight()); }
    public boolean getPadding(Rect r) { r.set(0, 0, 0, 0); return false; }
    public boolean isStateful() { return false; }
    public boolean setState(int[] s) { if (java.util.Arrays.equals(s, state)) return false; state = s; return onStateChange(s); }
    public int[] getState() { return state; }
    protected boolean onStateChange(int[] s) { return false; }
    public final boolean setLevel(int l) { level = l; return onLevelChange(l); }
    public final int getLevel() { return level; }
    protected boolean onLevelChange(int l) { return false; }
    public boolean setVisible(boolean v, boolean restart) { boolean c = v != visible; visible = v; return c; }
    public final boolean isVisible() { return visible; }
    public void jumpToCurrentState() {}
    public Drawable mutate() { return this; }
    public Drawable getCurrent() { return this; }
    public final void setCallback(Callback c) { callback = c; }
    public Callback getCallback() { return callback; }
    public void invalidateSelf() { if (callback != null) callback.invalidateDrawable(this); }

    private static final int[] SRC = {android.R.attr.src, android.R.attr.drawable, android.R.attr.color, android.R.attr.left, android.R.attr.top, android.R.attr.right, android.R.attr.bottom};

    /** Builds a drawable from a resource value. */
    public static Drawable load(Resources r, TypedValue v, Resources.Theme t) {
        if (v.isColorType()) return new ColorDrawable(v.data);
        String f = v.string == null ? "" : v.string.toString();
        if (f.endsWith(".xml")) {
            XmlResourceParser p = r.xml(f);
            while (p.next() != XmlResourceParser.START_TAG) if (p.getEventType() == XmlResourceParser.END_DOCUMENT) throw new Resources.NotFoundException(f);
            return inflate(r, p, t == null ? r.newTheme() : t);
        }
        if (f.startsWith("res/")) {
            byte[] b = dev.droine.host.Native.readEntry(f);
            Bitmap bmp = b == null ? null : BitmapFactory.decodeByteArray(b, 0, b.length);
            if (bmp == null) throw new Resources.NotFoundException("cannot decode " + f);
            int d = v.density == 0 ? 160 : v.density;
            float k = d >= 0xfffe ? 1 : r.getDisplayMetrics().densityDpi / (float) d;
            // As on Android the bitmap itself is made for the screen: apps (Compose's
            // painterResource) size pictures by the bitmap's pixels.
            if (k == 1) return new BitmapDrawable(bmp, 1);
            Bitmap fit = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.getWidth() * k)), Math.max(1, Math.round(bmp.getHeight() * k)), true);
            return new BitmapDrawable(fit, 1);
        }
        throw new Resources.NotFoundException("not a drawable: type " + v.type + " " + f);
    }

    static Drawable inflate(Resources r, XmlResourceParser p, Resources.Theme t) {
        String tag = p.getName();
        switch (tag) {
            case "shape": return GradientDrawable.inflate(r, p, t);
            case "vector": return VectorDrawable.inflate(r, p, t);
            case "color": case "bitmap": return child(r, p, t);
            case "selector": {
                StateListDrawable s = new StateListDrawable();
                int depth = p.getDepth();
                while (next(p, depth)) if (p.getName().equals("item")) { int[] spec = ColorStateList.stateSpec(p); s.addState(spec, child(r, p, t)); }
                return s;
            }
            case "ripple": case "layer-list": {
                RippleDrawable ripple = null;
                if (tag.equals("ripple")) {
                    TypedArray x = t.obtainStyledAttributes(p, new int[] {android.R.attr.color, android.R.attr.radius}, 0, 0);
                    ripple = new RippleDrawable(x.getColorStateList(0), null, null);
                    if (x.hasValue(1)) ripple.setRadius(x.getDimensionPixelSize(1, -1));
                }
                LayerDrawable l = ripple != null ? ripple : new LayerDrawable(new Drawable[0]);
                int depth = p.getDepth();
                while (next(p, depth))
                    if (p.getName().equals("item")) {
                        TypedArray a = t.obtainStyledAttributes(p, SRC, 0, 0);
                        int[] in = {a.getDimensionPixelOffset(3, 0), a.getDimensionPixelOffset(4, 0), a.getDimensionPixelOffset(5, 0), a.getDimensionPixelOffset(6, 0)};
                        int id = p.getAttributeResourceValue(null, "id", 0);
                        Drawable d = child(r, p, t);
                        if (id == android.R.id.mask && ripple != null) { ripple.setMask(d); continue; }
                        l.add(d, in);
                        if (id != 0) l.setId(l.getNumberOfLayers() - 1, id);
                    }
                return l;
            }
            case "inset": {
                TypedArray a = t.obtainStyledAttributes(p, new int[] {android.R.attr.inset, android.R.attr.insetLeft, android.R.attr.insetTop, android.R.attr.insetRight, android.R.attr.insetBottom}, 0, 0);
                int in = a.getDimensionPixelOffset(0, 0);
                return new InsetDrawable(child(r, p, t), a.getDimensionPixelOffset(1, in), a.getDimensionPixelOffset(2, in), a.getDimensionPixelOffset(3, in), a.getDimensionPixelOffset(4, in));
            }
            case "clip": return new ClipDrawable(child(r, p, t), android.view.Gravity.LEFT, ClipDrawable.HORIZONTAL);
            case "scale": return child(r, p, t);
            case "rotate": case "animated-rotate": { RotateDrawable d = new RotateDrawable(); d.setDrawable(child(r, p, t)); return d; }
            case "animation-list": {
                AnimationDrawable d = new AnimationDrawable();
                d.setOneShot(p.getAttributeBooleanValue(null, "oneshot", false));
                int depth = p.getDepth();
                while (next(p, depth)) if (p.getName().equals("item")) { int ms = p.getAttributeIntValue(null, "duration", 100); d.addFrame(child(r, p, t), ms); }
                return d;
            }
            default: {
                // A class of the app: <com.example.MyDrawable> or <drawable class="...">.
                String cls = tag.equals("drawable") ? p.getAttributeValue(null, "class") : tag.indexOf('.') > 0 ? tag : null;
                if (cls == null) throw new dev.droine.rt.UnsupportedError("drawable <" + tag + ">", "not implemented");
                Drawable d;
                try {
                    d = (Drawable) Class.forName(cls, true, Drawable.class.getClassLoader()).getDeclaredConstructor().newInstance();
                } catch (ReflectiveOperationException e) {
                    throw new RuntimeException("Error while inflating drawable " + cls, e);
                }
                try { d.inflate(r, p, p, t); } catch (Exception e) { throw new RuntimeException("Error while inflating drawable " + cls, e); }
                return d;
            }
        }
    }
    /** Moves to the next start tag inside the element at {@code depth}. */
    static boolean next(XmlResourceParser p, int depth) {
        for (int e; (e = p.next()) != XmlResourceParser.END_DOCUMENT; ) {
            if (e == XmlResourceParser.START_TAG) return true;
            if (e == XmlResourceParser.END_TAG && p.getDepth() <= depth) return false;
        }
        return false;
    }
    /** Drawable given by attribute or nested element of the current tag. */
    private static Drawable child(Resources r, XmlResourceParser p, Resources.Theme t) {
        TypedArray a = t.obtainStyledAttributes(p, SRC, 0, 0);
        Drawable d = null;
        for (int i : new int[] {1, 0}) if (d == null && a.hasValue(i)) d = a.getDrawable(i);
        if (d == null && a.hasValue(2)) d = new ColorDrawable(a.getColor(2, 0));
        int depth = p.getDepth();
        while (next(p, depth)) if (d == null) d = inflate(r, p, t);
        if (d == null) throw new dev.droine.rt.UnsupportedError("drawable item", "no drawable given");
        return d;
    }
    public abstract static class ConstantState {
        public abstract Drawable newDrawable();
        public Drawable newDrawable(Resources r) { return newDrawable(); }
        public Drawable newDrawable(Resources r, Resources.Theme t) { return newDrawable(); }
        public abstract int getChangingConfigurations();
        public boolean canApplyTheme() { return false; }
    }
    /** An independent drawable with the same content; itself if the kind cannot be copied. */
    Drawable copy() { return this; }
    final Drawable shallow() {
        try {
            Drawable d = (Drawable) clone();
            d.callback = null;
            d.bounds = new Rect();
            return d;
        } catch (CloneNotSupportedException e) {
            throw new AssertionError(e);
        }
    }
    public ConstantState getConstantState() {
        Drawable me = this;
        return new ConstantState() {
            public Drawable newDrawable() { return me.copy(); }
            public int getChangingConfigurations() { return 0; }
        };
    }
    public final void copyBounds(Rect r) { r.set(bounds); }
    public Rect getDirtyBounds() { return bounds; }
    public void getHotspotBounds(Rect r) { r.set(bounds); }
    public int getChangingConfigurations() { return 0; }
    public int getLayoutDirection() { return 0; }
    public boolean setLayoutDirection(int d) { return false; }
    public ColorFilter getColorFilter() { return null; }
    public boolean canApplyTheme() { return false; }
    public void applyTheme(Resources.Theme t) {}
    public boolean isAutoMirrored() { return false; }
    public boolean isFilterBitmap() { return true; }
    public Insets getOpticalInsets() { return Insets.NONE; }
    public Region getTransparentRegion() { return null; }
    public void getOutline(Outline o) { o.setRect(bounds); }
    public void setHotspot(float x, float y) {}
    public void setHotspotBounds(int l, int t, int r, int b) {}
    public void setDither(boolean b) {}
    public void setFilterBitmap(boolean b) {}
    public void setAutoMirrored(boolean b) {}
    public void setChangingConfigurations(int c) {}
    public void scheduleSelf(Runnable r, long when) { if (callback != null) callback.scheduleDrawable(this, r, when); }
    public void unscheduleSelf(Runnable r) { if (callback != null) callback.unscheduleDrawable(this, r); }
    public static Drawable createFromPath(String p) { Bitmap b = BitmapFactory.decodeFile(p); return b == null ? null : new BitmapDrawable(b); }
    /** Reads the drawable's XML. Classes of apps override it; the built-in ones are read by the framework. */
    public void inflate(android.content.res.Resources r, org.xmlpull.v1.XmlPullParser p, android.util.AttributeSet a, android.content.res.Resources.Theme t) throws org.xmlpull.v1.XmlPullParserException, java.io.IOException {}
    public void inflate(android.content.res.Resources r, org.xmlpull.v1.XmlPullParser p, android.util.AttributeSet a) throws org.xmlpull.v1.XmlPullParserException, java.io.IOException { inflate(r, p, a, null); }
}
