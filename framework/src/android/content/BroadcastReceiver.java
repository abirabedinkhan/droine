package android.content;

public abstract class BroadcastReceiver {
    private String data;
    private int code;
    public abstract void onReceive(Context c, Intent i);
    public final void setResultCode(int c) { code = c; }
    public final int getResultCode() { return code; }
    public final String getResultData() { return data; }
    public final void setResultData(String d) { data = d; }
    public final void abortBroadcast() {}
}
