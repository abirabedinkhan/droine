package android.content;

import android.os.Parcel;
import android.os.Parcelable;

/** An opaque identifier for the state an app is in, used to group shortcuts and content. */
public final class LocusId implements Parcelable {
    private final String id;

    public LocusId(String id) {
        if (id == null) throw new IllegalArgumentException("id cannot be empty");
        this.id = id;
    }

    public String getId() { return id; }

    @Override public int hashCode() { return id.hashCode(); }
    @Override public boolean equals(Object o) {
        return o instanceof LocusId l && id.equals(l.id);
    }
    @Override public String toString() { return "LocusId[" + (id.length() + "_chars") + "]"; }

    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int flags) { p.writeString(id); }
    public static final Parcelable.Creator<LocusId> CREATOR = new Parcelable.Creator<>() {
        public LocusId createFromParcel(Parcel in) { return new LocusId(in.readString()); }
        public LocusId[] newArray(int n) { return new LocusId[n]; }
    };
}
