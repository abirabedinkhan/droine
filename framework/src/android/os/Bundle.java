package android.os;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class Bundle implements Parcelable, Cloneable {
    public static final Bundle EMPTY = new Bundle();
    public static final Parcelable.Creator<Bundle> CREATOR = new Parcelable.Creator<>() {
        public Bundle createFromParcel(Parcel p) {
            Bundle b = new Bundle();
            for (int n = p.readInt(); n > 0; n--) {
                String k = p.readString();
                Object v = switch (p.readInt()) {
                    case 0 -> p.readString();
                    case 1 -> p.readInt();
                    case 2 -> p.readLong();
                    case 3 -> p.readDouble();
                    case 4 -> p.readBoolean();
                    case 5 -> p.readFloat();
                    case 6 -> createFromParcel(p);
                    default -> p.readParcelable(null);
                };
                b.m.put(k, v);
            }
            return b;
        }
        public Bundle[] newArray(int n) { return new Bundle[n]; }
    };
    private final Map<String, Object> m = new LinkedHashMap<>();
    public Bundle() {}
    public Bundle(int cap) {}
    public Bundle(ClassLoader l) {}
    public Bundle(Bundle b) { if (b != null) m.putAll(b.m); }
    @SuppressWarnings("unchecked") private <T> T g(String k, Class<T> c, T d) { Object v = m.get(k); return c.isInstance(v) ? (T) v : d; }
    public int size() { return m.size(); }
    public boolean isEmpty() { return m.isEmpty(); }
    public void clear() { m.clear(); }
    public boolean containsKey(String k) { return m.containsKey(k); }
    public Object get(String k) { return m.get(k); }
    public void remove(String k) { m.remove(k); }
    public Set<String> keySet() { return m.keySet(); }
    public void putAll(Bundle b) { m.putAll(b.m); }
    public void setClassLoader(ClassLoader l) {}
    public Object clone() { return new Bundle(this); }
    public void putString(String k, String v) { m.put(k, v); }
    public void putInt(String k, int v) { m.put(k, v); }
    public void putLong(String k, long v) { m.put(k, v); }
    public void putFloat(String k, float v) { m.put(k, v); }
    public void putDouble(String k, double v) { m.put(k, v); }
    public void putBoolean(String k, boolean v) { m.put(k, v); }
    public void putByte(String k, byte v) { m.put(k, v); }
    public void putChar(String k, char v) { m.put(k, v); }
    public void putShort(String k, short v) { m.put(k, v); }
    public void putCharSequence(String k, CharSequence v) { m.put(k, v); }
    public void putBundle(String k, Bundle v) { m.put(k, v); }
    public void putParcelable(String k, Parcelable v) { m.put(k, v); }
    public void putSerializable(String k, Serializable v) { m.put(k, v); }
    public void putStringArray(String k, String[] v) { m.put(k, v); }
    public void putIntArray(String k, int[] v) { m.put(k, v); }
    public void putByteArray(String k, byte[] v) { m.put(k, v); }
    public void putLongArray(String k, long[] v) { m.put(k, v); }
    public void putBooleanArray(String k, boolean[] v) { m.put(k, v); }
    public void putParcelableArray(String k, Parcelable[] v) { m.put(k, v); }
    public void putStringArrayList(String k, ArrayList<String> v) { m.put(k, v); }
    public void putIntegerArrayList(String k, ArrayList<Integer> v) { m.put(k, v); }
    public void putParcelableArrayList(String k, ArrayList<? extends Parcelable> v) { m.put(k, v); }
    public String getString(String k) { return g(k, String.class, null); }
    public String getString(String k, String d) { return g(k, String.class, d); }
    public int getInt(String k) { return getInt(k, 0); }
    public int getInt(String k, int d) { return g(k, Integer.class, d); }
    public long getLong(String k) { return getLong(k, 0); }
    public long getLong(String k, long d) { return g(k, Long.class, d); }
    public float getFloat(String k) { return getFloat(k, 0); }
    public float getFloat(String k, float d) { return g(k, Float.class, d); }
    public double getDouble(String k) { return getDouble(k, 0); }
    public double getDouble(String k, double d) { return g(k, Double.class, d); }
    public boolean getBoolean(String k) { return getBoolean(k, false); }
    public boolean getBoolean(String k, boolean d) { return g(k, Boolean.class, d); }
    public byte getByte(String k) { return g(k, Byte.class, (byte) 0); }
    public char getChar(String k) { return g(k, Character.class, (char) 0); }
    public short getShort(String k) { return g(k, Short.class, (short) 0); }
    public CharSequence getCharSequence(String k) { return g(k, CharSequence.class, null); }
    public Bundle getBundle(String k) { return g(k, Bundle.class, null); }
    @SuppressWarnings("unchecked") public <T extends Parcelable> T getParcelable(String k) { return (T) m.get(k); }
    public <T> T getParcelable(String k, Class<T> c) { return g(k, c, null); }
    public Serializable getSerializable(String k) { return g(k, Serializable.class, null); }
    public String[] getStringArray(String k) { return g(k, String[].class, null); }
    public int[] getIntArray(String k) { return g(k, int[].class, null); }
    public byte[] getByteArray(String k) { return g(k, byte[].class, null); }
    public long[] getLongArray(String k) { return g(k, long[].class, null); }
    public boolean[] getBooleanArray(String k) { return g(k, boolean[].class, null); }
    @SuppressWarnings("unchecked") public ArrayList<String> getStringArrayList(String k) { return g(k, ArrayList.class, null); }
    @SuppressWarnings("unchecked") public ArrayList<Integer> getIntegerArrayList(String k) { return g(k, ArrayList.class, null); }
    @SuppressWarnings("unchecked") public <T extends Parcelable> ArrayList<T> getParcelableArrayList(String k) { return g(k, ArrayList.class, null); }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int flags) {
        p.writeInt(m.size());
        m.forEach((k, v) -> {
            p.writeString(k);
            if (v == null || v instanceof String) { p.writeInt(0); p.writeString((String) v); }
            else if (v instanceof Integer i) { p.writeInt(1); p.writeInt(i); }
            else if (v instanceof Long l) { p.writeInt(2); p.writeLong(l); }
            else if (v instanceof Double d) { p.writeInt(3); p.writeDouble(d); }
            else if (v instanceof Boolean z) { p.writeInt(4); p.writeBoolean(z); }
            else if (v instanceof Float f) { p.writeInt(5); p.writeFloat(f); }
            else if (v instanceof Bundle b) { p.writeInt(6); b.writeToParcel(p, 0); }
            else if (v instanceof Parcelable x) { p.writeInt(7); p.writeParcelable(x, 0); }
            else throw new dev.droine.rt.UnsupportedError("Bundle.writeToParcel", v.getClass().getName());
        });
    }
    @Override public String toString() { return "Bundle[" + m + "]"; }
}
