package android.hardware.camera2;

import android.os.Handler;

/** Cameras are only offered through android.hardware.Camera, so this lists none. */
public final class CameraManager {
    public abstract static class AvailabilityCallback {
        public void onCameraAvailable(String id) {}
        public void onCameraUnavailable(String id) {}
        public void onCameraAccessPrioritiesChanged() {}
        public void onPhysicalCameraAvailable(String id, String p) {}
        public void onPhysicalCameraUnavailable(String id, String p) {}
    }
    public abstract static class TorchCallback {
        public void onTorchModeUnavailable(String id) {}
        public void onTorchModeChanged(String id, boolean on) {}
        public void onTorchStrengthLevelChanged(String id, int v) {}
    }
    public String[] getCameraIdList() { return new String[0]; }
    public void registerAvailabilityCallback(AvailabilityCallback c, Handler h) {}
    public void unregisterAvailabilityCallback(AvailabilityCallback c) {}
    public void registerTorchCallback(TorchCallback c, Handler h) {}
    public void unregisterTorchCallback(TorchCallback c) {}
    public CameraCharacteristics getCameraCharacteristics(String id) { throw new IllegalArgumentException("unknown camera " + id); }
}
