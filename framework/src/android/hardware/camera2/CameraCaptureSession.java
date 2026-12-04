package android.hardware.camera2;

import android.hardware.camera2.params.OutputConfiguration;
import android.os.Handler;
import android.view.Surface;
import java.util.List;
import java.util.concurrent.Executor;

/** Requests for pictures, sent to a configured set of outputs. */
public abstract class CameraCaptureSession implements AutoCloseable {
    public static final int SESSION_ID_NONE = -1;
    public CameraCaptureSession() {}
    public abstract CameraDevice getDevice();
    public abstract void prepare(Surface s) throws CameraAccessException;
    public void prepare(int max, Surface s) throws CameraAccessException { prepare(s); }
    public void tearDown(Surface s) throws CameraAccessException {}
    public abstract void finalizeOutputConfigurations(List<OutputConfiguration> l) throws CameraAccessException;
    public abstract int capture(CaptureRequest r, CaptureCallback cb, Handler h) throws CameraAccessException;
    public int captureSingleRequest(CaptureRequest r, Executor e, CaptureCallback cb) throws CameraAccessException { throw new UnsupportedOperationException("Subclasses must override this method"); }
    public abstract int captureBurst(List<CaptureRequest> l, CaptureCallback cb, Handler h) throws CameraAccessException;
    public int captureBurstRequests(List<CaptureRequest> l, Executor e, CaptureCallback cb) throws CameraAccessException { throw new UnsupportedOperationException("Subclasses must override this method"); }
    public abstract int setRepeatingRequest(CaptureRequest r, CaptureCallback cb, Handler h) throws CameraAccessException;
    public int setSingleRepeatingRequest(CaptureRequest r, Executor e, CaptureCallback cb) throws CameraAccessException { throw new UnsupportedOperationException("Subclasses must override this method"); }
    public abstract int setRepeatingBurst(List<CaptureRequest> l, CaptureCallback cb, Handler h) throws CameraAccessException;
    public int setRepeatingBurstRequests(List<CaptureRequest> l, Executor e, CaptureCallback cb) throws CameraAccessException { throw new UnsupportedOperationException("Subclasses must override this method"); }
    public abstract void stopRepeating() throws CameraAccessException;
    public abstract void abortCaptures() throws CameraAccessException;
    public abstract boolean isReprocessable();
    public abstract Surface getInputSurface();
    public void updateOutputConfiguration(OutputConfiguration c) throws CameraAccessException {}
    public abstract void close();

    public abstract static class StateCallback {
        public StateCallback() {}
        public abstract void onConfigured(CameraCaptureSession s);
        public abstract void onConfigureFailed(CameraCaptureSession s);
        public void onReady(CameraCaptureSession s) {}
        public void onActive(CameraCaptureSession s) {}
        public void onCaptureQueueEmpty(CameraCaptureSession s) {}
        public void onClosed(CameraCaptureSession s) {}
        public void onSurfacePrepared(CameraCaptureSession s, Surface surface) {}
    }
    public abstract static class CaptureCallback {
        public static final int NO_FRAMES_CAPTURED = -1;
        public CaptureCallback() {}
        public void onCaptureStarted(CameraCaptureSession s, CaptureRequest r, long timestamp, long frame) {}
        public void onReadoutStarted(CameraCaptureSession s, CaptureRequest r, long timestamp, long frame) {}
        public void onCaptureProgressed(CameraCaptureSession s, CaptureRequest r, CaptureResult partial) {}
        public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r, TotalCaptureResult result) {}
        public void onCaptureFailed(CameraCaptureSession s, CaptureRequest r, CaptureFailure f) {}
        public void onCaptureSequenceCompleted(CameraCaptureSession s, int sequence, long frame) {}
        public void onCaptureSequenceAborted(CameraCaptureSession s, int sequence) {}
        public void onCaptureBufferLost(CameraCaptureSession s, CaptureRequest r, Surface target, long frame) {}
    }
}
