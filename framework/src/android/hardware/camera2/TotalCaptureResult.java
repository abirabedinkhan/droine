package android.hardware.camera2;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** A whole result: Droine has no partial ones. */
public final class TotalCaptureResult extends CaptureResult {
    TotalCaptureResult(CaptureRequest r, Map<String, Object> v, long frame, int sequence) { super(r, v, frame, sequence); }
    public List<CaptureResult> getPartialResults() { return Collections.emptyList(); }
    public Map<String, CaptureResult> getPhysicalCameraResults() { return Collections.emptyMap(); }
    public Map<String, TotalCaptureResult> getPhysicalCameraTotalResults() { return Collections.emptyMap(); }
}
