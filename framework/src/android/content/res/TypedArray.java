package android.content.res;

import android.graphics.drawable.Drawable;
import android.util.TypedValue;

public class TypedArray implements AutoCloseable {
    private final Resources res;
    private final TypedValue[] v;
    private final Resources.Theme theme;
    TypedArray(Resources r, TypedValue[] v, Resources.Theme t) { res = r; this.v = v; theme = t; }
    /** The value at i, unresolved theme references included. */
    private TypedValue raw(int i) { return i >= 0 && i < v.length && v[i] != null && v[i].type != 0 ? v[i] : null; }
    /** The value at i for typed getters: an unresolved theme reference has none. */
    private TypedValue at(int i) { TypedValue x = raw(i); return x != null && x.type == TypedValue.TYPE_ATTRIBUTE ? null : x; }
    public int length() { return v.length; }
    public int getIndexCount() { int n = 0; for (int i = 0; i < v.length; i++) if (raw(i) != null) n++; return n; }
    public int getIndex(int k) { for (int i = 0; i < v.length; i++) if (raw(i) != null && k-- == 0) return i; return -1; }
    public boolean hasValue(int i) { return raw(i) != null; }
    public boolean hasValueOrEmpty(int i) { return v[i] != null; }
    public TypedValue peekValue(int i) { return raw(i); }
    public boolean getValue(int i, TypedValue out) { TypedValue x = raw(i); if (x != null) out.setTo(x); return x != null; }
    public int getType(int i) { TypedValue x = raw(i); return x == null ? 0 : x.type; }
    public CharSequence getText(int i) { TypedValue x = raw(i); return x == null ? null : x.coerceToString(); }
    public String getString(int i) { CharSequence s = getText(i); return s == null ? null : s.toString(); }
    public String getNonResourceString(int i) { return getString(i); }
    public int getInt(int i, int d) { TypedValue x = at(i); return x == null ? d : x.type == TypedValue.TYPE_FLOAT ? (int) x.getFloat() : x.type >= TypedValue.TYPE_FIRST_INT ? x.data : d; }
    public int getInteger(int i, int d) { return getInt(i, d); }
    public boolean getBoolean(int i, boolean d) { TypedValue x = at(i); return x == null || x.type < 16 ? d : x.data != 0; }
    public float getFloat(int i, float d) { TypedValue x = at(i); return x == null ? d : x.type == TypedValue.TYPE_FLOAT ? x.getFloat() : x.type >= 16 ? x.data : d; }
    public float getDimension(int i, float d) { TypedValue x = at(i); return x == null || x.type != TypedValue.TYPE_DIMENSION ? d : x.getDimension(res.getDisplayMetrics()); }
    public int getDimensionPixelSize(int i, int d) { TypedValue x = at(i); return x == null || x.type != TypedValue.TYPE_DIMENSION ? d : TypedValue.complexToDimensionPixelSize(x.data, res.getDisplayMetrics()); }
    public int getDimensionPixelOffset(int i, int d) { return (int) getDimension(i, d); }
    public int getLayoutDimension(int i, int d) { TypedValue x = at(i); return x == null ? d : x.type == TypedValue.TYPE_DIMENSION ? getDimensionPixelSize(i, d) : x.type >= 16 ? x.data : d; }
    public int getLayoutDimension(int i, String name) { if (at(i) == null) throw new UnsupportedOperationException("You must supply a " + name + " attribute."); return getLayoutDimension(i, 0); }
    public float getFraction(int i, int base, int pbase, float d) { TypedValue x = at(i); return x == null ? d : TypedValue.complexToFloat(x.data) * ((x.data & 15) == 0 ? base : pbase); }
    public int getColor(int i, int d) { ColorStateList c = getColorStateList(i); return c == null ? d : c.getDefaultColor(); }
    public ColorStateList getColorStateList(int i) { TypedValue x = at(i); return x == null ? null : x.isColorType() || x.string != null ? res.colors(x, theme) : null; }
    public Drawable getDrawable(int i) { TypedValue x = at(i); return x == null || x.type == TypedValue.TYPE_REFERENCE ? null : res.drawable(x, theme); }
    public int getResourceId(int i, int d) { TypedValue x = at(i); return x == null || x.resourceId == 0 ? d : x.resourceId; }
    public CharSequence[] getTextArray(int i) { int id = getResourceId(i, 0); return id == 0 ? null : res.getTextArray(id); }
    public Resources getResources() { return res; }
    public void recycle() {}
    public void close() {}
}
