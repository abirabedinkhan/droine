package android.os;

public class Handler {
    public interface Callback { boolean handleMessage(Message m); }
    private final Looper looper;
    private final Callback cb;
    public Handler() { this(Looper.myLooper(), null); }
    public Handler(Callback c) { this(Looper.myLooper(), c); }
    public Handler(Looper l) { this(l, null); }
    public Handler(Looper l, Callback c) {
        if (l == null) throw new RuntimeException("Can't create handler inside thread " + Thread.currentThread() + " that has not called Looper.prepare()");
        looper = l;
        cb = c;
    }
    public static Handler createAsync(Looper l) { return new Handler(l); }
    public static Handler createAsync(Looper l, Callback c) { return new Handler(l, c); }
    public void handleMessage(Message m) {}
    public void dispatchMessage(Message m) {
        if (m.callback != null) m.callback.run();
        else if (cb == null || !cb.handleMessage(m)) handleMessage(m);
    }
    public final Looper getLooper() { return looper; }
    public boolean sendMessageAtTime(Message m, long at) { m.target = this; return looper.queue.enqueue(m, at); }
    public final boolean sendMessageDelayed(Message m, long ms) { return sendMessageAtTime(m, SystemClock.uptimeMillis() + Math.max(0, ms)); }
    public final boolean sendMessage(Message m) { return sendMessageDelayed(m, 0); }
    public final boolean sendMessageAtFrontOfQueue(Message m) { return sendMessageAtTime(m, 0); }
    public final boolean sendEmptyMessage(int w) { return sendMessage(obtainMessage(w)); }
    public final boolean sendEmptyMessageDelayed(int w, long ms) { return sendMessageDelayed(obtainMessage(w), ms); }
    public final boolean post(Runnable r) { return sendMessage(Message.obtain(this, r)); }
    public final boolean postDelayed(Runnable r, long ms) { return sendMessageDelayed(Message.obtain(this, r), ms); }
    public final boolean postDelayed(Runnable r, Object token, long ms) { Message m = Message.obtain(this, r); m.obj = token; return sendMessageDelayed(m, ms); }
    public final boolean postAtTime(Runnable r, long at) { return sendMessageAtTime(Message.obtain(this, r), at); }
    public final boolean postAtFrontOfQueue(Runnable r) { return sendMessageAtTime(Message.obtain(this, r), 0); }
    public final void removeCallbacks(Runnable r) { looper.queue.remove(m -> m.target == this && m.callback == r); }
    public final void removeMessages(int w) { looper.queue.remove(m -> m.target == this && m.callback == null && m.what == w); }
    public final void removeMessages(int w, Object o) { looper.queue.remove(m -> m.target == this && m.callback == null && m.what == w && (o == null || m.obj == o)); }
    public final void removeCallbacksAndMessages(Object token) { looper.queue.remove(m -> m.target == this && (token == null || m.obj == token)); }
    public final boolean hasMessages(int w) { return looper.queue.has(m -> m.target == this && m.callback == null && m.what == w); }
    public final boolean hasCallbacks(Runnable r) { return looper.queue.has(m -> m.target == this && m.callback == r); }
    public final Message obtainMessage() { return Message.obtain(this); }
    public final Message obtainMessage(int w) { return Message.obtain(this, w); }
    public final Message obtainMessage(int w, Object o) { return Message.obtain(this, w, o); }
    public final Message obtainMessage(int w, int a, int b) { return Message.obtain(this, w, a, b); }
    public final Message obtainMessage(int w, int a, int b, Object o) { Message m = Message.obtain(this, w, a, b); m.obj = o; return m; }
    public final boolean hasMessages(int w, Object o) { return looper.queue.has(m -> m.target == this && m.callback == null && m.what == w && (o == null || m.obj == o)); }
    public final boolean postAtTime(Runnable r, Object t, long at) { Message m = Message.obtain(this, r); m.obj = t; return sendMessageAtTime(m, at); }
    public final void removeCallbacks(Runnable r, Object t) { looper.queue.remove(m -> m.target == this && m.callback == r && (t == null || m.obj == t)); }
    public final boolean sendEmptyMessageAtTime(int w, long at) { return sendMessageAtTime(obtainMessage(w), at); }
    public String getMessageName(Message m) { return m.callback != null ? m.callback.getClass().getName() : "0x" + Integer.toHexString(m.what); }
}
