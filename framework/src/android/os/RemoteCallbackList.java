package android.os;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Callbacks registered by binder. Everything is in one process, so none of them ever dies. */
public class RemoteCallbackList<E extends IInterface> {
    private final Map<IBinder, Object[]> callbacks = new LinkedHashMap<>();
    private Object[][] active;
    private int count = -1;
    private boolean killed;

    public RemoteCallbackList() {}

    public boolean register(E callback) { return register(callback, null); }
    public boolean register(E callback, Object cookie) {
        synchronized (callbacks) {
            if (killed || callback == null) return false;
            callbacks.put(key(callback), new Object[] {callback, cookie});
            return true;
        }
    }
    public boolean unregister(E callback) {
        synchronized (callbacks) { return callback != null && callbacks.remove(key(callback)) != null; }
    }
    public void kill() {
        synchronized (callbacks) { callbacks.clear(); killed = true; }
    }
    public void onCallbackDied(E callback) {}
    public void onCallbackDied(E callback, Object cookie) { onCallbackDied(callback); }

    public int beginBroadcast() {
        synchronized (callbacks) {
            if (count > 0) throw new IllegalStateException("beginBroadcast() called while already in a broadcast");
            active = callbacks.values().toArray(new Object[0][]);
            count = active.length;
            return count;
        }
    }
    @SuppressWarnings("unchecked") public E getBroadcastItem(int i) { return (E) active[i][0]; }
    public Object getBroadcastCookie(int i) { return active[i][1]; }
    public void finishBroadcast() {
        synchronized (callbacks) {
            if (count < 0) throw new IllegalStateException("finishBroadcast() called outside of a broadcast");
            active = null;
            count = -1;
        }
    }
    public void broadcast(Consumer<E> action) {
        int n = beginBroadcast();
        try { for (int i = 0; i < n; i++) action.accept(getBroadcastItem(i)); } finally { finishBroadcast(); }
    }
    @SuppressWarnings("unchecked") public <C> void broadcastForEachCookie(Consumer<C> action) {
        int n = beginBroadcast();
        try { for (int i = 0; i < n; i++) action.accept((C) getBroadcastCookie(i)); } finally { finishBroadcast(); }
    }
    public int getRegisteredCallbackCount() { synchronized (callbacks) { return killed ? 0 : callbacks.size(); } }
    @SuppressWarnings("unchecked") public E getRegisteredCallbackItem(int i) { synchronized (callbacks) { return killed ? null : (E) list().get(i)[0]; } }
    public Object getRegisteredCallbackCookie(int i) { synchronized (callbacks) { return killed ? null : list().get(i)[1]; } }

    private List<Object[]> list() { return new ArrayList<>(callbacks.values()); }
    private static IBinder key(IInterface c) {
        IBinder b = c.asBinder();
        // An interface without a binder stands for itself.
        return b != null ? b : new Self(c);
    }
    private record Self(IInterface c) implements IBinder {
        public String getInterfaceDescriptor() { return null; }
        public boolean pingBinder() { return true; }
        public boolean isBinderAlive() { return true; }
        public IInterface queryLocalInterface(String d) { return c; }
        public boolean transact(int code, Parcel data, Parcel reply, int flags) { return false; }
        public void linkToDeath(DeathRecipient r, int f) {}
        public boolean unlinkToDeath(DeathRecipient r, int f) { return true; }
        @Override public boolean equals(Object o) { return o instanceof Self s && s.c == c; }
        @Override public int hashCode() { return System.identityHashCode(c); }
    }
}
