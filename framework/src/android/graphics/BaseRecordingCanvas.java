package android.graphics;

/** Records without knowing where it will be drawn, so that nothing is left out. */
public class BaseRecordingCanvas extends Canvas {
    BaseRecordingCanvas() {}
    @Override public boolean quickReject(float l, float t, float r, float b) { return false; }
    /** Fills the node, not the frame. */
    @Override public void drawColor(int c) {
        Paint p = new Paint();
        p.setColor(c);
        drawRect(0, 0, getWidth(), getHeight(), p);
    }
}
