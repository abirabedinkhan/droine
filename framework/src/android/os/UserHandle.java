package android.os;

/** A user on the device. Droine has one user, the system user 0, and app uids are within it. */
public final class UserHandle implements Parcelable {
    public static final int PER_USER_RANGE = 100000;
    public static final int USER_ALL = -1, USER_CURRENT = -2, USER_CURRENT_OR_SELF = -3, USER_NULL = -10000, USER_OWNER = 0, USER_SYSTEM = 0;
    public static final UserHandle ALL = new UserHandle(USER_ALL), CURRENT = new UserHandle(USER_CURRENT), CURRENT_OR_SELF = new UserHandle(USER_CURRENT_OR_SELF);
    public static final UserHandle OWNER = new UserHandle(USER_OWNER), SYSTEM = OWNER;
    private final int id;

    public UserHandle(int id) { this.id = id; }
    public UserHandle(Parcel in) { this(in.readInt()); }

    public static UserHandle of(int userId) { return userId == USER_SYSTEM ? SYSTEM : new UserHandle(userId); }
    public static UserHandle getUserHandleForUid(int uid) { return of(getUserId(uid)); }
    public static int getUserId(int uid) { return uid < 0 ? uid : uid / PER_USER_RANGE; }
    public static int getCallingUserId() { return getUserId(Binder.getCallingUid()); }
    public static int getAppId(int uid) { return uid % PER_USER_RANGE; }
    public static int getUid(int userId, int appId) { return userId * PER_USER_RANGE + appId % PER_USER_RANGE; }
    public static boolean isApp(int uid) { int a = getAppId(uid); return a >= Process.FIRST_APPLICATION_UID && a <= Process.LAST_APPLICATION_UID; }
    public static boolean isSameUser(int a, int b) { return getUserId(a) == getUserId(b); }
    public static boolean isSameApp(int a, int b) { return getAppId(a) == getAppId(b); }
    public static int myUserId() { return getUserId(Process.myUid()); }

    public int getIdentifier() { return id; }
    public boolean isOwner() { return id == USER_OWNER; }
    public boolean isSystem() { return id == USER_SYSTEM; }

    @Override public boolean equals(Object o) { return o instanceof UserHandle u && u.id == id; }
    @Override public int hashCode() { return id; }
    @Override public String toString() { return "UserHandle{" + id + "}"; }

    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int flags) { p.writeInt(id); }
    public static void writeToParcel(UserHandle h, Parcel p) { p.writeInt(h == null ? USER_NULL : h.id); }
    public static UserHandle readFromParcel(Parcel p) { int i = p.readInt(); return i == USER_NULL ? null : new UserHandle(i); }

    public static final Parcelable.Creator<UserHandle> CREATOR = new Parcelable.Creator<>() {
        public UserHandle createFromParcel(Parcel in) { return new UserHandle(in); }
        public UserHandle[] newArray(int n) { return new UserHandle[n]; }
    };
}
