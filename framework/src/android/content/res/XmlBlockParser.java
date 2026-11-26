package android.content.res;

import android.util.AttributeSet;
import android.util.TypedValue;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/** Pull parser over the event stream produced by the host. */
final class XmlBlockParser implements XmlResourceParser {
    private static final java.util.Map<Integer, String> NAMES = new java.util.HashMap<>();
    static {
        try {
            for (var f : android.R.attr.class.getFields()) if (f.getType() == int.class) NAMES.put(f.getInt(null), f.getName());
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }
    private record At(String ns, String name, int id, TypedValue v) {}
    private final ByteBuffer b;
    private final Resources res;
    private List<At> attrs = List.of();
    private String name, text;
    private int type = START_DOCUMENT, depth;
    XmlBlockParser(byte[] data, Resources r) { b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN); res = r; }
    public int next() {
        if (type == END_TAG) depth--;
        attrs = List.of();
        if (!b.hasRemaining()) return type = END_DOCUMENT;
        switch (b.get()) {
            case 1 -> {
                name = Resources.str(b);
                int n = b.getInt();
                List<At> l = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    String ns = Resources.str(b), nm = Resources.str(b);
                    int id = b.getInt();
                    TypedValue v = Resources.value(b);
                    if (v.type == TypedValue.TYPE_REFERENCE) v.resourceId = v.data;
                    // Optimised apps keep only the ids of attributes.
                    if (id >>> 24 == 1 && (nm == null || nm.isEmpty())) nm = NAMES.getOrDefault(id, "");
                    l.add(new At(ns, nm, id, v));
                }
                attrs = l;
                depth++;
                type = START_TAG;
            }
            case 2 -> { name = Resources.str(b); type = END_TAG; }
            default -> { text = Resources.str(b); type = TEXT; }
        }
        return type;
    }
    public int nextTag() { int t; do t = next(); while (t == TEXT); return t; }
    public int getEventType() { return type; }
    public int getDepth() { return depth; }
    public String getName() { return name; }
    public String getText() { return text; }
    public String getPositionDescription() { return "compiled XML <" + name + ">"; }
    public int getLineNumber() { return -1; }
    public void close() {}
    /** Host hook: the typed value of an attribute. */
    public boolean valueOf(String n, TypedValue out) { At a = find(null, n); if (a != null) out.setTo(a.v); return a != null; }
    TypedValue typed(int id) { for (At a : attrs) if (a.id == id) return a.v; return null; }
    private At find(String ns, String n) { for (At a : attrs) if (a.name.equals(n) && (ns == null || ns.equals(a.ns))) return a; return null; }
    private String text(TypedValue v) {
        if (v.type == TypedValue.TYPE_REFERENCE) return "@" + v.data;
        CharSequence c = v.coerceToString();
        return c == null ? null : c.toString();
    }
    public int getAttributeCount() { return attrs.size(); }
    public String getAttributeName(int i) { return attrs.get(i).name; }
    public String getAttributeNamespace(int i) { return attrs.get(i).ns; }
    public String getAttributeValue(int i) { return text(attrs.get(i).v); }
    public String getAttributeValue(String ns, String n) { At a = find(ns, n); return a == null ? null : text(a.v); }
    public int getAttributeNameResource(int i) { return attrs.get(i).id; }
    public int getAttributeResourceValue(int i, int d) { TypedValue v = attrs.get(i).v; return v.type == TypedValue.TYPE_REFERENCE ? v.data : d; }
    public int getAttributeResourceValue(String ns, String n, int d) { At a = find(ns, n); return a != null && a.v.type == TypedValue.TYPE_REFERENCE ? a.v.data : d; }
    public int getAttributeIntValue(String ns, String n, int d) { At a = find(ns, n); return a != null && a.v.type >= 16 ? a.v.data : d; }
    public boolean getAttributeBooleanValue(String ns, String n, boolean d) { At a = find(ns, n); return a != null && a.v.type >= 16 ? a.v.data != 0 : d; }
    public float getAttributeFloatValue(String ns, String n, float d) { At a = find(ns, n); return a == null ? d : a.v.type == TypedValue.TYPE_FLOAT ? a.v.getFloat() : d; }
    public int getAttributeIntValue(int i, int d) { TypedValue v = attrs.get(i).v; return v.type >= 16 ? v.data : d; }
    public int getAttributeUnsignedIntValue(int i, int d) { return getAttributeIntValue(i, d); }
    public int getAttributeUnsignedIntValue(String ns, String n, int d) { return getAttributeIntValue(ns, n, d); }
    public boolean getAttributeBooleanValue(int i, boolean d) { TypedValue v = attrs.get(i).v; return v.type >= 16 ? v.data != 0 : d; }
    public float getAttributeFloatValue(int i, float d) { TypedValue v = attrs.get(i).v; return v.type == TypedValue.TYPE_FLOAT ? v.getFloat() : d; }
    private static int list(TypedValue v, String[] options, int d) {
        if (v.type != TypedValue.TYPE_STRING) return v.type >= 16 ? v.data : d;
        int i = options == null ? -1 : java.util.Arrays.asList(options).indexOf(String.valueOf(v.string));
        return i < 0 ? d : i;
    }
    public int getAttributeListValue(int i, String[] options, int d) { return list(attrs.get(i).v, options, d); }
    public int getAttributeListValue(String ns, String n, String[] options, int d) { At a = find(ns, n); return a == null ? d : list(a.v, options, d); }
    public int getIdAttributeResourceValue(int d) { return getAttributeResourceValue(null, "id", d); }
    public int getStyleAttribute() { At a = find("", "style"); return a == null ? 0 : a.v.data; }
    /** True if the style is given as a theme attribute ("?attr/..."). */
    boolean styleFromTheme() { At a = find("", "style"); return a != null && a.v.type == android.util.TypedValue.TYPE_ATTRIBUTE; }
    public String getIdAttribute() { return getAttributeValue(null, "id"); }
    public String getClassAttribute() { return getAttributeValue("", "class"); }
    Resources resources() { return res; }
}
