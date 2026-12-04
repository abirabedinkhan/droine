package android.app;

import android.graphics.drawable.Icon;
import android.os.Parcel;
import android.os.Parcelable;

/** A person taking part in a conversation, named in notifications and shortcuts. */
public final class Person implements Parcelable {
    private final CharSequence name;
    private final Icon icon;
    private final String uri;
    private final String key;
    private final boolean bot;
    private final boolean important;

    private Person(Builder b) {
        name = b.name;
        icon = b.icon;
        uri = b.uri;
        key = b.key;
        bot = b.bot;
        important = b.important;
    }

    public CharSequence getName() { return name; }
    public Icon getIcon() { return icon; }
    public String getUri() { return uri; }
    public String getKey() { return key; }
    public boolean isBot() { return bot; }
    public boolean isImportant() { return important; }

    public Builder toBuilder() { return new Builder(this); }

    public static final class Builder {
        private CharSequence name;
        private Icon icon;
        private String uri;
        private String key;
        private boolean bot;
        private boolean important;

        public Builder() {}
        private Builder(Person p) {
            name = p.name; icon = p.icon; uri = p.uri; key = p.key; bot = p.bot; important = p.important;
        }

        public Builder setName(CharSequence n) { name = n; return this; }
        public Builder setIcon(Icon i) { icon = i; return this; }
        public Builder setUri(String u) { uri = u; return this; }
        public Builder setKey(String k) { key = k; return this; }
        public Builder setBot(boolean b) { bot = b; return this; }
        public Builder setImportant(boolean b) { important = b; return this; }
        public Person build() { return new Person(this); }
    }

    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int flags) {
        p.writeString(name == null ? null : name.toString());
        if (icon != null) { p.writeInt(1); icon.writeToParcel(p, flags); } else p.writeInt(0);
        p.writeString(uri);
        p.writeString(key);
        p.writeInt((bot ? 1 : 0) | (important ? 2 : 0));
    }
    public static final Parcelable.Creator<Person> CREATOR = new Parcelable.Creator<>() {
        public Person createFromParcel(Parcel in) {
            Builder b = new Builder();
            b.name = in.readString();
            b.icon = in.readInt() != 0 ? Icon.CREATOR.createFromParcel(in) : null;
            b.uri = in.readString();
            b.key = in.readString();
            int f = in.readInt();
            b.bot = (f & 1) != 0;
            b.important = (f & 2) != 0;
            return b.build();
        }
        public Person[] newArray(int n) { return new Person[n]; }
    };
}
