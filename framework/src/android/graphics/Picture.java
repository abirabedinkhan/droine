package android.graphics;

/** A recorded drawing. Droine records it into a picture of its size and draws that picture back. */
public class Picture {
    private Bitmap image;
    private Canvas recording;
    private int width, height;
    public Picture() {}
    public Picture(Picture p) { if (p != null && p.image != null) { image = p.image.copy(Bitmap.Config.ARGB_8888, false); width = p.width; height = p.height; } }
    public Canvas beginRecording(int w, int h) {
        if (recording != null) throw new IllegalStateException("Picture already recording, must call #endRecording()");
        width = w;
        height = h;
        image = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        recording = new Canvas(image);
        return recording;
    }
    public void endRecording() { recording = null; }
    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public boolean requiresHardwareAcceleration() { return false; }
    public void draw(Canvas c) {
        if (recording != null) endRecording();
        if (image != null && width > 0 && height > 0) c.drawBitmap(image, 0, 0, null);
    }
}
