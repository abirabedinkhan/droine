package android.os;

/** In-process binder. */
public class Binder implements IBinder {
    private IInterface owner;
    private String descriptor;
    public Binder() {}
    public Binder(String d) { descriptor = d; }
    public void attachInterface(IInterface o, String d) { owner = o; descriptor = d; }
    public String getInterfaceDescriptor() { return descriptor; }
    public IInterface queryLocalInterface(String d) { return descriptor != null && descriptor.equals(d) ? owner : null; }
    public boolean pingBinder() { return true; }
    public boolean isBinderAlive() { return true; }
    protected boolean onTransact(int c, Parcel d, Parcel r, int f) throws RemoteException { return false; }
    public final boolean transact(int c, Parcel d, Parcel r, int f) throws RemoteException {
        if (d != null) d.setDataPosition(0);
        boolean ok = onTransact(c, d, r, f);
        if (r != null) r.setDataPosition(0);
        return ok;
    }
    public void linkToDeath(DeathRecipient r, int f) {}
    public boolean unlinkToDeath(DeathRecipient r, int f) { return true; }
    public static int getCallingUid() { return Process.myUid(); }
    public static int getCallingPid() { return Process.myPid(); }
    public static UserHandle getCallingUserHandle() { return UserHandle.getUserHandleForUid(getCallingUid()); }
    public static long clearCallingIdentity() { return 0; }
    public static void restoreCallingIdentity(long t) {}
    public static void flushPendingCommands() {}
}
