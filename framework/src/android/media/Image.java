package android.media;

import android.graphics.Rect;
import java.nio.ByteBuffer;

/** A picture with its pixels in planes. */
public abstract class Image implements AutoCloseable {
    protected Image() {}
    public abstract int getFormat();
    public abstract int getWidth();
    public abstract int getHeight();
    public abstract long getTimestamp();
    public abstract Plane[] getPlanes();
    public abstract void close();
    public int getTransform() { return 0; }
    public int getScalingMode() { return 0; }
    public int getPlaneCount() { return getPlanes().length; }
    public android.hardware.HardwareBuffer getHardwareBuffer() { return null; }
    public void setTimestamp(long t) {}
    public int getDataSpace() { return 0; }
    public void setDataSpace(int d) {}
    private Rect crop;
    public Rect getCropRect() { return crop == null ? new Rect(0, 0, getWidth(), getHeight()) : new Rect(crop); }
    public void setCropRect(Rect r) {
        if (r != null) { r = new Rect(r); if (!r.intersect(0, 0, getWidth(), getHeight())) r.setEmpty(); }
        crop = r;
    }
    public abstract static class Plane {
        protected Plane() {}
        public abstract int getRowStride();
        public abstract int getPixelStride();
        public abstract ByteBuffer getBuffer();
    }
}
