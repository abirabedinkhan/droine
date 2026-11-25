package android.hardware;

import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceHolder;
import dev.droine.host.Gl;
import dev.droine.host.Native;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The computer's camera as the front camera of a phone that is held upright. */
public class Camera {
    public static final String ACTION_NEW_PICTURE = "android.hardware.action.NEW_PICTURE", ACTION_NEW_VIDEO = "android.hardware.action.NEW_VIDEO";
    public static final int CAMERA_ERROR_UNKNOWN = 1, CAMERA_ERROR_EVICTED = 2, CAMERA_ERROR_DISABLED = 3, CAMERA_ERROR_SERVER_DIED = 100;
    public interface PreviewCallback { void onPreviewFrame(byte[] data, Camera c); }
    public interface AutoFocusCallback { void onAutoFocus(boolean ok, Camera c); }
    public interface AutoFocusMoveCallback { void onAutoFocusMoving(boolean start, Camera c); }
    public interface ShutterCallback { void onShutter(); }
    public interface PictureCallback { void onPictureTaken(byte[] data, Camera c); }
    public interface ErrorCallback { void onError(int e, Camera c); }
    public interface OnZoomChangeListener { void onZoomChange(int v, boolean stopped, Camera c); }
    public interface FaceDetectionListener { void onFaceDetection(Face[] f, Camera c); }
    public static class Face { public Rect rect; public int score, id = -1; public Point leftEye, rightEye, mouth; }
    public static class CameraInfo {
        public static final int CAMERA_FACING_BACK = 0, CAMERA_FACING_FRONT = 1;
        public int facing, orientation;
        public boolean canDisableShutterSound;
    }
    public static class Area {
        public Rect rect;
        public int weight;
        public Area(Rect r, int w) { rect = r; weight = w; }
        public boolean equals(Object o) { return o instanceof Area a && weight == a.weight && java.util.Objects.equals(rect, a.rect); }
        public int hashCode() { return weight; }
    }
    public class Size {
        public int width, height;
        public Size(int w, int h) { width = w; height = h; }
        public boolean equals(Object o) { return o instanceof Size s && s.width == width && s.height == height; }
        public int hashCode() { return width * 32713 + height; }
    }
    private static Camera held;
    private final Handler on = new Handler(Looper.myLooper() != null ? Looper.myLooper() : Looper.getMainLooper());
    private Parameters params = new Parameters();
    private Gl.Sink sink;
    private int turn;
    private boolean released, oneShot, buffered;
    private volatile Thread run;
    private PreviewCallback preview;
    private ErrorCallback errors;
    private final ArrayDeque<byte[]> buffers = new ArrayDeque<>();
    private Runnable shot;
    private int[] shotPx;
    private Camera() {}

    public static int getNumberOfCameras() { return Native.cameraCount(); }
    public static void getCameraInfo(int id, CameraInfo i) {
        if (id < 0 || id >= getNumberOfCameras()) throw new RuntimeException("Unknown camera ID");
        i.facing = CameraInfo.CAMERA_FACING_FRONT;
        i.orientation = 270;
        i.canDisableShutterSound = true;
    }
    /** There is none on the back; apps rarely expect that. */
    public static Camera open() { return getNumberOfCameras() > 0 ? open(0) : null; }
    public static Camera open(int id) {
        if (id < 0 || id >= getNumberOfCameras()) throw new RuntimeException("Unknown camera ID");
        if (android.app.Permissions.check("android.permission.CAMERA") != PackageManager.PERMISSION_GRANTED) throw new RuntimeException("Fail to connect to camera service");
        synchronized (Camera.class) {
            if (held != null) throw new RuntimeException("Fail to connect to camera service");
            return held = new Camera();
        }
    }
    public final void release() {
        stopPreview();
        released = true;
        synchronized (this) { preview = null; sink = null; buffers.clear(); }
        synchronized (Camera.class) { if (held == this) held = null; }
    }
    private void check() { if (released) throw new RuntimeException("Camera is being used after Camera.release() was called"); }
    public final void lock() { check(); }
    public final void unlock() { check(); }
    public final void reconnect() throws IOException { check(); }
    public final void setPreviewDisplay(SurfaceHolder h) throws IOException { Surface s = h == null ? null : h.getSurface(); setPreviewSurface(s); }
    public final void setPreviewSurface(Surface s) throws IOException { check(); synchronized (this) { sink = s == null ? null : s.hostSink(); } }
    public final void setPreviewTexture(SurfaceTexture t) throws IOException { check(); synchronized (this) { sink = t == null ? null : t.hostSink(); } }
    public final synchronized void startPreview() {
        check();
        if (run != null) return;
        Size z = params.getPreviewSize();
        int w = z.width, h = z.height;
        // The sensor's width is the height of an upright picture.
        long cam = Native.cameraOpen(Math.max(w, h), Math.min(w, h));
        if (cam == 0) throw new RuntimeException("startPreview failed");
        run = new Thread(() -> loop(cam, w, h), "Camera");
        run.setDaemon(true);
        run.start();
    }
    public final void stopPreview() {
        Thread t;
        synchronized (this) { t = run; run = null; shot = null; }
        if (t == null || t == Thread.currentThread()) return;
        try { t.join(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
    private void loop(long cam, int w, int h) {
        try {
            while (run == Thread.currentThread()) {
                long f = Native.cameraRead(cam, w, h);
                if (f == 0) {
                    ErrorCallback e = errors;
                    if (run == Thread.currentThread() && e != null) on.post(() -> e.onError(CAMERA_ERROR_SERVER_DIED, this));
                    return;
                }
                try { deliver(f, w, h); } finally { Native.videoFree(f); }
            }
        } finally { Native.cameraClose(cam); }
    }
    private void deliver(long f, int w, int h) {
        Gl.Sink s;
        PreviewCallback p;
        byte[] into = null;
        Runnable pic;
        synchronized (this) {
            if (run != Thread.currentThread()) return;
            s = sink;
            p = preview;
            pic = shot;
            shot = null;
            if (p != null && buffered) {
                into = buffers.poll();
                if (into == null) p = null;
            }
            if (p != null && oneShot) preview = null;
        }
        if (p != null) {
            byte[] d = Native.videoBytes(f);
            boolean planar = params.getPreviewFormat() == ImageFormat.YV12;
            byte[] o = into != null && into.length >= d.length ? into : new byte[d.length];
            int n = w * h, q = n / 4;
            System.arraycopy(d, 0, o, 0, n);
            for (int i = 0; i < q; i++) {
                byte u = d[n + 2 * i], v = d[n + 2 * i + 1];
                o[planar ? n + i : n + 2 * i] = v;
                o[planar ? n + q + i : n + 2 * i + 1] = u;
            }
            PreviewCallback to = p;
            on.post(() -> { if (!released) to.onPreviewFrame(o, this); });
        }
        if (s != null || pic != null) {
            int[] px = Native.videoPixels(f);
            if (pic != null) {
                shotPx = px;
                // Taking a picture ends the preview.
                synchronized (this) { if (run == Thread.currentThread()) run = null; }
                pic.run();
            }
            if (s != null) {
                int t = turn;
                int[] m = turned(px, w, h, t, true);
                s.frame(m, t % 180 == 0 ? w : h, t % 180 == 0 ? h : w, System.nanoTime());
            }
        }
    }
    /** A picture turned clockwise, mirrored before that if wanted. */
    private static int[] turned(int[] p, int w, int h, int deg, boolean mirror) {
        int[] o = new int[p.length];
        int i = 0;
        for (int y = 0; y < h; y++) for (int k = 0; k < w; k++) {
            int v = p[i++], x = mirror ? w - 1 - k : k;
            switch (deg) {
                case 90 -> o[x * h + h - 1 - y] = v;
                case 180 -> o[(h - 1 - y) * w + w - 1 - x] = v;
                case 270 -> o[(w - 1 - x) * h + y] = v;
                default -> o[y * w + x] = v;
            }
        }
        return o;
    }
    private synchronized void callback(PreviewCallback c, boolean once, boolean buf) { preview = c; oneShot = once; buffered = buf; }
    public final void setPreviewCallback(PreviewCallback c) { check(); callback(c, false, false); }
    public final void setOneShotPreviewCallback(PreviewCallback c) { check(); callback(c, true, false); }
    public final void setPreviewCallbackWithBuffer(PreviewCallback c) { check(); callback(c, false, true); }
    public final synchronized void addCallbackBuffer(byte[] b) { buffers.add(b); }
    public final void autoFocus(AutoFocusCallback c) { check(); if (c != null) on.post(() -> { if (!released) c.onAutoFocus(true, this); }); }
    public final void cancelAutoFocus() {}
    public void setAutoFocusMoveCallback(AutoFocusMoveCallback c) {}
    public final void takePicture(ShutterCallback s, PictureCallback raw, PictureCallback jpeg) { takePicture(s, raw, null, jpeg); }
    public final void takePicture(ShutterCallback s, PictureCallback raw, PictureCallback post, PictureCallback jpeg) {
        check();
        synchronized (this) {
            if (run == null) throw new RuntimeException("takePicture failed");
            Size z = params.getPreviewSize();
            int w = z.width, h = z.height, deg = params.rotation;
            shot = () -> {
                int[] px = turned(shotPx, w, h, deg, false);
                Bitmap b = Bitmap.createBitmap(px, deg % 180 == 0 ? w : h, deg % 180 == 0 ? h : w, Bitmap.Config.ARGB_8888);
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.JPEG, params.getJpegQuality(), o);
                on.post(() -> {
                    if (s != null) s.onShutter();
                    if (raw != null) raw.onPictureTaken(null, this);
                    if (post != null) post.onPictureTaken(null, this);
                    if (jpeg != null) jpeg.onPictureTaken(o.toByteArray(), this);
                });
            };
        }
    }
    public final void startSmoothZoom(int v) {}
    public final void stopSmoothZoom() {}
    public final void setDisplayOrientation(int d) {
        if (d != 0 && d != 90 && d != 180 && d != 270) throw new RuntimeException("set display orientation failed");
        turn = d;
    }
    public final boolean enableShutterSound(boolean b) { return true; }
    public final void setZoomChangeListener(OnZoomChangeListener l) {}
    public final void setFaceDetectionListener(FaceDetectionListener l) {}
    public final void startFaceDetection() { throw new IllegalArgumentException("invalid face detection type"); }
    public final void stopFaceDetection() {}
    public final void setErrorCallback(ErrorCallback c) { errors = c; }
    public void setParameters(Parameters p) {
        check();
        Size z = p.getPreviewSize();
        if (!p.getSupportedPreviewSizes().contains(z)) throw new RuntimeException("setParameters failed");
        Parameters c = new Parameters();
        c.copyFrom(p);
        params = c;
    }
    public Parameters getParameters() { check(); Parameters p = new Parameters(); p.copyFrom(params); return p; }

    public class Parameters {
        public static final String WHITE_BALANCE_AUTO = "auto", EFFECT_NONE = "none", ANTIBANDING_AUTO = "auto", ANTIBANDING_50HZ = "50hz", ANTIBANDING_60HZ = "60hz", ANTIBANDING_OFF = "off";
        public static final String FLASH_MODE_OFF = "off", FLASH_MODE_AUTO = "auto", FLASH_MODE_ON = "on", FLASH_MODE_RED_EYE = "red-eye", FLASH_MODE_TORCH = "torch", SCENE_MODE_AUTO = "auto";
        public static final String FOCUS_MODE_AUTO = "auto", FOCUS_MODE_INFINITY = "infinity", FOCUS_MODE_MACRO = "macro", FOCUS_MODE_FIXED = "fixed", FOCUS_MODE_EDOF = "edof", FOCUS_MODE_CONTINUOUS_VIDEO = "continuous-video", FOCUS_MODE_CONTINUOUS_PICTURE = "continuous-picture";
        public static final int FOCUS_DISTANCE_NEAR_INDEX = 0, FOCUS_DISTANCE_OPTIMAL_INDEX = 1, FOCUS_DISTANCE_FAR_INDEX = 2, PREVIEW_FPS_MIN_INDEX = 0, PREVIEW_FPS_MAX_INDEX = 1;
        private static final int[][] SIZES = {{1280, 720}, {960, 720}, {640, 480}, {640, 360}, {352, 288}, {320, 240}, {176, 144}};
        private final Map<String, String> m = new LinkedHashMap<>();
        private int rotation;
        Parameters() {
            StringBuilder sizes = new StringBuilder();
            for (int[] s : SIZES) sizes.append(sizes.isEmpty() ? "" : ",").append(s[0]).append('x').append(s[1]);
            for (String k : new String[] {"preview-size-values", "picture-size-values", "video-size-values"}) m.put(k, sizes.toString());
            String[] kv = {"preview-size", "640x480", "picture-size", "640x480", "preferred-preview-size-for-video", "640x480", "preview-format", "yuv420sp", "preview-format-values", "yuv420sp,yuv420p", "picture-format", "jpeg", "picture-format-values", "jpeg", "preview-frame-rate", "30", "preview-frame-rate-values", "30", "preview-fps-range", "15000,30000", "preview-fps-range-values", "(15000,30000),(30000,30000)",
                "jpeg-quality", "90", "jpeg-thumbnail-quality", "90", "jpeg-thumbnail-width", "0", "jpeg-thumbnail-height", "0", "jpeg-thumbnail-size-values", "0x0", "focus-mode", "fixed", "focus-mode-values", "fixed", "whitebalance", "auto", "whitebalance-values", "auto", "antibanding", "auto", "antibanding-values", "auto", "effect", "none", "effect-values", "none",
                "zoom", "0", "max-zoom", "0", "zoom-supported", "false", "smooth-zoom-supported", "false", "exposure-compensation", "0", "max-exposure-compensation", "0", "min-exposure-compensation", "0", "exposure-compensation-step", "0", "focal-length", "3.5", "horizontal-view-angle", "60", "vertical-view-angle", "45", "max-num-focus-areas", "0", "max-num-metering-areas", "0", "video-snapshot-supported", "false"};
            for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        }
        public void copyFrom(Parameters p) { if (p == null) throw new NullPointerException("other must not be null"); Map<String, String> c = new LinkedHashMap<>(p.m); m.clear(); m.putAll(c); rotation = p.rotation; }
        public boolean same(Parameters p) { return this == p || p != null && m.equals(p.m); }
        public String flatten() { StringBuilder b = new StringBuilder(); m.forEach((k, v) -> b.append(b.isEmpty() ? "" : ";").append(k).append('=').append(v)); return b.toString(); }
        public void unflatten(String s) { m.clear(); for (String e : s.split(";")) { int i = e.indexOf('='); if (i > 0) m.put(e.substring(0, i), e.substring(i + 1)); } }
        public void remove(String k) { m.remove(k); }
        public void set(String k, String v) { if (k.matches(".*[=;\0].*") || v.matches(".*[=;\0].*")) return; m.put(k, v); }
        public void set(String k, int v) { m.put(k, "" + v); }
        public String get(String k) { return m.get(k); }
        public int getInt(String k) { return Integer.parseInt(m.get(k)); }
        private int num(String k, int d) { try { return Integer.parseInt(m.get(k)); } catch (NumberFormatException e) { return d; } }
        private float real(String k) { try { return Float.parseFloat(String.valueOf(m.get(k))); } catch (NumberFormatException e) { return 0; } }
        private Size size(String v) { if (v == null) return null; int i = v.indexOf('x'); return i < 0 ? null : new Size(Integer.parseInt(v.substring(0, i)), Integer.parseInt(v.substring(i + 1))); }
        private List<Size> sizes(String k) { if (m.get(k) == null) return null; List<Size> l = new ArrayList<>(); for (String s : m.get(k).split(",")) l.add(size(s)); return l; }
        private List<String> words(String k) { return m.get(k) == null ? null : new ArrayList<>(List.of(m.get(k).split(","))); }
        public void setPreviewSize(int w, int h) { m.put("preview-size", w + "x" + h); }
        public Size getPreviewSize() { return size(m.get("preview-size")); }
        public List<Size> getSupportedPreviewSizes() { return sizes("preview-size-values"); }
        public List<Size> getSupportedVideoSizes() { return sizes("video-size-values"); }
        public Size getPreferredPreviewSizeForVideo() { return size(m.get("preferred-preview-size-for-video")); }
        public void setPictureSize(int w, int h) { m.put("picture-size", w + "x" + h); }
        public Size getPictureSize() { return size(m.get("picture-size")); }
        public List<Size> getSupportedPictureSizes() { return sizes("picture-size-values"); }
        public void setJpegThumbnailSize(int w, int h) { set("jpeg-thumbnail-width", w); set("jpeg-thumbnail-height", h); }
        public Size getJpegThumbnailSize() { return new Size(num("jpeg-thumbnail-width", 0), num("jpeg-thumbnail-height", 0)); }
        public List<Size> getSupportedJpegThumbnailSizes() { return sizes("jpeg-thumbnail-size-values"); }
        public void setJpegThumbnailQuality(int q) { set("jpeg-thumbnail-quality", q); }
        public int getJpegThumbnailQuality() { return num("jpeg-thumbnail-quality", 90); }
        public void setJpegQuality(int q) { set("jpeg-quality", q); }
        public int getJpegQuality() { return num("jpeg-quality", 90); }
        public void setPreviewFrameRate(int f) { set("preview-frame-rate", f); }
        public int getPreviewFrameRate() { return num("preview-frame-rate", 30); }
        public List<Integer> getSupportedPreviewFrameRates() { return new ArrayList<>(List.of(30)); }
        public void setPreviewFpsRange(int a, int b) { m.put("preview-fps-range", a + "," + b); }
        public void getPreviewFpsRange(int[] r) {
            if (r == null || r.length != 2) throw new IllegalArgumentException("range must be an array with two elements.");
            String[] v = m.get("preview-fps-range").split(",");
            r[0] = Integer.parseInt(v[0]);
            r[1] = Integer.parseInt(v[1]);
        }
        public List<int[]> getSupportedPreviewFpsRange() { return new ArrayList<>(List.of(new int[] {15000, 30000}, new int[] {30000, 30000})); }
        public void setPreviewFormat(int f) {
            if (f != ImageFormat.NV21 && f != ImageFormat.YV12) throw new IllegalArgumentException("Invalid pixel_format=" + f);
            m.put("preview-format", f == ImageFormat.NV21 ? "yuv420sp" : "yuv420p");
        }
        public int getPreviewFormat() { return "yuv420p".equals(m.get("preview-format")) ? ImageFormat.YV12 : ImageFormat.NV21; }
        public List<Integer> getSupportedPreviewFormats() { return new ArrayList<>(List.of(ImageFormat.NV21, ImageFormat.YV12)); }
        public void setPictureFormat(int f) { if (f != ImageFormat.JPEG) throw new IllegalArgumentException("Invalid pixel_format=" + f); }
        public int getPictureFormat() { return ImageFormat.JPEG; }
        public List<Integer> getSupportedPictureFormats() { return new ArrayList<>(List.of(ImageFormat.JPEG)); }
        public void setRotation(int r) { if (r != 0 && r != 90 && r != 180 && r != 270) throw new IllegalArgumentException("Invalid rotation=" + r); rotation = r; set("rotation", r); }
        public String getWhiteBalance() { return get("whitebalance"); }
        public void setWhiteBalance(String v) { m.put("whitebalance", v); }
        public List<String> getSupportedWhiteBalance() { return words("whitebalance-values"); }
        public String getColorEffect() { return get("effect"); }
        public void setColorEffect(String v) { m.put("effect", v); }
        public List<String> getSupportedColorEffects() { return words("effect-values"); }
        public String getAntibanding() { return get("antibanding"); }
        public void setAntibanding(String v) { m.put("antibanding", v); }
        public List<String> getSupportedAntibanding() { return words("antibanding-values"); }
        public String getSceneMode() { return get("scene-mode"); }
        public void setSceneMode(String v) { m.put("scene-mode", v); }
        public List<String> getSupportedSceneModes() { return words("scene-mode-values"); }
        public String getFlashMode() { return get("flash-mode"); }
        public void setFlashMode(String v) { m.put("flash-mode", v); }
        public List<String> getSupportedFlashModes() { return words("flash-mode-values"); }
        public String getFocusMode() { return get("focus-mode"); }
        public void setFocusMode(String v) { m.put("focus-mode", v); }
        public List<String> getSupportedFocusModes() { return words("focus-mode-values"); }
        public float getFocalLength() { return real("focal-length"); }
        public float getHorizontalViewAngle() { return real("horizontal-view-angle"); }
        public float getVerticalViewAngle() { return real("vertical-view-angle"); }
        public int getExposureCompensation() { return num("exposure-compensation", 0); }
        public void setExposureCompensation(int v) { set("exposure-compensation", v); }
        public int getMaxExposureCompensation() { return 0; }
        public int getMinExposureCompensation() { return 0; }
        public float getExposureCompensationStep() { return 0; }
        public void setAutoExposureLock(boolean b) {}
        public boolean getAutoExposureLock() { return false; }
        public boolean isAutoExposureLockSupported() { return false; }
        public void setAutoWhiteBalanceLock(boolean b) {}
        public boolean getAutoWhiteBalanceLock() { return false; }
        public boolean isAutoWhiteBalanceLockSupported() { return false; }
        public int getZoom() { return 0; }
        public void setZoom(int z) {}
        public boolean isZoomSupported() { return false; }
        public int getMaxZoom() { return 0; }
        public List<Integer> getZoomRatios() { return null; }
        public boolean isSmoothZoomSupported() { return false; }
        public void getFocusDistances(float[] d) { if (d == null || d.length != 3) throw new IllegalArgumentException("output must be a float array with three elements."); d[0] = 0.5f; d[1] = 1; d[2] = Float.POSITIVE_INFINITY; }
        public int getMaxNumFocusAreas() { return 0; }
        public List<Area> getFocusAreas() { return null; }
        public void setFocusAreas(List<Area> l) {}
        public int getMaxNumMeteringAreas() { return 0; }
        public List<Area> getMeteringAreas() { return null; }
        public void setMeteringAreas(List<Area> l) {}
        public int getMaxNumDetectedFaces() { return 0; }
        public void setRecordingHint(boolean b) {}
        public boolean isVideoSnapshotSupported() { return false; }
        public void setVideoStabilization(boolean b) {}
        public boolean getVideoStabilization() { return false; }
        public boolean isVideoStabilizationSupported() { return false; }
        public void setGpsLatitude(double v) {}
        public void setGpsLongitude(double v) {}
        public void setGpsAltitude(double v) {}
        public void setGpsTimestamp(long v) {}
        public void setGpsProcessingMethod(String v) {}
        public void removeGpsData() {}
    }
}
