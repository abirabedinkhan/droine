package android.os;

public final class Message implements Parcelable {
    public int what, arg1, arg2;
    public Object obj;
    long when;
    Handler target;
    Runnable callback;
    private Bundle data;
    public static Message obtain() { return new Message(); }
    public static Message obtain(Handler h) { Message m = new Message(); m.target = h; return m; }
    public static Message obtain(Handler h, int what) { Message m = obtain(h); m.what = what; return m; }
    public static Message obtain(Handler h, int what, Object obj) { Message m = obtain(h, what); m.obj = obj; return m; }
    public static Message obtain(Handler h, int what, int a, int b) { Message m = obtain(h, what); m.arg1 = a; m.arg2 = b; return m; }
    public static Message obtain(Handler h, Runnable r) { Message m = obtain(h); m.callback = r; return m; }
    public void sendToTarget() { target.sendMessage(this); }
    public Handler getTarget() { return target; }
    public void setTarget(Handler h) { target = h; }
    public Runnable getCallback() { return callback; }
    public long getWhen() { return when; }
    public Bundle getData() { if (data == null) data = new Bundle(); return data; }
    public Bundle peekData() { return data; }
    public void setData(Bundle b) { data = b; }
    public void recycle() {}
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int flags) { p.writeInt(what); p.writeInt(arg1); p.writeInt(arg2); }
}
