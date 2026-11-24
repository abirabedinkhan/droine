package android.view;

import android.os.Parcel;
import android.os.Parcelable;

public abstract class AbsSavedState implements Parcelable {
    public static final AbsSavedState EMPTY_STATE = new AbsSavedState() {};
    private final Parcelable up;
    private AbsSavedState() { up = null; }
    protected AbsSavedState(Parcelable s) { if (s == null) throw new IllegalArgumentException("superState must not be null"); up = s == EMPTY_STATE ? null : s; }
    protected AbsSavedState(Parcel p) { this(p, null); }
    protected AbsSavedState(Parcel p, ClassLoader l) { Parcelable s = p.readParcelable(l); up = s == null ? EMPTY_STATE : s; }
    public final Parcelable getSuperState() { return up; }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) { p.writeParcelable(up, f); }
}
