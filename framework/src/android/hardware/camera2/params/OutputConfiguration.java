package android.hardware.camera2.params;

import android.os.Parcel;
import android.os.Parcelable;
import android.util.Size;
import android.view.Surface;
import java.util.ArrayList;
import java.util.List;

/** One output of a capture session: a surface, or a size whose surface comes later. */
public final class OutputConfiguration implements Parcelable {
    public static final int SURFACE_GROUP_ID_NONE = -1, ROTATION_0 = 0, ROTATION_90 = 1, ROTATION_180 = 2, ROTATION_270 = 3;
    public static final int MIRROR_MODE_AUTO = 0, MIRROR_MODE_NONE = 1, MIRROR_MODE_H = 2, MIRROR_MODE_V = 3;
    public static final int TIMESTAMP_BASE_DEFAULT = 0, TIMESTAMP_BASE_SENSOR = 1, TIMESTAMP_BASE_MONOTONIC = 2, TIMESTAMP_BASE_REALTIME = 3, TIMESTAMP_BASE_CHOREOGRAPHER_SYNCED = 4, TIMESTAMP_BASE_READOUT_SENSOR = 5;
    private final List<Surface> surfaces = new ArrayList<>();
    private final int group;
    private final Size size;
    private boolean shared;
    private int mirror, timestampBase, rotation;
    private long useCase, profile = 1;
    private String physical;
    public OutputConfiguration(Surface s) { this(SURFACE_GROUP_ID_NONE, s); }
    public OutputConfiguration(int group, Surface s) { this(group, s, ROTATION_0); }
    public OutputConfiguration(int group, Surface s, int rotation) {
        if (s == null) throw new NullPointerException("Surface must not be null");
        this.group = group;
        this.rotation = rotation;
        surfaces.add(s);
        size = null;
    }
    public <T> OutputConfiguration(Size s, Class<T> c) {
        if (!StreamConfigurationMap.isOutputSupportedFor(c)) throw new IllegalArgumentException("Class not supported");
        group = SURFACE_GROUP_ID_NONE;
        size = s;
    }
    public synchronized void enableSurfaceSharing() { shared = true; }
    public void setPhysicalCameraId(String id) { physical = id; }
    public void addSensorPixelModeUsed(int m) {}
    public void removeSensorPixelModeUsed(int m) {}
    public void setDynamicRangeProfile(long p) { profile = p; }
    public long getDynamicRangeProfile() { return profile; }
    public void setColorSpace(android.graphics.ColorSpace.Named c) {}
    public void clearColorSpace() {}
    public void setStreamUseCase(long u) { useCase = u; }
    public long getStreamUseCase() { return useCase; }
    public void setTimestampBase(int b) { timestampBase = b; }
    public int getTimestampBase() { return timestampBase; }
    public void setMirrorMode(int m) { mirror = m; }
    public int getMirrorMode() { return mirror; }
    public void setReadoutTimestampEnabled(boolean b) {}
    public boolean isReadoutTimestampEnabled() { return false; }
    public synchronized void addSurface(Surface s) {
        if (s == null) throw new IllegalArgumentException("Surface must not be null");
        if (!surfaces.isEmpty() && !shared) throw new IllegalStateException("Cannot have 2 surfaces for a non-sharing configuration");
        if (!surfaces.contains(s)) surfaces.add(s);
    }
    public synchronized void removeSurface(Surface s) { surfaces.remove(s); }
    public int getMaxSharedSurfaceCount() { return 4; }
    public synchronized Surface getSurface() { return surfaces.isEmpty() ? null : surfaces.get(0); }
    public synchronized List<Surface> getSurfaces() { return new ArrayList<>(surfaces); }
    public int getSurfaceGroupId() { return group; }
    public int getRotation() { return rotation; }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) {}
    public static final Parcelable.Creator<OutputConfiguration> CREATOR = new Parcelable.Creator<>() {
        public OutputConfiguration createFromParcel(Parcel p) { return new OutputConfiguration(new Size(1, 1), android.graphics.SurfaceTexture.class); }
        public OutputConfiguration[] newArray(int n) { return new OutputConfiguration[n]; }
    };
}
