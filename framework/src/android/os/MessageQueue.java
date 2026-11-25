package android.os;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Predicate;

public final class MessageQueue {
    public interface IdleHandler { boolean queueIdle(); }
    private final ArrayList<Message> list = new ArrayList<>();
    private final ArrayList<IdleHandler> idle = new ArrayList<>();
    private boolean quitting;

    synchronized boolean enqueue(Message m, long when) {
        if (quitting) return false;
        m.when = when;
        int i = list.size();
        while (i > 0 && list.get(i - 1).when > when) i--;
        list.add(i, m);
        notifyAll();
        return true;
    }

    /** Blocks for the next due message; null once quit. */
    Message next() {
        boolean idled = false;
        while (true) {
            int watched = dev.droine.rt.NativeBridge.pollLooper();
            List<IdleHandler> run = List.of();
            synchronized (this) {
                long now = SystemClock.uptimeMillis();
                if (!list.isEmpty() && list.get(0).when <= now) return list.remove(0);
                if (quitting) return null;
                if (!idled && !idle.isEmpty()) {
                    run = new ArrayList<>(idle);
                } else {
                    // Descriptors are polled.
                    long due = list.isEmpty() ? 0 : list.get(0).when - now;
                    try { wait(watched == 0 ? due : due == 0 ? 4 : Math.min(4, due)); } catch (InterruptedException e) { return null; }
                    continue;
                }
            }
            idled = true;
            for (IdleHandler h : run) {
                boolean keep = false;
                // As on Android, an error ends the handler and not the app.
                try { keep = h.queueIdle(); } catch (Throwable t) { android.util.Log.wtf("MessageQueue", "IdleHandler threw exception", t); }
                if (!keep) removeIdleHandler(h);
            }
        }
    }

    synchronized void remove(Predicate<Message> p) { list.removeIf(p); }
    synchronized boolean has(Predicate<Message> p) { return list.stream().anyMatch(p); }
    synchronized void quit(boolean safely) {
        quitting = true;
        long now = SystemClock.uptimeMillis();
        list.removeIf(m -> !safely || m.when > now);
        notifyAll();
    }
    public synchronized void addIdleHandler(IdleHandler h) { idle.add(h); notifyAll(); }
    public synchronized void removeIdleHandler(IdleHandler h) { idle.remove(h); }
    public synchronized boolean isIdle() { return list.isEmpty() || list.get(0).when > SystemClock.uptimeMillis(); }
}
