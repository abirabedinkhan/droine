package android.os;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/** Flat buffer with AOSP's layout: 4-byte alignment, little-endian, UTF-16 strings with a NUL. */
public final class Parcel {
    private ByteBuffer b = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN);
    private int size;
    public static Parcel obtain() { return new Parcel(); }
    public void recycle() { b.clear(); size = 0; }
    private ByteBuffer room(int n) {
        if (b.position() + n > b.capacity()) {
            ByteBuffer c = ByteBuffer.allocate((b.position() + n) * 2).order(ByteOrder.LITTLE_ENDIAN);
            int p = b.position();
            b.position(0).limit(Math.max(size, p));
            c.put(b).position(p);
            b = c;
        }
        size = Math.max(size, b.position() + n);
        return b;
    }
    public int dataPosition() { return b.position(); }
    public void setDataPosition(int p) { b.position(p); }
    public int dataSize() { return size; }
    public int dataAvail() { return size - b.position(); }
    public byte[] marshall() { byte[] r = new byte[size]; System.arraycopy(b.array(), 0, r, 0, size); return r; }
    public void unmarshall(byte[] d, int off, int len) { room(len).put(d, off, len); }
    public void writeInt(int v) { room(4).putInt(v); }
    public void writeLong(long v) { room(8).putLong(v); }
    public void writeFloat(float v) { room(4).putFloat(v); }
    public void writeDouble(double v) { room(8).putDouble(v); }
    public void writeByte(byte v) { writeInt(v); }
    public void writeBoolean(boolean v) { writeInt(v ? 1 : 0); }
    public int readInt() { return dataAvail() < 4 ? 0 : b.getInt(); }
    public long readLong() { return dataAvail() < 8 ? 0 : b.getLong(); }
    public float readFloat() { return dataAvail() < 4 ? 0 : b.getFloat(); }
    public double readDouble() { return dataAvail() < 8 ? 0 : b.getDouble(); }
    public byte readByte() { return (byte) readInt(); }
    public boolean readBoolean() { return readInt() != 0; }
    private void pad() { while (b.position() % 4 != 0) room(1).put((byte) 0); }
    public void writeString(String s) {
        if (s == null) { writeInt(-1); return; }
        writeInt(s.length());
        for (int i = 0; i < s.length(); i++) room(2).putChar(s.charAt(i));
        room(2).putChar('\0');
        pad();
    }
    public String readString() {
        int n = readInt();
        if (n < 0) return null;
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) sb.append(b.getChar());
        b.getChar();
        while (b.position() % 4 != 0) b.get();
        return sb.toString();
    }
    public void writeByteArray(byte[] v) { if (v == null) { writeInt(-1); return; } writeInt(v.length); room(v.length).put(v); pad(); }
    public byte[] createByteArray() {
        int n = readInt();
        if (n < 0) return null;
        byte[] v = new byte[n];
        b.get(v);
        while (b.position() % 4 != 0) b.get();
        return v;
    }
    public void writeIntArray(int[] v) { if (v == null) { writeInt(-1); return; } writeInt(v.length); for (int i : v) writeInt(i); }
    public int[] createIntArray() { int n = readInt(); if (n < 0) return null; int[] v = new int[n]; for (int i = 0; i < n; i++) v[i] = readInt(); return v; }
    public void writeStringArray(String[] v) { if (v == null) { writeInt(-1); return; } writeInt(v.length); for (String s : v) writeString(s); }
    public String[] createStringArray() { int n = readInt(); if (n < 0) return null; String[] v = new String[n]; for (int i = 0; i < n; i++) v[i] = readString(); return v; }
    public void writeStringList(List<String> v) { writeStringArray(v == null ? null : v.toArray(new String[0])); }
    public ArrayList<String> createStringArrayList() { String[] v = createStringArray(); return v == null ? null : new ArrayList<>(List.of(v)); }
    public void writeParcelable(Parcelable p, int flags) {
        writeString(p == null ? null : p.getClass().getName());
        if (p != null) p.writeToParcel(this, flags);
    }
    @SuppressWarnings("unchecked")
    public <T extends Parcelable> T readParcelable(ClassLoader l) {
        String n = readString();
        if (n == null) return null;
        try {
            Object c = Class.forName(n).getField("CREATOR").get(null);
            return (T) ((Parcelable.Creator<?>) c).createFromParcel(this);
        } catch (ReflectiveOperationException e) {
            throw new BadParcelableException("no CREATOR for " + n);
        }
    }
    public <T extends Parcelable> void writeTypedList(List<T> v) {
        if (v == null) { writeInt(-1); return; }
        writeInt(v.size());
        for (T t : v) { writeInt(t == null ? 0 : 1); if (t != null) t.writeToParcel(this, 0); }
    }
    public <T> ArrayList<T> createTypedArrayList(Parcelable.Creator<T> c) {
        int n = readInt();
        if (n < 0) return null;
        ArrayList<T> r = new ArrayList<>(n);
        for (int i = 0; i < n; i++) r.add(readInt() != 0 ? c.createFromParcel(this) : null);
        return r;
    }
}
