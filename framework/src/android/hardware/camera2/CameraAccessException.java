package android.hardware.camera2;

/** A camera that cannot be reached. */
public class CameraAccessException extends android.util.AndroidException {
    public static final int CAMERA_IN_USE = 4, MAX_CAMERAS_IN_USE = 5, CAMERA_DISABLED = 1, CAMERA_DISCONNECTED = 2, CAMERA_ERROR = 3;
    private final int reason;
    public CameraAccessException(int reason) { this(reason, "camera access error " + reason); }
    public CameraAccessException(int reason, String m) { super(m); this.reason = reason; }
    public CameraAccessException(int reason, String m, Throwable c) { super(m); initCause(c); this.reason = reason; }
    public CameraAccessException(int reason, Throwable c) { super(String.valueOf(c)); initCause(c); this.reason = reason; }
    public final int getReason() { return reason; }
}
