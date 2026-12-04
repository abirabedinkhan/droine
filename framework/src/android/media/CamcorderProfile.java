package android.media;

/**
 * Recording settings of the cameras (see android.hardware.camera2.Webcam): H.264 and AAC in MP4,
 * at the sizes the cameras give.
 */
public class CamcorderProfile {
    public static final int QUALITY_LOW = 0, QUALITY_HIGH = 1, QUALITY_QCIF = 2, QUALITY_CIF = 3, QUALITY_480P = 4, QUALITY_720P = 5, QUALITY_1080P = 6, QUALITY_QVGA = 7,
            QUALITY_2160P = 8, QUALITY_VGA = 9, QUALITY_4KDCI = 10, QUALITY_QHD = 11, QUALITY_2K = 12, QUALITY_8KUHD = 13;
    public static final int QUALITY_TIME_LAPSE_LOW = 1000, QUALITY_TIME_LAPSE_HIGH = 1001, QUALITY_HIGH_SPEED_LOW = 2000, QUALITY_HIGH_SPEED_HIGH = 2001;
    /** Quality, width, height and video bit rate of each profile, smallest first. */
    private static final int[][] SIZES = {
        {QUALITY_QCIF, 176, 144, 192_000}, {QUALITY_QVGA, 320, 240, 512_000}, {QUALITY_CIF, 352, 288, 512_000}, {QUALITY_VGA, 640, 480, 2_000_000},
        {QUALITY_480P, 720, 480, 2_500_000}, {QUALITY_720P, 1280, 720, 8_000_000}, {QUALITY_1080P, 1920, 1080, 12_000_000}};
    public int duration, quality, fileFormat, videoCodec, videoBitRate, videoFrameRate, videoFrameWidth, videoFrameHeight, audioCodec, audioBitRate, audioSampleRate, audioChannels;

    private CamcorderProfile(int quality, int[] s) {
        duration = 30;
        this.quality = quality;
        fileFormat = MediaRecorder.OutputFormat.MPEG_4;
        videoCodec = MediaRecorder.VideoEncoder.H264;
        videoBitRate = s[3];
        videoFrameRate = 30;
        videoFrameWidth = s[1];
        videoFrameHeight = s[2];
        audioCodec = MediaRecorder.AudioEncoder.AAC;
        audioBitRate = 96_000;
        audioSampleRate = 48_000;
        audioChannels = 2;
    }
    private static int cameras() { return dev.droine.host.Native.cameraCount() > 0 ? 2 : 0; }
    /** The size row of a quality, or null. */
    static int[] row(int cameraId, int quality) {
        if (cameraId < 0 || cameraId >= cameras()) return null;
        int q = quality >= QUALITY_TIME_LAPSE_LOW && quality < QUALITY_HIGH_SPEED_LOW ? quality - QUALITY_TIME_LAPSE_LOW : quality;
        if (q == QUALITY_LOW) return SIZES[0];
        if (q == QUALITY_HIGH) return SIZES[SIZES.length - 1];
        for (int[] s : SIZES) if (s[0] == q) return s;
        return null;
    }
    public static boolean hasProfile(int quality) { return hasProfile(0, quality); }
    public static boolean hasProfile(int cameraId, int quality) { return row(cameraId, quality) != null; }
    public static CamcorderProfile get(int quality) { return get(0, quality); }
    public static CamcorderProfile get(int cameraId, int quality) {
        int[] s = row(cameraId, quality);
        if (s == null) {
            if (cameraId < 0 || cameraId >= cameras()) throw new IllegalArgumentException("Unsupported camera id: " + cameraId);
            throw new IllegalArgumentException("Unsupported quality level: " + quality);
        }
        return new CamcorderProfile(quality, s);
    }
    public static EncoderProfiles getAll(String cameraId, int quality) {
        int id;
        try { id = Integer.parseInt(cameraId); } catch (NumberFormatException e) { return null; }
        int[] s = row(id, quality);
        return s == null ? null : new EncoderProfiles(new CamcorderProfile(quality, s));
    }
}
