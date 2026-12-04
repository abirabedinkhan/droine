package android.view.autofill;

import android.os.Parcel;
import android.os.Parcelable;
import android.view.View;

/** A value that autofill puts in a view, or reads from it. Droine has no autofill service. */
public final class AutofillValue implements Parcelable {
    private final int type;
    private final Object value;
    private AutofillValue(int type, Object value) { this.type = type; this.value = value; }

    public static AutofillValue forText(CharSequence t) { return t == null ? null : new AutofillValue(View.AUTOFILL_TYPE_TEXT, t.toString()); }
    public static AutofillValue forToggle(boolean b) { return new AutofillValue(View.AUTOFILL_TYPE_TOGGLE, b); }
    public static AutofillValue forList(int i) { return new AutofillValue(View.AUTOFILL_TYPE_LIST, i); }
    public static AutofillValue forDate(long d) { return new AutofillValue(View.AUTOFILL_TYPE_DATE, d); }

    public boolean isText() { return type == View.AUTOFILL_TYPE_TEXT; }
    public boolean isToggle() { return type == View.AUTOFILL_TYPE_TOGGLE; }
    public boolean isList() { return type == View.AUTOFILL_TYPE_LIST; }
    public boolean isDate() { return type == View.AUTOFILL_TYPE_DATE; }
    private void need(boolean ok, String what) { if (!ok) throw new IllegalStateException("value not a " + what + ": " + this); }
    public CharSequence getTextValue() { need(isText(), "text"); return (CharSequence) value; }
    public boolean getToggleValue() { need(isToggle(), "toggle"); return (Boolean) value; }
    public int getListValue() { need(isList(), "list"); return (Integer) value; }
    public long getDateValue() { need(isDate(), "date"); return (Long) value; }

    @Override public boolean equals(Object o) { return o instanceof AutofillValue v && v.type == type && v.value.equals(value); }
    @Override public int hashCode() { return type * 31 + value.hashCode(); }
    @Override public String toString() { return "[type=" + type + ", value=" + (isText() ? ((CharSequence) value).length() + "_chars" : value) + "]"; }

    @Override public int describeContents() { return 0; }
    @Override public void writeToParcel(Parcel p, int flags) {
        p.writeInt(type);
        switch (type) {
            case View.AUTOFILL_TYPE_TEXT -> p.writeString((String) value);
            case View.AUTOFILL_TYPE_TOGGLE -> p.writeInt((Boolean) value ? 1 : 0);
            case View.AUTOFILL_TYPE_LIST -> p.writeInt((Integer) value);
            default -> p.writeLong((Long) value);
        }
    }
    public static final Creator<AutofillValue> CREATOR = new Creator<>() {
        @Override public AutofillValue createFromParcel(Parcel p) {
            int t = p.readInt();
            return switch (t) {
                case View.AUTOFILL_TYPE_TEXT -> new AutofillValue(t, p.readString());
                case View.AUTOFILL_TYPE_TOGGLE -> new AutofillValue(t, p.readInt() != 0);
                case View.AUTOFILL_TYPE_LIST -> new AutofillValue(t, p.readInt());
                default -> new AutofillValue(t, p.readLong());
            };
        }
        @Override public AutofillValue[] newArray(int n) { return new AutofillValue[n]; }
    };
}
