package android.os;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class Bundle extends BaseBundle implements Parcelable, Cloneable {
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
    public Bundle() {}
    Bundle(BaseBundle b) { m.putAll(b.m); }
    public Bundle(int cap) {}
    public Bundle(ClassLoader l) {}
    public Bundle(PersistableBundle b) { if (b != null) m.putAll(b.m); }
    public Bundle(Bundle b) { if (b != null) m.putAll(b.m); }
    public void putAll(Bundle b) { m.putAll(b.m); }
    public void setClassLoader(ClassLoader l) {}
    public Object clone() { return new Bundle(this); }
    public void putByte(String k, byte v) { m.put(k, v); }
    public void putChar(String k, char v) { m.put(k, v); }
    public void putShort(String k, short v) { m.put(k, v); }
    public void putCharSequence(String k, CharSequence v) { m.put(k, v); }
    public void putBundle(String k, Bundle v) { m.put(k, v); }
    public void putParcelable(String k, Parcelable v) { m.put(k, v); }
    public void putSerializable(String k, Serializable v) { m.put(k, v); }
    public void putByteArray(String k, byte[] v) { m.put(k, v); }
    public void putParcelableArray(String k, Parcelable[] v) { m.put(k, v); }
    public void putStringArrayList(String k, ArrayList<String> v) { m.put(k, v); }
    public void putIntegerArrayList(String k, ArrayList<Integer> v) { m.put(k, v); }
    public void putParcelableArrayList(String k, ArrayList<? extends Parcelable> v) { m.put(k, v); }
    public byte getByte(String k) { return g(k, Byte.class, (byte) 0); }
    public char getChar(String k) { return g(k, Character.class, (char) 0); }
    public short getShort(String k) { return g(k, Short.class, (short) 0); }
    public CharSequence getCharSequence(String k) { return g(k, CharSequence.class, null); }
    public Bundle getBundle(String k) { return g(k, Bundle.class, null); }
    /** A value of another type gives null, as on Android. */
    @SuppressWarnings("unchecked") public <T extends Parcelable> T getParcelable(String k) { return (T) g(k, Parcelable.class, null); }
    public <T> T getParcelable(String k, Class<T> c) { return g(k, c, null); }
    public <T extends Serializable> T getSerializable(String k, Class<T> c) { return g(k, c, null); }
    @SuppressWarnings("unchecked") public <T> T[] getParcelableArray(String k, Class<T> c) {
        Object v = m.get(k);
        if (!(v instanceof Object[] a)) return null;
        T[] out = (T[]) java.lang.reflect.Array.newInstance(c, a.length);
        for (int i = 0; i < a.length; i++) { if (a[i] != null && !c.isInstance(a[i])) return null; out[i] = (T) a[i]; }
        return out;
    }
    public Serializable getSerializable(String k) { return g(k, Serializable.class, null); }
    public byte[] getByteArray(String k) { return g(k, byte[].class, null); }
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
    public float[] getFloatArray(String k) { return g(k, float[].class, null); }
    public char[] getCharArray(String k) { return g(k, char[].class, null); }
    public Parcelable[] getParcelableArray(String k) { return g(k, Parcelable[].class, null); }
    public CharSequence[] getCharSequenceArray(String k) { return g(k, CharSequence[].class, null); }
    @SuppressWarnings("unchecked") public ArrayList<CharSequence> getCharSequenceArrayList(String k) { return g(k, ArrayList.class, null); }
    @SuppressWarnings("unchecked") public <T> ArrayList<T> getParcelableArrayList(String k, Class<? extends T> c) { return g(k, ArrayList.class, null); }
    public IBinder getBinder(String k) { return g(k, IBinder.class, null); }
    public void putBinder(String k, IBinder v) { m.put(k, v); }
    public void putIBinder(String k, IBinder v) { m.put(k, v); }
    public IBinder getIBinder(String k) { return g(k, IBinder.class, null); }
    public void putFloatArray(String k, float[] v) { m.put(k, v); }
    public void putCharArray(String k, char[] v) { m.put(k, v); }
    public void putShortArray(String k, short[] v) { m.put(k, v); }
    public short[] getShortArray(String k) { return g(k, short[].class, null); }
    public void putCharSequenceArray(String k, CharSequence[] v) { m.put(k, v); }
    public void putCharSequenceArrayList(String k, ArrayList<CharSequence> v) { m.put(k, v); }
    public void putSparseParcelableArray(String k, android.util.SparseArray<? extends Parcelable> v) { m.put(k, v); }
    @SuppressWarnings("unchecked") public <T extends Parcelable> android.util.SparseArray<T> getSparseParcelableArray(String k) { return g(k, android.util.SparseArray.class, null); }
    @SuppressWarnings("unchecked") public <T> android.util.SparseArray<T> getSparseParcelableArray(String k, Class<? extends T> c) { return g(k, android.util.SparseArray.class, null); }
    public void putSize(String k, android.util.Size v) { m.put(k, v); }
    public void putSizeF(String k, android.util.SizeF v) { m.put(k, v); }
    public android.util.Size getSize(String k) { return g(k, android.util.Size.class, null); }
    public android.util.SizeF getSizeF(String k) { return g(k, android.util.SizeF.class, null); }
    public Byte getByte(String k, byte d) { return g(k, Byte.class, d); }
    public char getChar(String k, char d) { return g(k, Character.class, d); }
    public short getShort(String k, short d) { return g(k, Short.class, d); }
    public CharSequence getCharSequence(String k, CharSequence d) { CharSequence v = getCharSequence(k); return v == null ? d : v; }
    public boolean hasFileDescriptors() { return false; }
    public Bundle deepCopy() { return new Bundle(this); }
    public void readFromParcel(Parcel p) { m.clear(); m.putAll(CREATOR.createFromParcel(p).m); }
}
