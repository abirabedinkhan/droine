package android.hardware.camera2;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.ImageReader;
import android.os.Handler;
import android.os.Looper;
import android.util.Range;
import android.util.Rational;
import android.util.Size;
import android.util.SizeF;
import android.view.Surface;
import dev.droine.host.Gl;
import dev.droine.host.Native;
import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * The computer's camera through camera2, as the cameras of a phone held upright. It is offered
 * twice: "0" on the back and "1" on the front. They share the one device, so opening one closes
 * the other. Focus is fixed and exposure automatic; there is no flash.
 */
final class Webcam {
    static final String BACK = "0", FRONT = "1";
    private static final int YUV_420_888 = 0x23, PRIVATE = 0x22, JPEG = 0x100, NV21 = 0x11;
    private static final Size[] SIZES = {new Size(1920, 1080), new Size(1280, 720), new Size(960, 720), new Size(720, 480), new Size(640, 480), new Size(640, 360), new Size(352, 288), new Size(320, 240), new Size(176, 144)};
    private static final Size ACTIVE = SIZES[0];
    private static Device current;
    private Webcam() {}

    static String[] ids() { return Native.cameraCount() > 0 ? new String[] {BACK, FRONT} : new String[0]; }
    static boolean known(String id) { for (String s : ids()) if (s.equals(id)) return true; return false; }

    /** Runs callbacks on a handler, or on the caller's looper. */
    static Executor runner(Handler h) {
        Handler k = h != null ? h : new Handler(Looper.myLooper() != null ? Looper.myLooper() : Looper.getMainLooper());
        return k::post;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static CameraCharacteristics characteristics(String id) {
        boolean front = FRONT.equals(id);
        Rect active = new Rect(0, 0, ACTIVE.getWidth(), ACTIVE.getHeight());
        CameraCharacteristics c = new CameraCharacteristics();
        c.put(CameraCharacteristics.LENS_FACING, front ? CameraMetadata.LENS_FACING_FRONT : CameraMetadata.LENS_FACING_BACK);
        c.put(CameraCharacteristics.SENSOR_ORIENTATION, front ? 270 : 90);
        c.put(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL, CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED);
        c.put(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES, new int[] {CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE});
        c.put(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP, new StreamConfigurationMap(SIZES));
        c.put(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM, 1f);
        c.put(CameraCharacteristics.SCALER_CROPPING_TYPE, CameraMetadata.SCALER_CROPPING_TYPE_CENTER_ONLY);
        c.put(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE, new Range<>(1f, 1f));
        c.put(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE, active);
        c.put(CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE, new Rect(active));
        c.put(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE, ACTIVE);
        c.put(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE, new SizeF(4.8f, 2.7f));
        c.put(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE, CameraMetadata.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME);
        c.put(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE, new Range<>(100_000L, 100_000_000L));
        c.put(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE, new Range<>(100, 800));
        c.put(CameraCharacteristics.SENSOR_INFO_MAX_FRAME_DURATION, 100_000_000L);
        c.put(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS, new float[] {3.5f});
        c.put(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES, new float[] {2f});
        c.put(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE, 0f);
        c.put(CameraCharacteristics.LENS_INFO_HYPERFOCAL_DISTANCE, 0f);
        c.put(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION, CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED);
        c.put(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION, new int[] {0});
        c.put(CameraCharacteristics.FLASH_INFO_AVAILABLE, false);
        c.put(CameraCharacteristics.CONTROL_AVAILABLE_MODES, new int[] {CameraMetadata.CONTROL_MODE_AUTO});
        c.put(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES, new int[] {CameraMetadata.CONTROL_AE_MODE_ON});
        c.put(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES, new int[] {CameraMetadata.CONTROL_AF_MODE_OFF});
        c.put(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES, new int[] {CameraMetadata.CONTROL_AWB_MODE_AUTO});
        c.put(CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES, new int[] {CameraMetadata.CONTROL_AE_ANTIBANDING_MODE_AUTO});
        c.put(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES, new Range[] {new Range<>(15, 30), new Range<>(30, 30)});
        c.put(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE, new Range<>(0, 0));
        c.put(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP, new Rational(1, 2));
        c.put(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE, false);
        c.put(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE, false);
        c.put(CameraCharacteristics.CONTROL_MAX_REGIONS_AE, 0);
        c.put(CameraCharacteristics.CONTROL_MAX_REGIONS_AF, 0);
        c.put(CameraCharacteristics.CONTROL_MAX_REGIONS_AWB, 0);
        c.put(CameraCharacteristics.CONTROL_AVAILABLE_EFFECTS, new int[] {CameraMetadata.CONTROL_EFFECT_MODE_OFF});
        c.put(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES, new int[] {CameraMetadata.CONTROL_SCENE_MODE_DISABLED});
        c.put(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES, new int[] {CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF});
        c.put(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES, new int[] {CameraMetadata.STATISTICS_FACE_DETECT_MODE_OFF});
        c.put(CameraCharacteristics.STATISTICS_INFO_MAX_FACE_COUNT, 0);
        c.put(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_LENS_SHADING_MAP_MODES, new int[] {CameraMetadata.STATISTICS_LENS_SHADING_MAP_MODE_OFF});
        c.put(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES, new int[] {CameraMetadata.NOISE_REDUCTION_MODE_OFF});
        c.put(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES, new int[] {CameraMetadata.EDGE_MODE_OFF});
        c.put(CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_ABERRATION_MODES, new int[] {CameraMetadata.COLOR_CORRECTION_ABERRATION_MODE_OFF});
        c.put(CameraCharacteristics.SHADING_AVAILABLE_MODES, new int[] {CameraMetadata.SHADING_MODE_FAST});
        c.put(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES, new int[] {CameraMetadata.TONEMAP_MODE_FAST});
        c.put(CameraCharacteristics.HOT_PIXEL_AVAILABLE_HOT_PIXEL_MODES, new int[] {CameraMetadata.HOT_PIXEL_MODE_FAST});
        c.put(CameraCharacteristics.JPEG_AVAILABLE_THUMBNAIL_SIZES, new Size[] {new Size(0, 0)});
        c.put(CameraCharacteristics.REQUEST_PARTIAL_RESULT_COUNT, 1);
        c.put(CameraCharacteristics.REQUEST_PIPELINE_MAX_DEPTH, (byte) 4);
        c.put(CameraCharacteristics.REQUEST_MAX_NUM_OUTPUT_PROC, 3);
        c.put(CameraCharacteristics.REQUEST_MAX_NUM_OUTPUT_PROC_STALLING, 1);
        c.put(CameraCharacteristics.REQUEST_MAX_NUM_OUTPUT_RAW, 0);
        c.put(CameraCharacteristics.REQUEST_MAX_NUM_INPUT_STREAMS, 0);
        c.put(CameraCharacteristics.SYNC_MAX_LATENCY, CameraMetadata.SYNC_MAX_LATENCY_PER_FRAME_CONTROL);
        return c;
    }

    /** The settings a template starts with. */
    static Map<String, Object> defaults(int template) {
        Map<String, Object> m = new HashMap<>();
        m.put(CaptureRequest.CONTROL_MODE.getName(), CameraMetadata.CONTROL_MODE_AUTO);
        m.put(CaptureRequest.CONTROL_CAPTURE_INTENT.getName(), Math.min(template, CameraMetadata.CONTROL_CAPTURE_INTENT_MANUAL));
        m.put(CaptureRequest.CONTROL_AE_MODE.getName(), CameraMetadata.CONTROL_AE_MODE_ON);
        m.put(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE.getName(), CameraMetadata.CONTROL_AE_ANTIBANDING_MODE_AUTO);
        m.put(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION.getName(), 0);
        m.put(CaptureRequest.CONTROL_AE_LOCK.getName(), false);
        m.put(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE.getName(), template == CameraDevice.TEMPLATE_RECORD ? new Range<>(30, 30) : new Range<>(15, 30));
        m.put(CaptureRequest.CONTROL_AE_PRECAPTURE_TRIGGER.getName(), CameraMetadata.CONTROL_AE_PRECAPTURE_TRIGGER_IDLE);
        m.put(CaptureRequest.CONTROL_AF_MODE.getName(), CameraMetadata.CONTROL_AF_MODE_OFF);
        m.put(CaptureRequest.CONTROL_AF_TRIGGER.getName(), CameraMetadata.CONTROL_AF_TRIGGER_IDLE);
        m.put(CaptureRequest.CONTROL_AWB_MODE.getName(), CameraMetadata.CONTROL_AWB_MODE_AUTO);
        m.put(CaptureRequest.CONTROL_AWB_LOCK.getName(), false);
        m.put(CaptureRequest.CONTROL_EFFECT_MODE.getName(), CameraMetadata.CONTROL_EFFECT_MODE_OFF);
        m.put(CaptureRequest.CONTROL_SCENE_MODE.getName(), CameraMetadata.CONTROL_SCENE_MODE_DISABLED);
        m.put(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE.getName(), CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
        m.put(CaptureRequest.CONTROL_ZOOM_RATIO.getName(), 1f);
        m.put(CaptureRequest.FLASH_MODE.getName(), CameraMetadata.FLASH_MODE_OFF);
        m.put(CaptureRequest.LENS_FOCUS_DISTANCE.getName(), 0f);
        m.put(CaptureRequest.LENS_FOCAL_LENGTH.getName(), 3.5f);
        m.put(CaptureRequest.LENS_APERTURE.getName(), 2f);
        m.put(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE.getName(), 0);
        m.put(CaptureRequest.SCALER_CROP_REGION.getName(), new Rect(0, 0, ACTIVE.getWidth(), ACTIVE.getHeight()));
        m.put(CaptureRequest.JPEG_QUALITY.getName(), (byte) 95);
        m.put(CaptureRequest.JPEG_ORIENTATION.getName(), 0);
        m.put(CaptureRequest.NOISE_REDUCTION_MODE.getName(), CameraMetadata.NOISE_REDUCTION_MODE_OFF);
        m.put(CaptureRequest.EDGE_MODE.getName(), CameraMetadata.EDGE_MODE_OFF);
        m.put(CaptureRequest.STATISTICS_FACE_DETECT_MODE.getName(), CameraMetadata.STATISTICS_FACE_DETECT_MODE_OFF);
        return m;
    }

    /** Opens a camera; one that was open already is taken away from its app. */
    static Device open(String id, CameraDevice.StateCallback cb, Executor run) {
        android.util.Log.i("droine", "camera2: opening camera " + id + (FRONT.equals(id) ? " (front)" : " (back)"));
        Device old, d = new Device(id, cb, run);
        synchronized (Webcam.class) { old = current; current = d; }
        if (old != null) old.lost();
        return d;
    }
    private static synchronized void gone(Device d) { if (current == d) current = null; }

    static final class Device extends CameraDevice {
        private final String id;
        private final CameraDevice.StateCallback cb;
        private final Executor run;
        private Session session;
        private boolean closed;
        private int sequences;
        private long frames;
        Device(String id, CameraDevice.StateCallback cb, Executor run) { this.id = id; this.cb = cb; this.run = run; }
        @Override public String getId() { return id; }
        private synchronized void check() { if (closed) throw new IllegalStateException("CameraDevice was already closed"); }
        synchronized int sequence() { return sequences++; }
        synchronized long frame() { return frames++; }
        @Override public CaptureRequest.Builder createCaptureRequest(int template) throws CameraAccessException {
            check();
            if (template < TEMPLATE_PREVIEW || template > TEMPLATE_MANUAL) throw new IllegalArgumentException("Unknown template " + template);
            return new CaptureRequest.Builder(template, defaults(template));
        }
        @Override public void createCaptureSession(List<Surface> outputs, CameraCaptureSession.StateCallback cb, Handler h) throws CameraAccessException {
            List<OutputConfiguration> l = new ArrayList<>();
            for (Surface s : outputs) l.add(new OutputConfiguration(s));
            start(l, cb, runner(h));
        }
        @Override public void createCaptureSessionByOutputConfigurations(List<OutputConfiguration> outputs, CameraCaptureSession.StateCallback cb, Handler h) throws CameraAccessException { start(outputs, cb, runner(h)); }
        @Override public void createCaptureSession(SessionConfiguration c) throws CameraAccessException {
            if (c.getSessionType() != SessionConfiguration.SESSION_REGULAR) throw new IllegalArgumentException("Session type " + c.getSessionType() + " is not supported");
            start(c.getOutputConfigurations(), c.getStateCallback(), c.getExecutor());
        }
        private void start(List<OutputConfiguration> outputs, CameraCaptureSession.StateCallback cb, Executor run) {
            check();
            Session old, s;
            synchronized (this) {
                old = session;
                s = session = new Session(this, new ArrayList<>(outputs), cb, run);
            }
            if (old != null) old.close();
            run.execute(() -> { cb.onConfigured(s); cb.onReady(s); });
        }
        @Override public void close() {
            Session s;
            synchronized (this) { if (closed) return; closed = true; s = session; session = null; }
            if (s != null) s.close();
            gone(this);
            run.execute(() -> cb.onClosed(this));
        }
        /** Another camera took the device. */
        void lost() {
            Session s;
            synchronized (this) { if (closed) return; closed = true; s = session; session = null; }
            if (s != null) s.close();
            run.execute(() -> cb.onDisconnected(this));
        }
        /** The device stopped giving pictures. */
        void failed() {
            synchronized (this) { if (closed) return; closed = true; }
            gone(this);
            run.execute(() -> cb.onError(this, StateCallback.ERROR_CAMERA_DEVICE));
        }
    }

    /** Requests waiting to be taken, with whom to tell. */
    private static final class Job {
        final List<CaptureRequest> requests;
        final CameraCaptureSession.CaptureCallback cb;
        final Executor run;
        final int sequence;
        int next;
        volatile long last = -1;
        Job(List<CaptureRequest> r, CameraCaptureSession.CaptureCallback cb, Executor run, int sequence) { requests = r; this.cb = cb; this.run = run; this.sequence = sequence; }
    }

    static final class Session extends CameraCaptureSession {
        private final Device device;
        private final List<OutputConfiguration> outputs;
        private final CameraCaptureSession.StateCallback state;
        private final Executor run;
        private final ArrayDeque<Job> single = new ArrayDeque<>();
        private Job repeating;
        private boolean closed, focused;
        private Thread loop;
        Session(Device d, List<OutputConfiguration> outputs, CameraCaptureSession.StateCallback state, Executor run) { device = d; this.outputs = outputs; this.state = state; this.run = run; }
        @Override public CameraDevice getDevice() { return device; }
        @Override public void prepare(Surface s) { run.execute(() -> state.onSurfacePrepared(this, s)); }
        @Override public void finalizeOutputConfigurations(List<OutputConfiguration> l) {
            synchronized (this) { for (OutputConfiguration c : l) if (!outputs.contains(c)) outputs.add(c); }
        }
        @Override public boolean isReprocessable() { return false; }
        @Override public Surface getInputSurface() { return null; }
        private static Executor runner(Handler h, CaptureCallback cb) { return cb == null ? Runnable::run : Webcam.runner(h); }
        @Override public int capture(CaptureRequest r, CaptureCallback cb, Handler h) { return add(List.of(r), cb, runner(h, cb), false); }
        @Override public int captureSingleRequest(CaptureRequest r, Executor e, CaptureCallback cb) { return add(List.of(r), cb, e, false); }
        @Override public int captureBurst(List<CaptureRequest> l, CaptureCallback cb, Handler h) { return add(l, cb, runner(h, cb), false); }
        @Override public int captureBurstRequests(List<CaptureRequest> l, Executor e, CaptureCallback cb) { return add(l, cb, e, false); }
        @Override public int setRepeatingRequest(CaptureRequest r, CaptureCallback cb, Handler h) { return add(List.of(r), cb, runner(h, cb), true); }
        @Override public int setSingleRepeatingRequest(CaptureRequest r, Executor e, CaptureCallback cb) { return add(List.of(r), cb, e, true); }
        @Override public int setRepeatingBurst(List<CaptureRequest> l, CaptureCallback cb, Handler h) { return add(l, cb, runner(h, cb), true); }
        @Override public int setRepeatingBurstRequests(List<CaptureRequest> l, Executor e, CaptureCallback cb) { return add(l, cb, e, true); }
        private int add(List<CaptureRequest> l, CaptureCallback cb, Executor e, boolean repeat) {
            if (l == null || l.isEmpty()) throw new IllegalArgumentException("Requests must have at least one element");
            Job old = null, j;
            boolean wasIdle;
            synchronized (this) {
                if (closed) throw new IllegalStateException("Session has been closed; further changes are illegal.");
                wasIdle = single.isEmpty() && repeating == null;
                j = new Job(new ArrayList<>(l), cb, e, device.sequence());
                if (repeat) { old = repeating; repeating = j; } else single.add(j);
                if (loop == null) {
                    loop = new Thread(this::loop, "Camera2");
                    loop.setDaemon(true);
                    loop.start();
                }
                notifyAll();
            }
            if (old != null) finish(old);
            if (wasIdle) run.execute(() -> state.onActive(this));
            return j.sequence;
        }
        @Override public void stopRepeating() {
            Job old;
            synchronized (this) {
                if (closed) throw new IllegalStateException("Session has been closed; further changes are illegal.");
                old = repeating;
                repeating = null;
            }
            if (old != null) finish(old);
            idle();
        }
        @Override public void abortCaptures() {
            List<Job> l;
            synchronized (this) {
                if (closed) throw new IllegalStateException("Session has been closed; further changes are illegal.");
                l = new ArrayList<>(single);
                single.clear();
                if (repeating != null) l.add(repeating);
                repeating = null;
            }
            for (Job j : l) finish(j);
            idle();
        }
        private void idle() {
            boolean idle;
            synchronized (this) { idle = !closed && single.isEmpty() && repeating == null; }
            if (idle) run.execute(() -> state.onReady(this));
        }
        private void finish(Job j) {
            CaptureCallback cb = j.cb;
            if (cb == null) return;
            long last = j.last;
            if (last >= 0) j.run.execute(() -> cb.onCaptureSequenceCompleted(this, j.sequence, last));
            else j.run.execute(() -> cb.onCaptureSequenceAborted(this, j.sequence));
        }
        @Override public void close() {
            List<Job> l;
            Thread t;
            synchronized (this) {
                if (closed) return;
                closed = true;
                l = new ArrayList<>(single);
                single.clear();
                if (repeating != null) l.add(repeating);
                repeating = null;
                t = loop;
                notifyAll();
            }
            for (Job j : l) finish(j);
            if (t != null && t != Thread.currentThread()) try { t.join(2000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            run.execute(() -> state.onClosed(this));
        }

        /** Takes pictures while there are requests. */
        private void loop() {
            long cam = 0;
            try {
                while (true) {
                    Job j;
                    CaptureRequest r;
                    boolean done;
                    synchronized (this) {
                        while (!closed && single.isEmpty() && repeating == null) wait();
                        if (closed) return;
                        if (!single.isEmpty()) {
                            j = single.peekFirst();
                            r = j.requests.get(j.next++);
                            done = j.next == j.requests.size();
                            if (done) single.pollFirst();
                        } else {
                            j = repeating;
                            r = j.requests.get(j.next++ % j.requests.size());
                            done = false;
                        }
                    }
                    List<Surface> targets = new ArrayList<>();
                    int w = 0, h = 0;
                    for (Surface s : r.targets) {
                        Gl.Sink k = s.hostSink();
                        if (k == null) continue;
                        targets.add(s);
                        int sw = k.width(), sh = k.height();
                        if ((long) sw * sh > (long) w * h) { w = sw; h = sh; }
                    }
                    if (w <= 0 || h <= 0) { w = 1280; h = 720; }
                    w = Math.max(2, w & ~1);
                    h = Math.max(2, h & ~1);
                    if (cam == 0 && (cam = Native.cameraOpen(Math.max(w, h), Math.min(w, h))) == 0) { device.failed(); return; }
                    long f = Native.cameraRead(cam, w, h);
                    if (f == 0) { device.failed(); return; }
                    long time = System.nanoTime(), frame = device.frame();
                    if (frame == 0) android.util.Log.i("droine", "camera2: first picture, " + w + "x" + h + " to " + targets.size() + " outputs");
                    CaptureCallback cb = j.cb;
                    Job job = j;
                    if (cb != null) job.run.execute(() -> cb.onCaptureStarted(this, r, time, frame));
                    try { deliver(f, w, h, time, r, targets); } finally { Native.videoFree(f); }
                    job.last = frame;
                    if (cb != null) {
                        TotalCaptureResult res = result(r, time, frame, job.sequence);
                        job.run.execute(() -> cb.onCaptureCompleted(this, r, res));
                    }
                    if (done) { finish(job); idle(); }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                if (cam != 0) Native.cameraClose(cam);
            }
        }
        private void deliver(long f, int w, int h, long time, CaptureRequest r, List<Surface> targets) {
            boolean back = BACK.equals(device.id);
            int[] argb = null;
            byte[] yuv = null;
            for (Surface s : targets) {
                Gl.Sink k = s.hostSink();
                if (k == null) continue;
                int sw = k.width() > 0 ? Math.max(2, k.width() & ~1) : w, sh = k.height() > 0 ? Math.max(2, k.height() & ~1) : h;
                int format = k instanceof ImageReader.HostSink in ? in.format() : -1;
                if (format == YUV_420_888 || format == PRIVATE || format == NV21) {
                    if (yuv == null) { yuv = Native.videoBytes(f); if (back) turn(yuv, w, h); }
                    ((ImageReader.HostSink) k).hostYuv(scale(yuv, w, h, sw, sh), sw, sh, time);
                    continue;
                }
                if (argb == null) { argb = Native.videoPixels(f); if (back) turn(argb); }
                int[] px = scale(argb, w, h, sw, sh);
                if (format == JPEG) ((ImageReader.HostSink) k).hostJpeg(jpeg(px, sw, sh, r), time);
                else k.frame(px, sw, sh, time);
            }
        }
        private TotalCaptureResult result(CaptureRequest r, long time, long frame, int sequence) {
            Map<String, Object> v = new HashMap<>(r.values);
            Integer afMode = r.get(CaptureRequest.CONTROL_AF_MODE), trigger = r.get(CaptureRequest.CONTROL_AF_TRIGGER);
            int af = afMode == null ? CameraMetadata.CONTROL_AF_MODE_OFF : afMode;
            boolean locked;
            synchronized (this) {
                if (trigger != null && trigger == CameraMetadata.CONTROL_AF_TRIGGER_START) focused = true;
                if (trigger != null && trigger == CameraMetadata.CONTROL_AF_TRIGGER_CANCEL) focused = false;
                locked = focused;
            }
            int afState = af == CameraMetadata.CONTROL_AF_MODE_OFF || af == CameraMetadata.CONTROL_AF_MODE_EDOF ? CameraMetadata.CONTROL_AF_STATE_INACTIVE
                    : locked ? CameraMetadata.CONTROL_AF_STATE_FOCUSED_LOCKED : CameraMetadata.CONTROL_AF_STATE_PASSIVE_FOCUSED;
            boolean aeLock = Boolean.TRUE.equals(r.get(CaptureRequest.CONTROL_AE_LOCK)), awbLock = Boolean.TRUE.equals(r.get(CaptureRequest.CONTROL_AWB_LOCK));
            v.put(CaptureResult.SENSOR_TIMESTAMP.getName(), time);
            v.put(CaptureResult.SENSOR_EXPOSURE_TIME.getName(), 33_333_333L);
            v.put(CaptureResult.SENSOR_FRAME_DURATION.getName(), 33_333_333L);
            v.put(CaptureResult.SENSOR_SENSITIVITY.getName(), 100);
            v.put(CaptureResult.CONTROL_AE_STATE.getName(), aeLock ? CameraMetadata.CONTROL_AE_STATE_LOCKED : CameraMetadata.CONTROL_AE_STATE_CONVERGED);
            v.put(CaptureResult.CONTROL_AF_STATE.getName(), afState);
            v.put(CaptureResult.CONTROL_AWB_STATE.getName(), awbLock ? CameraMetadata.CONTROL_AWB_STATE_LOCKED : CameraMetadata.CONTROL_AWB_STATE_CONVERGED);
            v.put(CaptureResult.FLASH_STATE.getName(), CameraMetadata.FLASH_STATE_UNAVAILABLE);
            v.put(CaptureResult.LENS_STATE.getName(), CameraMetadata.LENS_STATE_STATIONARY);
            v.put(CaptureResult.REQUEST_PIPELINE_DEPTH.getName(), (byte) 1);
            return new TotalCaptureResult(r, v, frame, sequence);
        }
    }

    /** Turned half round: what the back camera sees. */
    private static void turn(int[] p) {
        for (int i = 0, j = p.length - 1; i < j; i++, j--) { int t = p[i]; p[i] = p[j]; p[j] = t; }
    }
    private static void turn(byte[] d, int w, int h) {
        int n = w * h;
        for (int i = 0, j = n - 1; i < j; i++, j--) { byte t = d[i]; d[i] = d[j]; d[j] = t; }
        for (int i = n, j = d.length - 2; i < j; i += 2, j -= 2) {
            byte u = d[i], v = d[i + 1];
            d[i] = d[j]; d[i + 1] = d[j + 1];
            d[j] = u; d[j + 1] = v;
        }
    }
    /** Nearest-pixel scaling; a copy even at the same size, since each output keeps its own. */
    static int[] scale(int[] p, int w, int h, int sw, int sh) {
        if (sw == w && sh == h) return p.clone();
        int[] o = new int[sw * sh];
        for (int y = 0; y < sh; y++) { int r = y * h / sh * w; for (int x = 0; x < sw; x++) o[y * sw + x] = p[r + x * w / sw]; }
        return o;
    }
    static byte[] scale(byte[] d, int w, int h, int sw, int sh) {
        if (sw == w && sh == h) return d.clone();
        byte[] o = new byte[sw * sh * 3 / 2];
        for (int y = 0; y < sh; y++) { int r = y * h / sh * w; for (int x = 0; x < sw; x++) o[y * sw + x] = d[r + x * w / sw]; }
        int n = w * h, sn = sw * sh;
        for (int y = 0; y < sh / 2; y++) {
            int r = n + y * h / sh * w;
            for (int x = 0; x < sw / 2; x++) {
                int at = r + x * w / sw * 2;
                o[sn + y * sw + x * 2] = d[at];
                o[sn + y * sw + x * 2 + 1] = d[at + 1];
            }
        }
        return o;
    }
    /** A JPEG turned as the request says. */
    private static byte[] jpeg(int[] px, int w, int h, CaptureRequest r) {
        Integer o = r.get(CaptureRequest.JPEG_ORIENTATION);
        Byte q = r.get(CaptureRequest.JPEG_QUALITY);
        int deg = o == null ? 0 : ((o % 360) + 360) % 360 / 90 * 90;
        int[] t = px;
        int tw = w, th = h;
        if (deg != 0) {
            t = new int[px.length];
            if (deg != 180) { tw = h; th = w; }
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int v = px[y * w + x];
                switch (deg) {
                    case 90 -> t[x * h + h - 1 - y] = v;
                    case 180 -> t[(h - 1 - y) * w + w - 1 - x] = v;
                    default -> t[(w - 1 - x) * h + y] = v;
                }
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Bitmap.createBitmap(t, tw, th, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, q == null ? 95 : q & 255, out);
        return out.toByteArray();
    }
}
