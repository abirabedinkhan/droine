package android.os;

public final class PersistableBundle extends BaseBundle implements Parcelable, Cloneable {
    public PersistableBundle() {}
    public PersistableBundle(int n) {}
    public PersistableBundle(PersistableBundle b) { if (b != null) m.putAll(b.m); }
    public void putPersistableBundle(String k, PersistableBundle b) { m.put(k, b); }
    public PersistableBundle getPersistableBundle(String k) { return g(k, PersistableBundle.class, null); }
    public void putAll(PersistableBundle b) { m.putAll(b.m); }
    public Object clone() { return new PersistableBundle(this); }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) { new Bundle(this).writeToParcel(p, f); }
}
