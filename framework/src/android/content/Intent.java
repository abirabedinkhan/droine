package android.content;

import android.net.Uri;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

public class Intent implements Parcelable, Cloneable {
    public static final String ACTION_MAIN = "android.intent.action.MAIN", ACTION_VIEW = "android.intent.action.VIEW", ACTION_SEND = "android.intent.action.SEND",
        ACTION_EDIT = "android.intent.action.EDIT", ACTION_PICK = "android.intent.action.PICK", ACTION_DIAL = "android.intent.action.DIAL", ACTION_SENDTO = "android.intent.action.SENDTO",
        ACTION_CHOOSER = "android.intent.action.CHOOSER", ACTION_GET_CONTENT = "android.intent.action.GET_CONTENT",
        CATEGORY_LAUNCHER = "android.intent.category.LAUNCHER", CATEGORY_DEFAULT = "android.intent.category.DEFAULT", CATEGORY_BROWSABLE = "android.intent.category.BROWSABLE",
        EXTRA_TEXT = "android.intent.extra.TEXT", EXTRA_SUBJECT = "android.intent.extra.SUBJECT", EXTRA_TITLE = "android.intent.extra.TITLE", EXTRA_STREAM = "android.intent.extra.STREAM",
        EXTRA_INTENT = "android.intent.extra.INTENT", EXTRA_EMAIL = "android.intent.extra.EMAIL";
    public static final int FLAG_ACTIVITY_NEW_TASK = 0x10000000, FLAG_ACTIVITY_CLEAR_TOP = 0x04000000, FLAG_ACTIVITY_SINGLE_TOP = 0x20000000, FLAG_ACTIVITY_CLEAR_TASK = 0x8000,
        FLAG_ACTIVITY_NO_HISTORY = 0x40000000, FLAG_ACTIVITY_NO_ANIMATION = 0x10000, FLAG_GRANT_READ_URI_PERMISSION = 1;
    private String action, type, pkg;
    private Uri data;
    private ComponentName comp;
    private int flags;
    private Set<String> cats;
    private Bundle extras;
    public Intent() {}
    public Intent(String a) { action = a; }
    public Intent(String a, Uri d) { action = a; data = d; }
    public Intent(Context c, Class<?> k) { comp = new ComponentName(c, k); }
    public Intent(String a, Uri d, Context c, Class<?> k) { this(c, k); action = a; data = d; }
    public Intent(Intent o) {
        action = o.action; type = o.type; pkg = o.pkg; data = o.data; comp = o.comp; flags = o.flags;
        if (o.cats != null) cats = new LinkedHashSet<>(o.cats);
        if (o.extras != null) extras = new Bundle(o.extras);
    }
    public static Intent createChooser(Intent t, CharSequence title) { Intent i = new Intent(ACTION_CHOOSER); i.putExtra(EXTRA_INTENT, t); return i; }
    public Object clone() { return new Intent(this); }
    public String getAction() { return action; }
    public Intent setAction(String a) { action = a; return this; }
    public Uri getData() { return data; }
    public String getDataString() { return data == null ? null : data.toString(); }
    public Intent setData(Uri u) { data = u; type = null; return this; }
    public String getType() { return type; }
    public Intent setType(String t) { type = t; data = null; return this; }
    public Intent setDataAndType(Uri u, String t) { data = u; type = t; return this; }
    public String getScheme() { return data == null ? null : data.getScheme(); }
    public ComponentName getComponent() { return comp; }
    public Intent setComponent(ComponentName c) { comp = c; return this; }
    public Intent setClass(Context c, Class<?> k) { comp = new ComponentName(c, k); return this; }
    public Intent setClassName(Context c, String n) { comp = new ComponentName(c, n); return this; }
    public Intent setClassName(String p, String n) { comp = new ComponentName(p, n); return this; }
    public String getPackage() { return pkg; }
    public Intent setPackage(String p) { pkg = p; return this; }
    public ComponentName resolveActivity(android.content.pm.PackageManager pm) { return comp; }
    public int getFlags() { return flags; }
    public Intent setFlags(int f) { flags = f; return this; }
    public Intent addFlags(int f) { flags |= f; return this; }
    public Set<String> getCategories() { return cats; }
    public Intent addCategory(String c) { if (cats == null) cats = new LinkedHashSet<>(); cats.add(c); return this; }
    public boolean hasCategory(String c) { return cats != null && cats.contains(c); }
    private Bundle x() { if (extras == null) extras = new Bundle(); return extras; }
    private Bundle r() { return extras == null ? Bundle.EMPTY : extras; }
    public Bundle getExtras() { return extras == null ? null : new Bundle(extras); }
    public Intent putExtras(Bundle b) { x().putAll(b); return this; }
    public Intent putExtras(Intent i) { if (i.extras != null) x().putAll(i.extras); return this; }
    public Intent replaceExtras(Bundle b) { extras = b == null ? null : new Bundle(b); return this; }
    public boolean hasExtra(String k) { return r().containsKey(k); }
    public void removeExtra(String k) { x().remove(k); }
    public Intent putExtra(String k, String v) { x().putString(k, v); return this; }
    public Intent putExtra(String k, CharSequence v) { x().putCharSequence(k, v); return this; }
    public Intent putExtra(String k, int v) { x().putInt(k, v); return this; }
    public Intent putExtra(String k, long v) { x().putLong(k, v); return this; }
    public Intent putExtra(String k, float v) { x().putFloat(k, v); return this; }
    public Intent putExtra(String k, double v) { x().putDouble(k, v); return this; }
    public Intent putExtra(String k, boolean v) { x().putBoolean(k, v); return this; }
    public Intent putExtra(String k, Bundle v) { x().putBundle(k, v); return this; }
    public Intent putExtra(String k, Parcelable v) { x().putParcelable(k, v); return this; }
    public Intent putExtra(String k, Serializable v) { x().putSerializable(k, v); return this; }
    public Intent putExtra(String k, String[] v) { x().putStringArray(k, v); return this; }
    public Intent putExtra(String k, int[] v) { x().putIntArray(k, v); return this; }
    public Intent putExtra(String k, byte[] v) { x().putByteArray(k, v); return this; }
    public Intent putStringArrayListExtra(String k, ArrayList<String> v) { x().putStringArrayList(k, v); return this; }
    public String getStringExtra(String k) { return r().getString(k); }
    public CharSequence getCharSequenceExtra(String k) { return r().getCharSequence(k); }
    public int getIntExtra(String k, int d) { return r().getInt(k, d); }
    public long getLongExtra(String k, long d) { return r().getLong(k, d); }
    public float getFloatExtra(String k, float d) { return r().getFloat(k, d); }
    public double getDoubleExtra(String k, double d) { return r().getDouble(k, d); }
    public boolean getBooleanExtra(String k, boolean d) { return r().getBoolean(k, d); }
    public Bundle getBundleExtra(String k) { return r().getBundle(k); }
    public <T extends Parcelable> T getParcelableExtra(String k) { return r().getParcelable(k); }
    public Serializable getSerializableExtra(String k) { return r().getSerializable(k); }
    public String[] getStringArrayExtra(String k) { return r().getStringArray(k); }
    public int[] getIntArrayExtra(String k) { return r().getIntArray(k); }
    public byte[] getByteArrayExtra(String k) { return r().getByteArray(k); }
    public ArrayList<String> getStringArrayListExtra(String k) { return r().getStringArrayList(k); }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) { p.writeString(action); p.writeParcelable(data, f); p.writeString(type); p.writeInt(flags); x().writeToParcel(p, f); }
    @Override public String toString() { return "Intent { act=" + action + " dat=" + data + " cmp=" + (comp == null ? null : comp.flattenToString()) + " }"; }
    public <T extends Parcelable> ArrayList<T> getParcelableArrayListExtra(String k) { return r().getParcelableArrayList(k); }
    public <T> ArrayList<T> getParcelableArrayListExtra(String k, Class<? extends T> c) { return r().getParcelableArrayList(k, c); }
    public <T> T getParcelableExtra(String k, Class<T> c) { return r().getParcelable(k, c); }
    public <T extends java.io.Serializable> T getSerializableExtra(String k, Class<T> c) { return r().getSerializable(k, c); }
    public <T> T[] getParcelableArrayExtra(String k, Class<T> c) { return r().getParcelableArray(k, c); }
    public ArrayList<Integer> getIntegerArrayListExtra(String k) { return r().getIntegerArrayList(k); }
    public ArrayList<CharSequence> getCharSequenceArrayListExtra(String k) { return r().getCharSequenceArrayList(k); }
    public Parcelable[] getParcelableArrayExtra(String k) { return r().getParcelableArray(k); }
    public float[] getFloatArrayExtra(String k) { return r().getFloatArray(k); }
    public long[] getLongArrayExtra(String k) { return r().getLongArray(k); }
    public boolean[] getBooleanArrayExtra(String k) { return r().getBooleanArray(k); }
    public Intent putParcelableArrayListExtra(String k, ArrayList<? extends Parcelable> v) { x().putParcelableArrayList(k, v); return this; }
    public Intent putIntegerArrayListExtra(String k, ArrayList<Integer> v) { x().putIntegerArrayList(k, v); return this; }
    public Intent putCharSequenceArrayListExtra(String k, ArrayList<CharSequence> v) { x().putStringArrayList(k, (ArrayList) v); return this; }
    public static String normalizeMimeType(String t) {
        if (t == null) return null;
        int i = t.indexOf(';');
        return (i < 0 ? t : t.substring(0, i)).trim().toLowerCase(java.util.Locale.ROOT);
    }
}
