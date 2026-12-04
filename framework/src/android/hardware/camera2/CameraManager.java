package android.hardware.camera2;

import android.content.pm.PackageManager;
import android.os.Handler;
import java.util.Set;
import java.util.concurrent.Executor;

/** The computer's camera, offered as a back and a front camera (see Webcam). */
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
    public CameraManager() {}
    public String[] getCameraIdList() throws CameraAccessException { return Webcam.ids(); }
    public Set<Set<String>> getConcurrentCameraIds() throws CameraAccessException { return Set.of(); }
    public boolean isConcurrentSessionConfigurationSupported(java.util.Map<String, android.hardware.camera2.params.SessionConfiguration> m) throws CameraAccessException { return false; }
    public CameraCharacteristics getCameraCharacteristics(String id) throws CameraAccessException {
        if (id == null) throw new IllegalArgumentException("cameraId was null");
        if (!Webcam.known(id)) throw new IllegalArgumentException("getCameraCharacteristics:" + id + ": unknown camera");
        return Webcam.characteristics(id);
    }
    public void openCamera(String id, CameraDevice.StateCallback cb, Handler h) throws CameraAccessException { openCamera(id, Webcam.runner(h), cb); }
    public void openCamera(String id, Executor e, CameraDevice.StateCallback cb) throws CameraAccessException {
        if (id == null) throw new IllegalArgumentException("cameraId was null");
        if (cb == null) throw new IllegalArgumentException("callback was null");
        if (e == null) throw new IllegalArgumentException("executor was null");
        if (android.app.Permissions.check("android.permission.CAMERA") != PackageManager.PERMISSION_GRANTED) throw new SecurityException("Lacking privileges to access camera service");
        if (!Webcam.known(id)) throw new IllegalArgumentException("Camera id " + id + " does not match any currently connected camera device");
        Webcam.Device d = Webcam.open(id, cb, e);
        e.execute(() -> cb.onOpened(d));
    }
    public void registerAvailabilityCallback(AvailabilityCallback c, Handler h) { registerAvailabilityCallback(Webcam.runner(h), c); }
    public void registerAvailabilityCallback(Executor e, AvailabilityCallback c) { for (String id : Webcam.ids()) e.execute(() -> c.onCameraAvailable(id)); }
    public void unregisterAvailabilityCallback(AvailabilityCallback c) {}
    public void registerTorchCallback(TorchCallback c, Handler h) { registerTorchCallback(Webcam.runner(h), c); }
    public void registerTorchCallback(Executor e, TorchCallback c) { for (String id : Webcam.ids()) e.execute(() -> c.onTorchModeUnavailable(id)); }
    public void unregisterTorchCallback(TorchCallback c) {}
    public void setTorchMode(String id, boolean on) throws CameraAccessException { throw new IllegalArgumentException("Camera " + id + " does not have a flash unit"); }
    public int getTorchStrengthLevel(String id) throws CameraAccessException { throw new IllegalArgumentException("Camera " + id + " does not have a flash unit"); }
}
