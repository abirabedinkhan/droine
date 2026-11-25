package android.content;

import android.os.Parcel;
import android.os.Parcelable;

public final class ComponentName implements Parcelable, Comparable<ComponentName> {
    private final String pkg, cls;
    public ComponentName(String p, String c) { pkg = p; cls = c; }
    public ComponentName(Context c, String n) { this(c.getPackageName(), n); }
    public ComponentName(Context c, Class<?> k) { this(c.getPackageName(), k.getName()); }
    public String getPackageName() { return pkg; }
    public String getClassName() { return cls; }
    public String getShortClassName() { return cls.startsWith(pkg + ".") ? cls.substring(pkg.length()) : cls; }
    public String flattenToString() { return pkg + "/" + cls; }
    @Override public String toString() { return "ComponentInfo{" + flattenToString() + "}"; }
    @Override public boolean equals(Object o) { return o instanceof ComponentName c && c.pkg.equals(pkg) && c.cls.equals(cls); }
    @Override public int hashCode() { return flattenToString().hashCode(); }
    public int compareTo(ComponentName o) { return flattenToString().compareTo(o.flattenToString()); }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) { p.writeString(pkg); p.writeString(cls); }
    public String flattenToShortString() { return pkg + "/" + getShortClassName(); }
    public static ComponentName unflattenFromString(String s) {
        int i = s.indexOf('/');
        if (i < 0 || i + 1 >= s.length()) return null;
        String p = s.substring(0, i), c = s.substring(i + 1);
        return new ComponentName(p, c.startsWith(".") ? p + c : c);
    }
    public String toShortString() { return "{" + pkg + "/" + cls + "}"; }
}
