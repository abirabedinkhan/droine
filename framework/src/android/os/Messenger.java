package android.os;

/** A reference to a Handler that messages can be sent to. Every app runs in one process here,
 *  so the binder it hands out carries the Handler itself. */
public final class Messenger implements Parcelable {
    /** The binder of a Messenger: services return it from onBind and clients wrap it again. */
    private static final class Link extends Binder {
        final Handler h;
        Link(Handler h) { super("android.os.IMessenger"); this.h = h; }
    }

    private final IBinder binder;

    public Messenger(Handler target) { binder = new Link(target); }
    public Messenger(IBinder target) { binder = target; }

    public void send(Message m) throws RemoteException {
        if (!(binder instanceof Link)) throw new RemoteException("not a Messenger binder");
        m.sendingUid = Process.myUid();
        ((Link) binder).h.sendMessage(m);
    }
    public IBinder getBinder() { return binder; }

    @Override public boolean equals(Object o) { return o instanceof Messenger && ((Messenger) o).binder == binder; }
    @Override public int hashCode() { return System.identityHashCode(binder); }

    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int flags) { p.writeStrongBinder(binder); }
    public static void writeMessengerOrNullToParcel(Messenger m, Parcel p) { p.writeStrongBinder(m == null ? null : m.binder); }
    public static Messenger readMessengerOrNullFromParcel(Parcel p) { IBinder b = p.readStrongBinder(); return b == null ? null : new Messenger(b); }
    public static final Parcelable.Creator<Messenger> CREATOR = new Parcelable.Creator<>() {
        public Messenger createFromParcel(Parcel p) { return readMessengerOrNullFromParcel(p); }
        public Messenger[] newArray(int n) { return new Messenger[n]; }
    };
}
