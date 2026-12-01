package android.media;

import android.util.Range;

/** What a decoder can do. */
public final class MediaCodecInfo {
    private final String name, mime;
    MediaCodecInfo(String n, String m) { name = n; mime = m; }
    public String getName() { return name; }
    public String getCanonicalName() { return name; }
    public boolean isAlias() { return false; }
    public boolean isEncoder() { return false; }
    public boolean isVendor() { return true; }
    /** Video decoders use the graphics card unless hardware acceleration is off. */
    private boolean hardware() { return !mime.startsWith("audio/") && !"false".equals(System.getProperty("droine.hwaccel")); }
    public boolean isSoftwareOnly() { return !hardware(); }
    public boolean isHardwareAccelerated() { return hardware(); }
    public String[] getSupportedTypes() { return new String[] {mime}; }
    public CodecCapabilities getCapabilitiesForType(String t) {
        if (!mime.equalsIgnoreCase(t)) throw new IllegalArgumentException("codec does not support type");
        return new CodecCapabilities(mime);
    }
    public static final class CodecProfileLevel {
        public static final int AVCProfileBaseline = 1, AVCProfileMain = 2, AVCProfileExtended = 4, AVCProfileHigh = 8, AVCProfileHigh10 = 16, AVCProfileHigh422 = 32, AVCProfileHigh444 = 64, AVCProfileConstrainedBaseline = 65536, AVCProfileConstrainedHigh = 524288, AVCLevel1 = 1, AVCLevel1b = 2, AVCLevel11 = 4, AVCLevel12 = 8, AVCLevel13 = 16, AVCLevel2 = 32, AVCLevel21 = 64, AVCLevel22 = 128, AVCLevel3 = 256, AVCLevel31 = 512, AVCLevel32 = 1024, AVCLevel4 = 2048, AVCLevel41 = 4096, AVCLevel42 = 8192, AVCLevel5 = 16384, AVCLevel51 = 32768, AVCLevel52 = 65536, AVCLevel6 = 131072, AVCLevel61 = 262144, AVCLevel62 = 524288, H263ProfileBaseline = 1, H263ProfileH320Coding = 2, H263ProfileBackwardCompatible = 4, H263ProfileISWV2 = 8, H263ProfileISWV3 = 16, H263ProfileHighCompression = 32, H263ProfileInternet = 64, H263ProfileInterlace = 128, H263ProfileHighLatency = 256, H263Level10 = 1, H263Level20 = 2, H263Level30 = 4, H263Level40 = 8, H263Level45 = 16, H263Level50 = 32, H263Level60 = 64, H263Level70 = 128, MPEG4ProfileSimple = 1, MPEG4ProfileSimpleScalable = 2, MPEG4ProfileCore = 4, MPEG4ProfileMain = 8, MPEG4ProfileNbit = 16, MPEG4ProfileScalableTexture = 32, MPEG4ProfileSimpleFace = 64, MPEG4ProfileSimpleFBA = 128, MPEG4ProfileBasicAnimated = 256, MPEG4ProfileHybrid = 512, MPEG4ProfileAdvancedRealTime = 1024, MPEG4ProfileCoreScalable = 2048, MPEG4ProfileAdvancedCoding = 4096, MPEG4ProfileAdvancedCore = 8192, MPEG4ProfileAdvancedScalable = 16384, MPEG4ProfileAdvancedSimple = 32768, MPEG4Level0 = 1, MPEG4Level0b = 2, MPEG4Level1 = 4, MPEG4Level2 = 8, MPEG4Level3 = 16, MPEG4Level3b = 24, MPEG4Level4 = 32, MPEG4Level4a = 64, MPEG4Level5 = 128, MPEG4Level6 = 256, MPEG2ProfileSimple = 0, MPEG2ProfileMain = 1, MPEG2Profile422 = 2, MPEG2ProfileSNR = 3, MPEG2ProfileSpatial = 4, MPEG2ProfileHigh = 5, MPEG2LevelLL = 0, MPEG2LevelML = 1, MPEG2LevelH14 = 2, MPEG2LevelHL = 3, MPEG2LevelHP = 4, AACObjectMain = 1, AACObjectLC = 2, AACObjectSSR = 3, AACObjectLTP = 4, AACObjectHE = 5, AACObjectScalable = 6, AACObjectERLC = 17, AACObjectERScalable = 20, AACObjectLD = 23, AACObjectHE_PS = 29, AACObjectELD = 39, AACObjectXHE = 42, VP8Level_Version0 = 1, VP8Level_Version1 = 2, VP8Level_Version2 = 4, VP8Level_Version3 = 8, VP8ProfileMain = 1, VP9Profile0 = 1, VP9Profile1 = 2, VP9Profile2 = 4, VP9Profile3 = 8, VP9Profile2HDR = 4096, VP9Profile3HDR = 8192, VP9Profile2HDR10Plus = 16384, VP9Profile3HDR10Plus = 32768, VP9Level1 = 1, VP9Level11 = 2, VP9Level2 = 4, VP9Level21 = 8, VP9Level3 = 16, VP9Level31 = 32, VP9Level4 = 64, VP9Level41 = 128, VP9Level5 = 256, VP9Level51 = 512, VP9Level52 = 1024, VP9Level6 = 2048, VP9Level61 = 4096, VP9Level62 = 8192, HEVCProfileMain = 1, HEVCProfileMain10 = 2, HEVCProfileMainStill = 4, HEVCProfileMain10HDR10 = 4096, HEVCProfileMain10HDR10Plus = 8192, HEVCMainTierLevel1 = 1, HEVCHighTierLevel1 = 2, HEVCMainTierLevel2 = 4, HEVCHighTierLevel2 = 8, HEVCMainTierLevel21 = 16, HEVCHighTierLevel21 = 32, HEVCMainTierLevel3 = 64, HEVCHighTierLevel3 = 128, HEVCMainTierLevel31 = 256, HEVCHighTierLevel31 = 512, HEVCMainTierLevel4 = 1024, HEVCHighTierLevel4 = 2048, HEVCMainTierLevel41 = 4096, HEVCHighTierLevel41 = 8192, HEVCMainTierLevel5 = 16384, HEVCHighTierLevel5 = 32768, HEVCMainTierLevel51 = 65536, HEVCHighTierLevel51 = 131072, HEVCMainTierLevel52 = 262144, HEVCHighTierLevel52 = 524288, HEVCMainTierLevel6 = 1048576, HEVCHighTierLevel6 = 2097152, HEVCMainTierLevel61 = 4194304, HEVCHighTierLevel61 = 8388608, HEVCMainTierLevel62 = 16777216, HEVCHighTierLevel62 = 33554432, DolbyVisionProfileDvavPer = 1, DolbyVisionProfileDvavPen = 2, DolbyVisionProfileDvheDer = 4, DolbyVisionProfileDvheDen = 8, DolbyVisionProfileDvheDtr = 16, DolbyVisionProfileDvheStn = 32, DolbyVisionProfileDvheDth = 64, DolbyVisionProfileDvheDtb = 128, DolbyVisionProfileDvheSt = 256, DolbyVisionProfileDvavSe = 512, DolbyVisionProfileDvav110 = 1024, DolbyVisionLevelHd24 = 1, DolbyVisionLevelHd30 = 2, DolbyVisionLevelFhd24 = 4, DolbyVisionLevelFhd30 = 8, DolbyVisionLevelFhd60 = 16, DolbyVisionLevelUhd24 = 32, DolbyVisionLevelUhd30 = 64, DolbyVisionLevelUhd48 = 128, DolbyVisionLevelUhd60 = 256, DolbyVisionLevelUhd120 = 512, DolbyVisionLevel8k30 = 1024, DolbyVisionLevel8k60 = 2048, AV1ProfileMain8 = 1, AV1ProfileMain10 = 2, AV1ProfileMain10HDR10 = 4096, AV1ProfileMain10HDR10Plus = 8192, AV1Level2 = 1, AV1Level21 = 2, AV1Level22 = 4, AV1Level23 = 8, AV1Level3 = 16, AV1Level31 = 32, AV1Level32 = 64, AV1Level33 = 128, AV1Level4 = 256, AV1Level41 = 512, AV1Level42 = 1024, AV1Level43 = 2048, AV1Level5 = 4096, AV1Level51 = 8192, AV1Level52 = 16384, AV1Level53 = 32768, AV1Level6 = 65536, AV1Level61 = 131072, AV1Level62 = 262144, AV1Level63 = 524288, AV1Level7 = 1048576, AV1Level71 = 2097152, AV1Level72 = 4194304, AV1Level73 = 8388608, DTS_HDProfileHRA = 1, DTS_HDProfileLBR = 2, DTS_HDProfileMA = 4, DTS_UHDProfileP1 = 1, DTS_UHDProfileP2 = 2, AC4Profile00 = 257, AC4Profile10 = 513, AC4Profile11 = 514, AC4Profile21 = 1026, AC4Profile22 = 1028, AC4Level0 = 1, AC4Level1 = 2, AC4Level2 = 4, AC4Level3 = 8, AC4Level4 = 16;
        public int profile, level;
    }
    public static final class CodecCapabilities {
        public static final int COLOR_FormatMonochrome = 1, COLOR_Format8bitRGB332 = 2, COLOR_Format12bitRGB444 = 3, COLOR_Format16bitARGB4444 = 4, COLOR_Format16bitARGB1555 = 5, COLOR_Format16bitRGB565 = 6, COLOR_Format16bitBGR565 = 7, COLOR_Format18bitRGB666 = 8, COLOR_Format18bitARGB1665 = 9, COLOR_Format19bitARGB1666 = 10, COLOR_Format24bitRGB888 = 11, COLOR_Format24bitBGR888 = 12, COLOR_Format24bitARGB1887 = 13, COLOR_Format25bitARGB1888 = 14, COLOR_Format32bitBGRA8888 = 15, COLOR_Format32bitARGB8888 = 16, COLOR_FormatYUV411Planar = 17, COLOR_FormatYUV411PackedPlanar = 18, COLOR_FormatYUV420Planar = 19, COLOR_FormatYUV420PackedPlanar = 20, COLOR_FormatYUV420SemiPlanar = 21, COLOR_FormatYUV422Planar = 22, COLOR_FormatYUV422PackedPlanar = 23, COLOR_FormatYUV422SemiPlanar = 24, COLOR_FormatYCbYCr = 25, COLOR_FormatYCrYCb = 26, COLOR_FormatCbYCrY = 27, COLOR_FormatCrYCbY = 28, COLOR_FormatYUV444Interleaved = 29, COLOR_FormatRawBayer8bit = 30, COLOR_FormatRawBayer10bit = 31, COLOR_FormatRawBayer8bitcompressed = 32, COLOR_FormatL2 = 33, COLOR_FormatL4 = 34, COLOR_FormatL8 = 35, COLOR_FormatL16 = 36, COLOR_FormatL24 = 37, COLOR_FormatL32 = 38, COLOR_FormatYUV420PackedSemiPlanar = 39, COLOR_FormatYUV422PackedSemiPlanar = 40, COLOR_Format18BitBGR666 = 41, COLOR_Format24BitARGB6666 = 42, COLOR_Format24BitABGR6666 = 43, COLOR_FormatYUVP010 = 54, COLOR_TI_FormatYUV420PackedSemiPlanar = 2130706688, COLOR_FormatSurface = 2130708361, COLOR_Format64bitABGRFloat = 2130710294, COLOR_Format32bitABGR8888 = 2130747392, COLOR_Format32bitABGR2101010 = 2130750114, COLOR_FormatYUV420Flexible = 2135033992, COLOR_FormatYUV422Flexible = 2135042184, COLOR_FormatYUV444Flexible = 2135181448, COLOR_FormatRGBFlexible = 2134292616, COLOR_FormatRGBAFlexible = 2134288520, COLOR_QCOM_FormatYUV420SemiPlanar = 2141391872;
        public static final String FEATURE_AdaptivePlayback = "adaptive-playback", FEATURE_SecurePlayback = "secure-playback", FEATURE_TunneledPlayback = "tunneled-playback", FEATURE_DynamicTimestamp = "dynamic-timestamp", FEATURE_FrameParsing = "frame-parsing", FEATURE_MultipleFrames = "multiple-frames", FEATURE_PartialFrame = "partial-frame", FEATURE_IntraRefresh = "intra-refresh", FEATURE_LowLatency = "low-latency", FEATURE_QpBounds = "qp-bounds", FEATURE_EncodingStatistics = "encoding-statistics", FEATURE_HdrEditing = "hdr-editing";
        public int[] colorFormats = {COLOR_FormatYUV420SemiPlanar, COLOR_FormatSurface, COLOR_FormatYUV420Flexible};
        public CodecProfileLevel[] profileLevels = new CodecProfileLevel[0];
        private final String mime;
        public CodecCapabilities() { this("video/avc"); }
        CodecCapabilities(String m) {
            mime = m;
            if (m.startsWith("audio/")) colorFormats = new int[0];
            int[] p = m.equals("video/avc") ? new int[] {1, 2, 8, 0x10000, 0x80000} : m.equals("video/hevc") ? new int[] {1} : m.startsWith("audio/") ? new int[] {2, 5, 29} : new int[] {1};
            int level = m.equals("video/avc") ? 0x8000 : m.equals("video/hevc") ? 0x10000 : 0x200;
            profileLevels = new CodecProfileLevel[p.length];
            for (int i = 0; i < p.length; i++) { profileLevels[i] = new CodecProfileLevel(); profileLevels[i].profile = p[i]; profileLevels[i].level = level; }
        }
        public boolean isFeatureSupported(String n) { return "adaptive-playback".equals(n); }
        public boolean isFeatureRequired(String n) { return false; }
        public boolean isFormatSupported(MediaFormat f) { return mime.equalsIgnoreCase(f.getString(MediaFormat.KEY_MIME)); }
        public MediaFormat getDefaultFormat() { return mime.startsWith("audio/") ? MediaFormat.createAudioFormat(mime, 44100, 2) : MediaFormat.createVideoFormat(mime, 1280, 720); }
        public String getMimeType() { return mime; }
        public int getMaxSupportedInstances() { return 16; }
        public AudioCapabilities getAudioCapabilities() { return mime.startsWith("audio/") ? new AudioCapabilities() : null; }
        public EncoderCapabilities getEncoderCapabilities() { return null; }
        public VideoCapabilities getVideoCapabilities() { return mime.startsWith("audio/") ? null : new VideoCapabilities(); }
    }
    public static final class VideoCapabilities {
        private static final Range<Integer> SIZE = new Range<>(16, 4096);
        public static final class PerformancePoint {
            private final int w, h, rate;
            public PerformancePoint(int w, int h, int r) { this.w = w; this.h = h; rate = r; }
            public boolean covers(MediaFormat f) { return true; }
            public boolean covers(PerformancePoint p) { return p.w * p.h <= w * h && p.rate <= rate; }
        }
        public Range<Integer> getBitrateRange() { return new Range<>(1, 100_000_000); }
        public Range<Integer> getSupportedWidths() { return SIZE; }
        public Range<Integer> getSupportedHeights() { return SIZE; }
        public int getWidthAlignment() { return 2; }
        public int getHeightAlignment() { return 2; }
        public Range<Integer> getSupportedFrameRates() { return new Range<>(0, 120); }
        public Range<Integer> getSupportedWidthsFor(int h) { return SIZE; }
        public Range<Integer> getSupportedHeightsFor(int w) { return SIZE; }
        public Range<Double> getSupportedFrameRatesFor(int w, int h) { return new Range<>(0.0, 120.0); }
        public Range<Double> getAchievableFrameRatesFor(int w, int h) { return new Range<>(0.0, 60.0); }
        public java.util.List<PerformancePoint> getSupportedPerformancePoints() { return null; }
        public boolean isSizeSupported(int w, int h) { return SIZE.contains(w) && SIZE.contains(h); }
        public boolean areSizeAndRateSupported(int w, int h, double r) { return isSizeSupported(w, h) && r <= 120; }
    }
    public static final class AudioCapabilities {
        public Range<Integer> getBitrateRange() { return new Range<>(1, 1_000_000); }
        public int[] getSupportedSampleRates() { return new int[] {8000, 11025, 16000, 22050, 24000, 32000, 44100, 48000, 88200, 96000}; }
        @SuppressWarnings("unchecked")
        public Range<Integer>[] getSupportedSampleRateRanges() { return new Range[] {new Range<>(7350, 96000)}; }
        public int getMaxInputChannelCount() { return 8; }
        public int getMinInputChannelCount() { return 1; }
        public boolean isSampleRateSupported(int r) { return true; }
    }
    public static final class EncoderCapabilities {
        public static final int BITRATE_MODE_CQ = 0, BITRATE_MODE_VBR = 1, BITRATE_MODE_CBR = 2, BITRATE_MODE_CBR_FD = 3;
        public boolean isBitrateModeSupported(int m) { return false; }
        public Range<Integer> getComplexityRange() { return new Range<>(0, 0); }
        public Range<Integer> getQualityRange() { return new Range<>(0, 0); }
    }
}
