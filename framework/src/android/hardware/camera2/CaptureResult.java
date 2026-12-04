package android.hardware.camera2;

import java.util.Map;

/** What became of a request. */
public class CaptureResult extends CameraMetadata<CaptureResult.Key<?>> {
    public static final class Key<T> {
        private final String name;
        Key(String name) { this.name = name; }
        public Key(String name, Class<T> type) { this(name); }
        public String getName() { return name; }
        public long getVendorId() { return 0; }
        @Override public boolean equals(Object o) { return o instanceof Key<?> k && k.name.equals(name); }
        @Override public int hashCode() { return name.hashCode(); }
        @Override public String toString() { return "CaptureResult.Key(" + name + ")"; }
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
    public static final Key<Integer> CONTROL_AE_STATE = new Key<>("android.control.aeState");
    public static final Key<Integer> CONTROL_AF_MODE = new Key<>("android.control.afMode");
    public static final Key<android.hardware.camera2.params.MeteringRectangle[]> CONTROL_AF_REGIONS = new Key<>("android.control.afRegions");
    public static final Key<Integer> CONTROL_AF_TRIGGER = new Key<>("android.control.afTrigger");
    public static final Key<Integer> CONTROL_AF_STATE = new Key<>("android.control.afState");
    public static final Key<Boolean> CONTROL_AWB_LOCK = new Key<>("android.control.awbLock");
    public static final Key<Integer> CONTROL_AWB_MODE = new Key<>("android.control.awbMode");
    public static final Key<android.hardware.camera2.params.MeteringRectangle[]> CONTROL_AWB_REGIONS = new Key<>("android.control.awbRegions");
    public static final Key<Integer> CONTROL_CAPTURE_INTENT = new Key<>("android.control.captureIntent");
    public static final Key<Integer> CONTROL_AWB_STATE = new Key<>("android.control.awbState");
    public static final Key<Integer> CONTROL_EFFECT_MODE = new Key<>("android.control.effectMode");
    public static final Key<Integer> CONTROL_MODE = new Key<>("android.control.mode");
    public static final Key<Integer> CONTROL_SCENE_MODE = new Key<>("android.control.sceneMode");
    public static final Key<Integer> CONTROL_VIDEO_STABILIZATION_MODE = new Key<>("android.control.videoStabilizationMode");
    public static final Key<Integer> CONTROL_POST_RAW_SENSITIVITY_BOOST = new Key<>("android.control.postRawSensitivityBoost");
    public static final Key<Boolean> CONTROL_ENABLE_ZSL = new Key<>("android.control.enableZsl");
    public static final Key<Integer> CONTROL_AF_SCENE_CHANGE = new Key<>("android.control.afSceneChange");
    public static final Key<Integer> CONTROL_EXTENDED_SCENE_MODE = new Key<>("android.control.extendedSceneMode");
    public static final Key<Float> CONTROL_ZOOM_RATIO = new Key<>("android.control.zoomRatio");
    public static final Key<Integer> CONTROL_SETTINGS_OVERRIDE = new Key<>("android.control.settingsOverride");
    public static final Key<Integer> CONTROL_AUTOFRAMING = new Key<>("android.control.autoframing");
    public static final Key<Integer> CONTROL_AUTOFRAMING_STATE = new Key<>("android.control.autoframingState");
    public static final Key<Integer> EDGE_MODE = new Key<>("android.edge.mode");
    public static final Key<Integer> FLASH_MODE = new Key<>("android.flash.mode");
    public static final Key<Integer> FLASH_STATE = new Key<>("android.flash.state");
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
    public static final Key<android.util.Pair<Float, Float>> LENS_FOCUS_RANGE = new Key<>("android.lens.focusRange");
    public static final Key<Integer> LENS_OPTICAL_STABILIZATION_MODE = new Key<>("android.lens.opticalStabilizationMode");
    public static final Key<Integer> LENS_STATE = new Key<>("android.lens.state");
    public static final Key<float[]> LENS_POSE_ROTATION = new Key<>("android.lens.poseRotation");
    public static final Key<float[]> LENS_POSE_TRANSLATION = new Key<>("android.lens.poseTranslation");
    public static final Key<float[]> LENS_INTRINSIC_CALIBRATION = new Key<>("android.lens.intrinsicCalibration");
    public static final Key<float[]> LENS_RADIAL_DISTORTION = new Key<>("android.lens.radialDistortion");
    public static final Key<float[]> LENS_DISTORTION = new Key<>("android.lens.distortion");
    public static final Key<Integer> NOISE_REDUCTION_MODE = new Key<>("android.noiseReduction.mode");
    public static final Key<Boolean> QUIRKS_PARTIAL_RESULT = new Key<>("android.quirks.partialResult");
    public static final Key<Integer> REQUEST_FRAME_COUNT = new Key<>("android.request.frameCount");
    public static final Key<Integer> REQUEST_ID = new Key<>("android.request.id");
    public static final Key<Byte> REQUEST_PIPELINE_DEPTH = new Key<>("android.request.pipelineDepth");
    public static final Key<android.graphics.Rect> SCALER_CROP_REGION = new Key<>("android.scaler.cropRegion");
    public static final Key<Integer> SCALER_ROTATE_AND_CROP = new Key<>("android.scaler.rotateAndCrop");
    public static final Key<android.graphics.Rect> SCALER_RAW_CROP_REGION = new Key<>("android.scaler.rawCropRegion");
    public static final Key<Long> SENSOR_EXPOSURE_TIME = new Key<>("android.sensor.exposureTime");
    public static final Key<Long> SENSOR_FRAME_DURATION = new Key<>("android.sensor.frameDuration");
    public static final Key<Integer> SENSOR_SENSITIVITY = new Key<>("android.sensor.sensitivity");
    public static final Key<Long> SENSOR_TIMESTAMP = new Key<>("android.sensor.timestamp");
    public static final Key<android.util.Rational[]> SENSOR_NEUTRAL_COLOR_POINT = new Key<>("android.sensor.neutralColorPoint");
    public static final Key<android.util.Pair<Double, Double>[]> SENSOR_NOISE_PROFILE = new Key<>("android.sensor.noiseProfile");
    public static final Key<Float> SENSOR_GREEN_SPLIT = new Key<>("android.sensor.greenSplit");
    public static final Key<int[]> SENSOR_TEST_PATTERN_DATA = new Key<>("android.sensor.testPatternData");
    public static final Key<Integer> SENSOR_TEST_PATTERN_MODE = new Key<>("android.sensor.testPatternMode");
    public static final Key<Long> SENSOR_ROLLING_SHUTTER_SKEW = new Key<>("android.sensor.rollingShutterSkew");
    public static final Key<float[]> SENSOR_DYNAMIC_BLACK_LEVEL = new Key<>("android.sensor.dynamicBlackLevel");
    public static final Key<Integer> SENSOR_DYNAMIC_WHITE_LEVEL = new Key<>("android.sensor.dynamicWhiteLevel");
    public static final Key<Integer> SENSOR_PIXEL_MODE = new Key<>("android.sensor.pixelMode");
    public static final Key<Boolean> SENSOR_RAW_BINNING_FACTOR_USED = new Key<>("android.sensor.rawBinningFactorUsed");
    public static final Key<Integer> SHADING_MODE = new Key<>("android.shading.mode");
    public static final Key<Integer> STATISTICS_FACE_DETECT_MODE = new Key<>("android.statistics.faceDetectMode");
    public static final Key<int[]> STATISTICS_FACE_IDS = new Key<>("android.statistics.faceIds");
    public static final Key<int[]> STATISTICS_FACE_LANDMARKS = new Key<>("android.statistics.faceLandmarks");
    public static final Key<android.graphics.Rect[]> STATISTICS_FACE_RECTANGLES = new Key<>("android.statistics.faceRectangles");
    public static final Key<byte[]> STATISTICS_FACE_SCORES = new Key<>("android.statistics.faceScores");
    public static final Key<android.hardware.camera2.params.Face[]> STATISTICS_FACES = new Key<>("android.statistics.faces");
    public static final Key<android.hardware.camera2.params.LensShadingMap> STATISTICS_LENS_SHADING_CORRECTION_MAP = new Key<>("android.statistics.lensShadingCorrectionMap");
    public static final Key<float[]> STATISTICS_LENS_SHADING_MAP = new Key<>("android.statistics.lensShadingMap");
    public static final Key<float[]> STATISTICS_PREDICTED_COLOR_GAINS = new Key<>("android.statistics.predictedColorGains");
    public static final Key<android.util.Rational[]> STATISTICS_PREDICTED_COLOR_TRANSFORM = new Key<>("android.statistics.predictedColorTransform");
    public static final Key<Integer> STATISTICS_SCENE_FLICKER = new Key<>("android.statistics.sceneFlicker");
    public static final Key<Boolean> STATISTICS_HOT_PIXEL_MAP_MODE = new Key<>("android.statistics.hotPixelMapMode");
    public static final Key<android.graphics.Point[]> STATISTICS_HOT_PIXEL_MAP = new Key<>("android.statistics.hotPixelMap");
    public static final Key<Integer> STATISTICS_LENS_SHADING_MAP_MODE = new Key<>("android.statistics.lensShadingMapMode");
    public static final Key<Integer> STATISTICS_OIS_DATA_MODE = new Key<>("android.statistics.oisDataMode");
    public static final Key<long[]> STATISTICS_OIS_TIMESTAMPS = new Key<>("android.statistics.oisTimestamps");
    public static final Key<float[]> STATISTICS_OIS_X_SHIFTS = new Key<>("android.statistics.oisXShifts");
    public static final Key<float[]> STATISTICS_OIS_Y_SHIFTS = new Key<>("android.statistics.oisYShifts");
    public static final Key<android.hardware.camera2.params.OisSample[]> STATISTICS_OIS_SAMPLES = new Key<>("android.statistics.oisSamples");
    public static final Key<float[]> TONEMAP_CURVE_BLUE = new Key<>("android.tonemap.curveBlue");
    public static final Key<float[]> TONEMAP_CURVE_GREEN = new Key<>("android.tonemap.curveGreen");
    public static final Key<float[]> TONEMAP_CURVE_RED = new Key<>("android.tonemap.curveRed");
    public static final Key<android.hardware.camera2.params.TonemapCurve> TONEMAP_CURVE = new Key<>("android.tonemap.curve");
    public static final Key<Integer> TONEMAP_MODE = new Key<>("android.tonemap.mode");
    public static final Key<Float> TONEMAP_GAMMA = new Key<>("android.tonemap.gamma");
    public static final Key<Integer> TONEMAP_PRESET_CURVE = new Key<>("android.tonemap.presetCurve");
    public static final Key<Boolean> LED_TRANSMIT = new Key<>("android.led.transmit");
    public static final Key<Boolean> BLACK_LEVEL_LOCK = new Key<>("android.blackLevel.lock");
    public static final Key<Long> SYNC_FRAME_NUMBER = new Key<>("android.sync.frameNumber");
    public static final Key<Float> REPROCESS_EFFECTIVE_EXPOSURE_FACTOR = new Key<>("android.reprocess.effectiveExposureFactor");
    public static final Key<String> LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID = new Key<>("android.logicalMultiCamera.activePhysicalId");
    public static final Key<Integer> DISTORTION_CORRECTION_MODE = new Key<>("android.distortionCorrection.mode");
    public static final Key<Integer> EXTENSION_CURRENT_TYPE = new Key<>("android.extension.currentType");
    public static final Key<Integer> EXTENSION_STRENGTH = new Key<>("android.extension.strength");
    private static Map<String, Key<?>> REGISTRY;
    static final java.util.List<Key<?>> ALL = java.util.List.copyOf(new CaptureResult(null, Map.of(), 0, 0).registry().values());
    private final CaptureRequest request;
    final Map<String, Object> values;
    private final long frame;
    private final int sequence;
    CaptureResult(CaptureRequest r, Map<String, Object> v, long frame, int sequence) { request = r; values = v; this.frame = frame; this.sequence = sequence; }
    @SuppressWarnings("unchecked")
    public <T> T get(Key<T> k) { return (T) values.get(k.getName()); }
    public CaptureRequest getRequest() { return request; }
    public long getFrameNumber() { return frame; }
    public int getSequenceId() { return sequence; }
    public String getCameraId() { return null; }
    @Override Iterable<String> names() { return values.keySet(); }
    @Override @SuppressWarnings({"unchecked", "rawtypes"}) Map<String, Key<?>> registry() {
        if (REGISTRY == null) REGISTRY = (Map) keysOf(CaptureResult.class, Key.class, k -> ((Key<?>) k).getName());
        return REGISTRY;
    }
}
