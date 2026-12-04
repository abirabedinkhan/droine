package android.hardware.camera2.params;

import android.util.Range;
import android.util.Size;
import android.view.Surface;
import java.util.Set;

/** The sizes and formats a camera writes: the same sizes for every format, at up to 30 frames a second. */
public final class StreamConfigurationMap {
    private static final int YUV_420_888 = 0x23, PRIVATE = 0x22, JPEG = 0x100, NV21 = 0x11;
    private static final int[] FORMATS = {YUV_420_888, PRIVATE, JPEG, NV21};
    private static final Set<String> CLASSES = Set.of("android.media.ImageReader", "android.media.MediaRecorder", "android.media.MediaCodec",
            "android.renderscript.Allocation", "android.view.SurfaceHolder", "android.graphics.SurfaceTexture", "android.view.SurfaceView");
    static final long FRAME = 33_333_333L;
    private final Size[] sizes;
    /** Host hook: biggest first. */
    public StreamConfigurationMap(Size[] sizes) { this.sizes = sizes.clone(); }
    public int[] getOutputFormats() { return FORMATS.clone(); }
    public int[] getValidOutputFormatsForInput(int f) { return new int[0]; }
    public int[] getInputFormats() { return new int[0]; }
    public Size[] getInputSizes(int f) { return null; }
    public boolean isOutputSupportedFor(int f) { for (int x : FORMATS) if (x == f) return true; return false; }
    public static <T> boolean isOutputSupportedFor(Class<T> c) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) if (CLASSES.contains(k.getName())) return true;
        return false;
    }
    public boolean isOutputSupportedFor(Surface s) { if (s == null) throw new NullPointerException("surface must not be null"); return true; }
    public <T> Size[] getOutputSizes(Class<T> c) { return isOutputSupportedFor(c) ? sizes.clone() : null; }
    public Size[] getOutputSizes(int f) { return isOutputSupportedFor(f) ? sizes.clone() : null; }
    public Size[] getHighResolutionOutputSizes(int f) { return isOutputSupportedFor(f) ? new Size[0] : null; }
    public Size[] getHighSpeedVideoSizes() { return new Size[0]; }
    public Range<Integer>[] getHighSpeedVideoFpsRangesFor(Size s) { throw new IllegalArgumentException("Size " + s + " does not support high speed video recording"); }
    @SuppressWarnings("unchecked")
    public Range<Integer>[] getHighSpeedVideoFpsRanges() { return new Range[0]; }
    public Size[] getHighSpeedVideoSizesFor(Range<Integer> r) { throw new IllegalArgumentException("FpsRange " + r + " does not support high speed video recording"); }
    private void check(Size s) { for (Size x : sizes) if (x.equals(s)) return; throw new IllegalArgumentException("size was not supported"); }
    public long getOutputMinFrameDuration(int f, Size s) { check(s); return FRAME; }
    public <T> long getOutputMinFrameDuration(Class<T> c, Size s) { check(s); return FRAME; }
    public long getOutputStallDuration(int f, Size s) { check(s); return 0; }
    public <T> long getOutputStallDuration(Class<T> c, Size s) { check(s); return 0; }
    @Override public String toString() { return "StreamConfiguration(" + java.util.Arrays.toString(sizes) + ")"; }
}
