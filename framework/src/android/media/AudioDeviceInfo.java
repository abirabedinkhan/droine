package android.media;

/** The PC's speakers or microphone. */
public final class AudioDeviceInfo {
    public static final int TYPE_UNKNOWN = 0, TYPE_BUILTIN_EARPIECE = 1, TYPE_BUILTIN_SPEAKER = 2, TYPE_WIRED_HEADSET = 3, TYPE_WIRED_HEADPHONES = 4, TYPE_LINE_ANALOG = 5, TYPE_LINE_DIGITAL = 6, TYPE_BLUETOOTH_SCO = 7, TYPE_BLUETOOTH_A2DP = 8, TYPE_HDMI = 9, TYPE_HDMI_ARC = 10, TYPE_USB_DEVICE = 11, TYPE_USB_ACCESSORY = 12, TYPE_DOCK = 13, TYPE_FM = 14, TYPE_BUILTIN_MIC = 15, TYPE_FM_TUNER = 16, TYPE_TV_TUNER = 17, TYPE_TELEPHONY = 18, TYPE_AUX_LINE = 19, TYPE_IP = 20, TYPE_BUS = 21, TYPE_USB_HEADSET = 22, TYPE_HEARING_AID = 23, TYPE_BUILTIN_SPEAKER_SAFE = 24, TYPE_REMOTE_SUBMIX = 25, TYPE_BLE_HEADSET = 26, TYPE_BLE_SPEAKER = 27, TYPE_ECHO_REFERENCE = 28, TYPE_HDMI_EARC = 29, TYPE_BLE_BROADCAST = 30, TYPE_DOCK_ANALOG = 31;
    private final int id, type;
    AudioDeviceInfo(int id, int type) { this.id = id; this.type = type; }
    public int getId() { return id; }
    public int getType() { return type; }
    public CharSequence getProductName() { return android.os.Build.MODEL; }
    public String getAddress() { return ""; }
    public boolean isSource() { return type == TYPE_BUILTIN_MIC; }
    public boolean isSink() { return !isSource(); }
    public int[] getSampleRates() { return new int[] {16000, 44100, 48000}; }
    public int[] getChannelCounts() { return new int[] {1, 2}; }
    public int[] getChannelMasks() { return new int[0]; }
    public int[] getChannelIndexMasks() { return new int[0]; }
    public int[] getEncodings() { return new int[] {AudioFormat.ENCODING_PCM_16BIT}; }
}
