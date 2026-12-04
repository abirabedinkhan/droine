package android.content.pm;

import android.app.Person;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.LocusId;
import android.graphics.drawable.Icon;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.PersistableBundle;
import android.os.UserHandle;
import java.util.Set;

/** A shortcut an app publishes. Droine's shortcut manager keeps none, so these are build-only
 *  holders: an app constructs them and hands them to the (no-op) manager. */
public final class ShortcutInfo implements Parcelable {
    public static final int DISABLED_REASON_NOT_DISABLED = 0;
    public static final int SURFACE_LAUNCHER = 1 << 0;

    private final String id;
    private final String pkg;
    private final ComponentName activity;
    private final CharSequence shortLabel;
    private final CharSequence longLabel;
    private final CharSequence disabledMessage;
    private final Set<String> categories;
    private final Intent[] intents;
    private final Icon icon;
    private final int rank;
    private final PersistableBundle extras;
    private final LocusId locusId;
    private final Person[] persons;
    private final boolean longLived;
    private final int excludedSurfaces;
    private final long lastChanged;

    private ShortcutInfo(Builder b) {
        id = b.id;
        pkg = b.context == null ? null : b.context.getPackageName();
        activity = b.activity;
        shortLabel = b.shortLabel;
        longLabel = b.longLabel;
        disabledMessage = b.disabledMessage;
        categories = b.categories;
        intents = b.intents;
        icon = b.icon;
        rank = b.rank;
        extras = b.extras;
        locusId = b.locusId;
        persons = b.persons;
        longLived = b.longLived;
        excludedSurfaces = b.excludedSurfaces;
        lastChanged = System.currentTimeMillis();
    }

    public String getId() { return id; }
    public String getPackage() { return pkg; }
    public ComponentName getActivity() { return activity; }
    public CharSequence getShortLabel() { return shortLabel; }
    public CharSequence getLongLabel() { return longLabel; }
    public CharSequence getDisabledMessage() { return disabledMessage; }
    public int getDisabledReason() { return DISABLED_REASON_NOT_DISABLED; }
    public Set<String> getCategories() { return categories; }
    public Intent getIntent() { return intents == null || intents.length == 0 ? null : intents[intents.length - 1]; }
    public Intent[] getIntents() { return intents; }
    public Icon getIcon() { return icon; }
    public int getRank() { return rank; }
    public PersistableBundle getExtras() { return extras; }
    public LocusId getLocusId() { return locusId; }
    public Person[] getPersons() { return persons; }
    public boolean isLongLived() { return longLived; }
    public int getExcludedFromSurfaces() { return excludedSurfaces; }
    public long getLastChangedTimestamp() { return lastChanged; }
    public UserHandle getUserHandle() { return android.os.Process.myUserHandle(); }

    public boolean hasKeyFieldsOnly() { return false; }
    public boolean isCached() { return false; }
    public boolean isDeclaredInManifest() { return false; }
    public boolean isDynamic() { return false; }
    public boolean isEnabled() { return true; }
    public boolean isImmutable() { return false; }
    public boolean isPinned() { return false; }

    @Override public String toString() { return "ShortcutInfo{id=" + id + ", pkg=" + pkg + "}"; }

    public static final class Builder {
        private final Context context;
        private final String id;
        private ComponentName activity;
        private CharSequence shortLabel;
        private CharSequence longLabel;
        private CharSequence disabledMessage;
        private Set<String> categories;
        private Intent[] intents;
        private Icon icon;
        private int rank;
        private PersistableBundle extras;
        private LocusId locusId;
        private Person[] persons;
        private boolean longLived;
        private int excludedSurfaces;

        public Builder(Context context, String id) {
            if (id == null) throw new IllegalArgumentException("id cannot be empty");
            this.context = context;
            this.id = id;
        }

        public Builder setShortLabel(CharSequence v) { shortLabel = v; return this; }
        public Builder setLongLabel(CharSequence v) { longLabel = v; return this; }
        public Builder setDisabledMessage(CharSequence v) { disabledMessage = v; return this; }
        public Builder setActivity(ComponentName v) { activity = v; return this; }
        public Builder setCategories(Set<String> v) { categories = v; return this; }
        public Builder setIcon(Icon v) { icon = v; return this; }
        public Builder setIntent(Intent v) { return setIntents(new Intent[] { v }); }
        public Builder setIntents(Intent[] v) { intents = v; return this; }
        public Builder setRank(int v) { rank = v; return this; }
        public Builder setExtras(PersistableBundle v) { extras = v; return this; }
        public Builder setLocusId(LocusId v) { locusId = v; return this; }
        public Builder setPersons(Person[] v) { persons = v; return this; }
        public Builder setPerson(Person v) { return setPersons(new Person[] { v }); }
        public Builder setLongLived(boolean v) { longLived = v; return this; }
        public Builder setExcludedFromSurfaces(int v) { excludedSurfaces = v; return this; }
        public ShortcutInfo build() { return new ShortcutInfo(this); }
    }

    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int flags) {
        p.writeString(id);
        p.writeString(pkg);
        p.writeString(shortLabel == null ? null : shortLabel.toString());
        p.writeString(longLabel == null ? null : longLabel.toString());
        p.writeInt(rank);
    }
    public static final Parcelable.Creator<ShortcutInfo> CREATOR = new Parcelable.Creator<>() {
        public ShortcutInfo createFromParcel(Parcel in) {
            String id = in.readString();
            Builder b = new Builder(null, id == null ? "" : id);
            // pkg is derived from the context on build; keep what was parcelled off the wire.
            in.readString();
            b.shortLabel = in.readString();
            b.longLabel = in.readString();
            b.rank = in.readInt();
            return b.build();
        }
        public ShortcutInfo[] newArray(int n) { return new ShortcutInfo[n]; }
    };
}
