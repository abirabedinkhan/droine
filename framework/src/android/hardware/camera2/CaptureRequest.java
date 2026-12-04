package android.hardware.camera2;

import android.os.Parcel;
import android.os.Parcelable;
import android.view.Surface;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The settings of one picture and where it goes. */
public final class CaptureRequest extends CameraMetadata<CaptureRequest.Key<?>> implements Parcelable {
    public static final class Key<T> {
        private final String name;
        Key(String name) { this.name = name; }
        public Key(String name, Class<T> type) { this(name); }
        public String getName() { return name; }
        public long getVendorId() { return 0; }
        @Override public boolean equals(Object o) { return o instanceof Key<?> k && k.name.equals(name); }
        @Override public int hashCode() { return name.hashCode(); }
        @Override public String toString() { return "CaptureRequest.Key(" + name + ")"; }
    }
    public static final Key<Integer> COLOR_CORRECTION_MODE = new Key<>("android.colorCorrection.mode");
    public static final Key<android.hardware.camera2.params.ColorSpaceTransform> COLOR_CORRECTION_TRANSFORM = new Key<>("android.colorCorrection.transform");
    public static final Key<android.hardware.camera2.params.RggbChannelVector> COLOR_CORRECTION_GAINS = new Key<>("android.colorCorrection.gains");
    public static final Key<Integer> COLOR_CORRECTION_ABERRATION_MODE = new Key<>("android.colorCorrection.aberrationMode");
    public static final Key<Integer> CONTROL_AE_ANTIBANDING_MODE = new Key<>("android.control.aeAntibandingMode");
    public static final Key<Integer> CONTROL_AE_EXPOSURE_COMPENSATION = new Key<>("android.control.aeExposureCompensation");
    public static final Key<Boolean> CONTROL_AE_LOCK = new Key<>("android.control.aeLock");
    public static final Key<Integer> CONTROL_AE_MODE = new Key<>("android.control.aeMode");
    public static final Key<android.hardware.camera2.params.MeteringRectangle[]> CONTROL_AE_REGIONS = new Key<>("android.control.aeRegions");
    public static final Key<android.util.Range<Integer>> CONTROL_AE_TARGET_FPS_RANGE = new Key<>("android.control.aeTargetFpsRange");
    public static final Key<Integer> CONTROL_AE_PRECAPTURE_TRIGGER = new Key<>("android.control.aePrecaptureTrigger");
    public static final Key<Integer> CONTROL_AF_MODE = new Key<>("android.control.afMode");
    public static final Key<android.hardware.camera2.params.MeteringRectangle[]> CONTROL_AF_REGIONS = new Key<>("android.control.afRegions");
    public static final Key<Integer> CONTROL_AF_TRIGGER = new Key<>("android.control.afTrigger");
    public static final Key<Boolean> CONTROL_AWB_LOCK = new Key<>("android.control.awbLock");
    public static final Key<Integer> CONTROL_AWB_MODE = new Key<>("android.control.awbMode");
    public static final Key<android.hardware.camera2.params.MeteringRectangle[]> CONTROL_AWB_REGIONS = new Key<>("android.control.awbRegions");
    public static final Key<Integer> CONTROL_CAPTURE_INTENT = new Key<>("android.control.captureIntent");
    public static final Key<Integer> CONTROL_EFFECT_MODE = new Key<>("android.control.effectMode");
    public static final Key<Integer> CONTROL_MODE = new Key<>("android.control.mode");
    public static final Key<Integer> CONTROL_SCENE_MODE = new Key<>("android.control.sceneMode");
    public static final Key<Integer> CONTROL_VIDEO_STABILIZATION_MODE = new Key<>("android.control.videoStabilizationMode");
    public static final Key<Integer> CONTROL_POST_RAW_SENSITIVITY_BOOST = new Key<>("android.control.postRawSensitivityBoost");
    public static final Key<Boolean> CONTROL_ENABLE_ZSL = new Key<>("android.control.enableZsl");
    public static final Key<Integer> CONTROL_EXTENDED_SCENE_MODE = new Key<>("android.control.extendedSceneMode");
    public static final Key<Float> CONTROL_ZOOM_RATIO = new Key<>("android.control.zoomRatio");
    public static final Key<Boolean> CONTROL_AF_REGIONS_SET = new Key<>("android.control.afRegionsSet");
    public static final Key<Boolean> CONTROL_AE_REGIONS_SET = new Key<>("android.control.aeRegionsSet");
    public static final Key<Boolean> CONTROL_AWB_REGIONS_SET = new Key<>("android.control.awbRegionsSet");
    public static final Key<Integer> CONTROL_SETTINGS_OVERRIDE = new Key<>("android.control.settingsOverride");
    public static final Key<Integer> CONTROL_AUTOFRAMING = new Key<>("android.control.autoframing");
    public static final Key<Integer> EDGE_MODE = new Key<>("android.edge.mode");
    public static final Key<Integer> FLASH_MODE = new Key<>("android.flash.mode");
    public static final Key<Integer> HOT_PIXEL_MODE = new Key<>("android.hotPixel.mode");
    public static final Key<android.location.Location> JPEG_GPS_LOCATION = new Key<>("android.jpeg.gpsLocation");
    public static final Key<double[]> JPEG_GPS_COORDINATES = new Key<>("android.jpeg.gpsCoordinates");
    public static final Key<String> JPEG_GPS_PROCESSING_METHOD = new Key<>("android.jpeg.gpsProcessingMethod");
    public static final Key<Long> JPEG_GPS_TIMESTAMP = new Key<>("android.jpeg.gpsTimestamp");
    public static final Key<Integer> JPEG_ORIENTATION = new Key<>("android.jpeg.orientation");
    public static final Key<Byte> JPEG_QUALITY = new Key<>("android.jpeg.quality");
    public static final Key<Byte> JPEG_THUMBNAIL_QUALITY = new Key<>("android.jpeg.thumbnailQuality");
    public static final Key<android.util.Size> JPEG_THUMBNAIL_SIZE = new Key<>("android.jpeg.thumbnailSize");
    public static final Key<Float> LENS_APERTURE = new Key<>("android.lens.aperture");
    public static final Key<Float> LENS_FILTER_DENSITY = new Key<>("android.lens.filterDensity");
    public static final Key<Float> LENS_FOCAL_LENGTH = new Key<>("android.lens.focalLength");
    public static final Key<Float> LENS_FOCUS_DISTANCE = new Key<>("android.lens.focusDistance");
    public static final Key<Integer> LENS_OPTICAL_STABILIZATION_MODE = new Key<>("android.lens.opticalStabilizationMode");
    public static final Key<Integer> NOISE_REDUCTION_MODE = new Key<>("android.noiseReduction.mode");
    public static final Key<Integer> REQUEST_ID = new Key<>("android.request.id");
    public static final Key<android.graphics.Rect> SCALER_CROP_REGION = new Key<>("android.scaler.cropRegion");
    public static final Key<Integer> SCALER_ROTATE_AND_CROP = new Key<>("android.scaler.rotateAndCrop");
    public static final Key<Boolean> SCALER_CROP_REGION_SET = new Key<>("android.scaler.cropRegionSet");
    public static final Key<Long> SENSOR_EXPOSURE_TIME = new Key<>("android.sensor.exposureTime");
    public static final Key<Long> SENSOR_FRAME_DURATION = new Key<>("android.sensor.frameDuration");
    public static final Key<Integer> SENSOR_SENSITIVITY = new Key<>("android.sensor.sensitivity");
    public static final Key<int[]> SENSOR_TEST_PATTERN_DATA = new Key<>("android.sensor.testPatternData");
    public static final Key<Integer> SENSOR_TEST_PATTERN_MODE = new Key<>("android.sensor.testPatternMode");
    public static final Key<Integer> SENSOR_PIXEL_MODE = new Key<>("android.sensor.pixelMode");
    public static final Key<Integer> SHADING_MODE = new Key<>("android.shading.mode");
    public static final Key<Integer> STATISTICS_FACE_DETECT_MODE = new Key<>("android.statistics.faceDetectMode");
    public static final Key<Boolean> STATISTICS_HOT_PIXEL_MAP_MODE = new Key<>("android.statistics.hotPixelMapMode");
    public static final Key<Integer> STATISTICS_LENS_SHADING_MAP_MODE = new Key<>("android.statistics.lensShadingMapMode");
    public static final Key<Integer> STATISTICS_OIS_DATA_MODE = new Key<>("android.statistics.oisDataMode");
    public static final Key<float[]> TONEMAP_CURVE_BLUE = new Key<>("android.tonemap.curveBlue");
    public static final Key<float[]> TONEMAP_CURVE_GREEN = new Key<>("android.tonemap.curveGreen");
    public static final Key<float[]> TONEMAP_CURVE_RED = new Key<>("android.tonemap.curveRed");
    public static final Key<android.hardware.camera2.params.TonemapCurve> TONEMAP_CURVE = new Key<>("android.tonemap.curve");
    public static final Key<Integer> TONEMAP_MODE = new Key<>("android.tonemap.mode");
    public static final Key<Float> TONEMAP_GAMMA = new Key<>("android.tonemap.gamma");
    public static final Key<Integer> TONEMAP_PRESET_CURVE = new Key<>("android.tonemap.presetCurve");
    public static final Key<Boolean> LED_TRANSMIT = new Key<>("android.led.transmit");
    public static final Key<Boolean> BLACK_LEVEL_LOCK = new Key<>("android.blackLevel.lock");
    public static final Key<Float> REPROCESS_EFFECTIVE_EXPOSURE_FACTOR = new Key<>("android.reprocess.effectiveExposureFactor");
    public static final Key<Integer> DISTORTION_CORRECTION_MODE = new Key<>("android.distortionCorrection.mode");
    public static final Key<Integer> EXTENSION_STRENGTH = new Key<>("android.extension.strength");
    private static Map<String, Key<?>> REGISTRY;
    static final List<Key<?>> ALL = List.copyOf(new CaptureRequest(0).registry().values());
    final Map<String, Object> values;
    final Set<Surface> targets;
    final Object tag;
    /** The template it was made from. */
    final int template;
    private CaptureRequest(int template) { this(template, new LinkedHashMap<>(), new LinkedHashSet<>(), null); }
    private CaptureRequest(int template, Map<String, Object> v, Set<Surface> t, Object tag) { this.template = template; values = v; targets = t; this.tag = tag; }
    @SuppressWarnings("unchecked")
    public <T> T get(Key<T> k) { return (T) values.get(k.getName()); }
    public Object getTag() { return tag; }
    public boolean isReprocess() { return false; }
    @Override Iterable<String> names() { return values.keySet(); }
    @Override @SuppressWarnings({"unchecked", "rawtypes"}) Map<String, Key<?>> registry() {
        if (REGISTRY == null) REGISTRY = (Map) keysOf(CaptureRequest.class, Key.class, k -> ((Key<?>) k).getName());
        return REGISTRY;
    }
    @Override public boolean equals(Object o) { return o instanceof CaptureRequest r && r.values.equals(values) && r.targets.equals(targets) && java.util.Objects.equals(r.tag, tag); }
    @Override public int hashCode() { return values.hashCode() * 31 + targets.hashCode(); }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) {}
    public static final Parcelable.Creator<CaptureRequest> CREATOR = new Parcelable.Creator<>() {
        public CaptureRequest createFromParcel(Parcel p) { return new CaptureRequest(0); }
        public CaptureRequest[] newArray(int n) { return new CaptureRequest[n]; }
    };

    public static final class Builder {
        private final int template;
        private final Map<String, Object> values = new LinkedHashMap<>();
        private final Set<Surface> targets = new LinkedHashSet<>();
        private Object tag;
        Builder(int template, Map<String, Object> defaults) { this.template = template; values.putAll(defaults); }
        public void addTarget(Surface s) { if (s == null) throw new IllegalArgumentException("Surface must not be null"); targets.add(s); }
        public void removeTarget(Surface s) { targets.remove(s); }
        public <T> void set(Key<T> k, T v) { if (v == null) values.remove(k.getName()); else values.put(k.getName(), v); }
        @SuppressWarnings("unchecked")
        public <T> T get(Key<T> k) { return (T) values.get(k.getName()); }
        public <T> Builder setPhysicalCameraKey(Key<T> k, T v, String id) { set(k, v); return this; }
        public <T> T getPhysicalCameraKey(Key<T> k, String id) { return get(k); }
        public void setTag(Object t) { tag = t; }
        public CaptureRequest build() {
            if (targets.isEmpty()) throw new IllegalStateException("CaptureRequest.Builder has no targets");
            return new CaptureRequest(template, new LinkedHashMap<>(values), new LinkedHashSet<>(targets), tag);
        }
    }
}
