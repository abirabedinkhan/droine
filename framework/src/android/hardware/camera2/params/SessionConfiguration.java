package android.hardware.camera2.params;

import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CaptureRequest;
import android.os.Parcel;
import android.os.Parcelable;
import java.util.List;
import java.util.concurrent.Executor;

/** How to make a capture session. */
public final class SessionConfiguration implements Parcelable {
    public static final int SESSION_REGULAR = 0, SESSION_HIGH_SPEED = 1;
    private final int type;
    private final List<OutputConfiguration> outputs;
    private final Executor executor;
    private final CameraCaptureSession.StateCallback callback;
    private InputConfiguration input;
    private CaptureRequest parameters;
    public SessionConfiguration(int type, List<OutputConfiguration> outputs, Executor e, CameraCaptureSession.StateCallback cb) {
        this.type = type;
        this.outputs = outputs;
        executor = e;
        callback = cb;
    }
    public int getSessionType() { return type; }
    public List<OutputConfiguration> getOutputConfigurations() { return outputs; }
    public CameraCaptureSession.StateCallback getStateCallback() { return callback; }
    public Executor getExecutor() { return executor; }
    public void setInputConfiguration(InputConfiguration i) { input = i; }
    public InputConfiguration getInputConfiguration() { return input; }
    public void setSessionParameters(CaptureRequest r) { parameters = r; }
    public CaptureRequest getSessionParameters() { return parameters; }
    public void setColorSpace(android.graphics.ColorSpace.Named c) {}
    public void clearColorSpace() {}
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) {}
    public static final Parcelable.Creator<SessionConfiguration> CREATOR = new Parcelable.Creator<>() {
        public SessionConfiguration createFromParcel(Parcel p) { return new SessionConfiguration(SESSION_REGULAR, List.of(), null, null); }
        public SessionConfiguration[] newArray(int n) { return new SessionConfiguration[n]; }
    };
}
