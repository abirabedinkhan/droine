package android.os;

public final class Looper {
    private static final ThreadLocal<Looper> TL = new ThreadLocal<>();
    private static Looper main;
    final MessageQueue queue = new MessageQueue();
    private final Thread thread = Thread.currentThread();
    private Looper() {}
    public static void prepare() {
        if (TL.get() != null) throw new RuntimeException("Only one Looper may be created per thread");
        TL.set(new Looper());
    }
    public static void prepareMainLooper() { prepare(); main = TL.get(); }
    public static Looper getMainLooper() { return main; }
    public static Looper myLooper() { return TL.get(); }
    public static MessageQueue myQueue() { return TL.get().queue; }
    public static void loop() {
        Looper l = TL.get();
        if (l == null) throw new RuntimeException("No Looper; Looper.prepare() wasn't called on this thread.");
        for (Message m; (m = l.queue.next()) != null; ) {
            android.util.Printer p = l.logging;
            if (p != null) p.println(">>>>> Dispatching to " + m.target + " " + m.callback + ": " + m.what);
            m.target.dispatchMessage(m);
            if (p != null) p.println("<<<<< Finished to " + m.target + " " + m.callback);
        }
    }
    private android.util.Printer logging;
    public void setMessageLogging(android.util.Printer p) { logging = p; }
    public Thread getThread() { return thread; }
    public MessageQueue getQueue() { return queue; }
    public boolean isCurrentThread() { return Thread.currentThread() == thread; }
    public void quit() { queue.quit(false); }
    public void quitSafely() { queue.quit(true); }
}
