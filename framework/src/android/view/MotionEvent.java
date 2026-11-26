package android.view;

/** Single-pointer motion event. */
public final class MotionEvent extends InputEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3, ACTION_OUTSIDE = 4, ACTION_POINTER_DOWN = 5, ACTION_POINTER_UP = 6, ACTION_HOVER_MOVE = 7, ACTION_SCROLL = 8, ACTION_MASK = 255, AXIS_VSCROLL = 9, AXIS_HSCROLL = 10;
    private static long down;
    private int action;
    private float x, y;
    private final float rx, ry, sx, sy;
    public MotionEvent(int a, float x, float y, float sx, float sy) { action = a; this.x = rx = x; this.y = ry = y; this.sx = sx; this.sy = sy; if (a == 0) down = time; }
    /** Host hook: when the host saw the event, rather than when it is handled. */
    public void hostTime(long t) { time = t; if (getActionMasked() == ACTION_DOWN) down = t; }
    public static MotionEvent obtain(MotionEvent e) { MotionEvent m = new MotionEvent(e.action, e.rx, e.ry, e.sx, e.sy); m.x = e.x; m.y = e.y; return m; }
    public static MotionEvent obtain(long d, long t, int a, float x, float y, int meta) { return new MotionEvent(a, x, y, 0, 0); }
    public int getAction() { return action; }
    public int getActionMasked() { return action & ACTION_MASK; }
    public int getActionIndex() { return 0; }
    public void setAction(int a) { action = a; }
    public float getX() { return x; }
    public float getY() { return y; }
    public float getX(int i) { return x; }
    public float getY(int i) { return y; }
    public float getRawX() { return rx; }
    public float getRawY() { return ry; }
    public int getPointerCount() { return 1; }
    public int getPointerId(int i) { return 0; }
    public int findPointerIndex(int id) { return id == 0 ? 0 : -1; }
    public int getHistorySize() { return 0; }
    public float getPressure() { return 1; }
    public int getMetaState() { return 0; }
    public int getButtonState() { return 0; }
    public int getToolType(int i) { return 1; }
    public long getDownTime() { return down; }
    public float getAxisValue(int a) { return a == AXIS_VSCROLL ? sy : a == AXIS_HSCROLL ? sx : 0; }
    public void offsetLocation(float dx, float dy) { x += dx; y += dy; }
    public void setLocation(float x, float y) { this.x = x; this.y = y; }
    public void recycle() {}
    public float getRawX(int i) { return rx; }
    public float getRawY(int i) { return ry; }
    public float getPressure(int i) { return 1; }
    public float getSize() { return 0; }
    public float getSize(int i) { return 0; }
    public float getTouchMajor() { return 0; }
    public float getTouchMinor() { return 0; }
    public float getXPrecision() { return 1; }
    public float getYPrecision() { return 1; }
    public int getFlags() { return 0; }
    public int getEdgeFlags() { return 0; }
    public int getClassification() { return 0; }
    public float getHistoricalX(int i) { return x; }
    public float getHistoricalY(int i) { return y; }
    public long getHistoricalEventTime(int i) { return time; }
    public boolean isFromSource(int s) { return (getSource() & s) == s; }
    public float getAxisValue(int a, int i) { return getAxisValue(a); }
    public static MotionEvent obtainNoHistory(MotionEvent e) { return obtain(e); }
    public static MotionEvent obtain(long d, long t, int a, float x, float y, float p, float s, int m, float px, float py, int dev, int edge) { return new MotionEvent(a, x, y, 0, 0); }
    public static MotionEvent obtain(long d, long t, int a, int n, float x, float y, float p, float s, int m, float px, float py, int dev, int edge) { return new MotionEvent(a, x, y, 0, 0); }
}
