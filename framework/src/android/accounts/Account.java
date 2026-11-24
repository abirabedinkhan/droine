package android.accounts;

import android.os.Parcel;
import android.os.Parcelable;

public class Account implements Parcelable {
    public final String name, type;
    public Account(String n, String t) { name = n; type = t; }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) { p.writeString(name); p.writeString(type); }
    @Override public boolean equals(Object o) { return o instanceof Account a && a.name.equals(name) && a.type.equals(type); }
    @Override public int hashCode() { return name.hashCode() * 31 + type.hashCode(); }
}
