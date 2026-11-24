package android.view;

public abstract class InputEvent {
    final long time = android.os.SystemClock.uptimeMillis();
    public final long getEventTime() { return time; }
    public int getSource() { return 0x1002; }
    public int getDeviceId() { return 0; }
}
