package android.os;

public interface IBinder {
    int FIRST_CALL_TRANSACTION = 1, LAST_CALL_TRANSACTION = 0xffffff, PING_TRANSACTION = 0x5f504e47, INTERFACE_TRANSACTION = 0x5f4e5446, FLAG_ONEWAY = 1;
    interface DeathRecipient { void binderDied(); default void binderDied(IBinder w) { binderDied(); } }
    String getInterfaceDescriptor() throws RemoteException;
    boolean pingBinder();
    boolean isBinderAlive();
    IInterface queryLocalInterface(String d);
    boolean transact(int c, Parcel d, Parcel r, int f) throws RemoteException;
    void linkToDeath(DeathRecipient r, int f) throws RemoteException;
    boolean unlinkToDeath(DeathRecipient r, int f);
}
