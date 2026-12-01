package android.media;

import android.os.Handler;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Volumes are those of the app alone; Windows has its own mixer. */
public class AudioManager {
    public static final String ACTION_AUDIO_BECOMING_NOISY = "android.media.AUDIO_BECOMING_NOISY", RINGER_MODE_CHANGED_ACTION = "android.media.RINGER_MODE_CHANGED", INTERNAL_RINGER_MODE_CHANGED_ACTION = "android.media.INTERNAL_RINGER_MODE_CHANGED_ACTION", EXTRA_RINGER_MODE = "android.media.EXTRA_RINGER_MODE", VIBRATE_SETTING_CHANGED_ACTION = "android.media.VIBRATE_SETTING_CHANGED", VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION", ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION", STREAM_DEVICES_CHANGED_ACTION = "android.media.STREAM_DEVICES_CHANGED_ACTION", STREAM_MUTE_CHANGED_ACTION = "android.media.STREAM_MUTE_CHANGED_ACTION", MASTER_MUTE_CHANGED_ACTION = "android.media.MASTER_MUTE_CHANGED_ACTION", EXTRA_VIBRATE_SETTING = "android.media.EXTRA_VIBRATE_SETTING", EXTRA_VIBRATE_TYPE = "android.media.EXTRA_VIBRATE_TYPE", EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE", EXTRA_VOLUME_STREAM_TYPE_ALIAS = "android.media.EXTRA_VOLUME_STREAM_TYPE_ALIAS", EXTRA_VOLUME_STREAM_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE", EXTRA_PREV_VOLUME_STREAM_VALUE = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", EXTRA_VOLUME_STREAM_DEVICES = "android.media.EXTRA_VOLUME_STREAM_DEVICES", EXTRA_PREV_VOLUME_STREAM_DEVICES = "android.media.EXTRA_PREV_VOLUME_STREAM_DEVICES", EXTRA_MASTER_VOLUME_MUTED = "android.media.EXTRA_MASTER_VOLUME_MUTED", EXTRA_STREAM_VOLUME_MUTED = "android.media.EXTRA_STREAM_VOLUME_MUTED", ACTION_HEADSET_PLUG = "android.intent.action.HEADSET_PLUG", ACTION_HDMI_AUDIO_PLUG = "android.media.action.HDMI_AUDIO_PLUG", EXTRA_AUDIO_PLUG_STATE = "android.media.extra.AUDIO_PLUG_STATE", EXTRA_MAX_CHANNEL_COUNT = "android.media.extra.MAX_CHANNEL_COUNT", EXTRA_ENCODINGS = "android.media.extra.ENCODINGS", ACTION_SCO_AUDIO_STATE_CHANGED = "android.media.SCO_AUDIO_STATE_CHANGED", ACTION_SCO_AUDIO_STATE_UPDATED = "android.media.ACTION_SCO_AUDIO_STATE_UPDATED", EXTRA_SCO_AUDIO_STATE = "android.media.extra.SCO_AUDIO_STATE", EXTRA_SCO_AUDIO_PREVIOUS_STATE = "android.media.extra.SCO_AUDIO_PREVIOUS_STATE", ACTION_MICROPHONE_MUTE_CHANGED = "android.media.action.MICROPHONE_MUTE_CHANGED", ACTION_SPEAKERPHONE_STATE_CHANGED = "android.media.action.SPEAKERPHONE_STATE_CHANGED", PROPERTY_OUTPUT_SAMPLE_RATE = "android.media.property.OUTPUT_SAMPLE_RATE", PROPERTY_OUTPUT_FRAMES_PER_BUFFER = "android.media.property.OUTPUT_FRAMES_PER_BUFFER", PROPERTY_SUPPORT_MIC_NEAR_ULTRASOUND = "android.media.property.SUPPORT_MIC_NEAR_ULTRASOUND", PROPERTY_SUPPORT_SPEAKER_NEAR_ULTRASOUND = "android.media.property.SUPPORT_SPEAKER_NEAR_ULTRASOUND", PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED = "android.media.property.SUPPORT_AUDIO_SOURCE_UNPROCESSED";
    public static final int STREAM_VOICE_CALL = 0, STREAM_SYSTEM = 1, STREAM_RING = 2, STREAM_MUSIC = 3, STREAM_ALARM = 4, STREAM_NOTIFICATION = 5, STREAM_BLUETOOTH_SCO = 6, STREAM_SYSTEM_ENFORCED = 7, STREAM_DTMF = 8, STREAM_TTS = 9, STREAM_ACCESSIBILITY = 10, STREAM_ASSISTANT = 11, NUM_STREAMS = 5, ADJUST_RAISE = 1, ADJUST_LOWER = -1, ADJUST_SAME = 0, ADJUST_MUTE = -100, ADJUST_UNMUTE = 100, ADJUST_TOGGLE_MUTE = 101, FLAG_SHOW_UI = 1, FLAG_ALLOW_RINGER_MODES = 2, FLAG_PLAY_SOUND = 4, FLAG_REMOVE_SOUND_AND_VIBRATE = 8, FLAG_VIBRATE = 16, FLAG_FIXED_VOLUME = 32, FLAG_BLUETOOTH_ABS_VOLUME = 64, FLAG_SHOW_SILENT_HINT = 128, FLAG_HDMI_SYSTEM_AUDIO_VOLUME = 256, FLAG_ACTIVE_MEDIA_ONLY = 512, FLAG_SHOW_UI_WARNINGS = 1024, FLAG_SHOW_VIBRATE_HINT = 2048, FLAG_FROM_KEY = 4096, FLAG_ABSOLUTE_VOLUME = 8192, ENCODED_SURROUND_OUTPUT_UNKNOWN = -1, ENCODED_SURROUND_OUTPUT_AUTO = 0, ENCODED_SURROUND_OUTPUT_NEVER = 1, ENCODED_SURROUND_OUTPUT_ALWAYS = 2, ENCODED_SURROUND_OUTPUT_MANUAL = 3, RINGER_MODE_SILENT = 0, RINGER_MODE_VIBRATE = 1, RINGER_MODE_NORMAL = 2, RINGER_MODE_MAX = 2, VIBRATE_TYPE_RINGER = 0, VIBRATE_TYPE_NOTIFICATION = 1, VIBRATE_SETTING_OFF = 0, VIBRATE_SETTING_ON = 1, VIBRATE_SETTING_ONLY_SILENT = 2, USE_DEFAULT_STREAM_TYPE = -2147483648, DIRECT_PLAYBACK_NOT_SUPPORTED = 0, DIRECT_PLAYBACK_OFFLOAD_SUPPORTED = 1, DIRECT_PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED = 3, DIRECT_PLAYBACK_BITSTREAM_SUPPORTED = 4, PLAYBACK_OFFLOAD_NOT_SUPPORTED = 0, PLAYBACK_OFFLOAD_SUPPORTED = 1, PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED = 2, SCO_AUDIO_STATE_DISCONNECTED = 0, SCO_AUDIO_STATE_CONNECTED = 1, SCO_AUDIO_STATE_CONNECTING = 2, SCO_AUDIO_STATE_ERROR = -1, MODE_INVALID = -2, MODE_CURRENT = -1, MODE_NORMAL = 0, MODE_RINGTONE = 1, MODE_IN_CALL = 2, MODE_IN_COMMUNICATION = 3, MODE_CALL_SCREENING = 4, MODE_CALL_REDIRECT = 5, MODE_COMMUNICATION_REDIRECT = 6, ROUTE_EARPIECE = 1, ROUTE_SPEAKER = 2, ROUTE_BLUETOOTH = 4, ROUTE_BLUETOOTH_SCO = 4, ROUTE_HEADSET = 8, ROUTE_BLUETOOTH_A2DP = 16, ROUTE_ALL = -1, AUDIO_SESSION_ID_GENERATE = 0, FX_KEY_CLICK = 0, FX_FOCUS_NAVIGATION_UP = 1, FX_FOCUS_NAVIGATION_DOWN = 2, FX_FOCUS_NAVIGATION_LEFT = 3, FX_FOCUS_NAVIGATION_RIGHT = 4, FX_KEYPRESS_STANDARD = 5, FX_KEYPRESS_SPACEBAR = 6, FX_KEYPRESS_DELETE = 7, FX_KEYPRESS_RETURN = 8, FX_KEYPRESS_INVALID = 9, FX_BACK = 10, FX_HOME = 11, FX_FOCUS_NAVIGATION_REPEAT_1 = 12, FX_FOCUS_NAVIGATION_REPEAT_2 = 13, FX_FOCUS_NAVIGATION_REPEAT_3 = 14, FX_FOCUS_NAVIGATION_REPEAT_4 = 15, NUM_SOUND_EFFECTS = 16, NUM_NAVIGATION_REPEAT_SOUND_EFFECTS = 4, AUDIOFOCUS_NONE = 0, AUDIOFOCUS_GAIN = 1, AUDIOFOCUS_GAIN_TRANSIENT = 2, AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK = 3, AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE = 4, AUDIOFOCUS_LOSS = -1, AUDIOFOCUS_LOSS_TRANSIENT = -2, AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK = -3, AUDIOFOCUS_REQUEST_FAILED = 0, AUDIOFOCUS_REQUEST_GRANTED = 1, AUDIOFOCUS_REQUEST_DELAYED = 2, AUDIOFOCUS_REQUEST_WAITING_FOR_EXT_POLICY = 100, AUDIOFOCUS_FLAG_DELAY_OK = 1, AUDIOFOCUS_FLAG_PAUSES_ON_DUCKABLE_LOSS = 2, AUDIOFOCUS_FLAG_LOCK = 4, AUDIOFOCUS_FLAG_TEST = 8, AUDIOFOCUS_FLAGS_APPS = 3, AUDIOFOCUS_FLAGS_SYSTEM = 7, RECORD_CONFIG_EVENT_NONE = -1, RECORD_CONFIG_EVENT_START = 0, RECORD_CONFIG_EVENT_STOP = 1, RECORD_CONFIG_EVENT_UPDATE = 2, RECORD_CONFIG_EVENT_RELEASE = 3, RECORD_RIID_INVALID = -1, RECORDER_STATE_STARTED = 0, RECORDER_STATE_STOPPED = 1, DEVICE_NONE = 0, DEVICE_OUT_EARPIECE = 1, DEVICE_OUT_SPEAKER = 2, DEVICE_OUT_WIRED_HEADSET = 4, DEVICE_OUT_WIRED_HEADPHONE = 8, DEVICE_OUT_USB_HEADSET = 67108864, DEVICE_OUT_BLUETOOTH_SCO = 16, DEVICE_OUT_BLUETOOTH_SCO_HEADSET = 32, DEVICE_OUT_BLUETOOTH_SCO_CARKIT = 64, DEVICE_OUT_BLUETOOTH_A2DP = 128, DEVICE_OUT_BLUETOOTH_A2DP_HEADPHONES = 256, DEVICE_OUT_BLUETOOTH_A2DP_SPEAKER = 512, DEVICE_OUT_AUX_DIGITAL = 1024, DEVICE_OUT_HDMI = 1024, DEVICE_OUT_ANLG_DOCK_HEADSET = 2048, DEVICE_OUT_DGTL_DOCK_HEADSET = 4096, DEVICE_OUT_USB_ACCESSORY = 8192, DEVICE_OUT_USB_DEVICE = 16384, DEVICE_OUT_REMOTE_SUBMIX = 32768, DEVICE_OUT_TELEPHONY_TX = 65536, DEVICE_OUT_LINE = 131072, DEVICE_OUT_HDMI_ARC = 262144, DEVICE_OUT_HDMI_EARC = 262145, DEVICE_OUT_SPDIF = 524288, DEVICE_OUT_FM = 1048576, DEVICE_OUT_ECHO_CANCELLER = 268435456, DEVICE_OUT_BLE_HEADSET = 536870912, DEVICE_OUT_BLE_SPEAKER = 536870913, DEVICE_OUT_BLE_BROADCAST = 536870914, DEVICE_OUT_DEFAULT = 1073741824, DEVICE_IN_BUILTIN_MIC = -2147483644, DEVICE_IN_BLUETOOTH_SCO_HEADSET = -2147483640, DEVICE_IN_WIRED_HEADSET = -2147483632, DEVICE_IN_HDMI = -2147483616, DEVICE_IN_HDMI_ARC = -2013265920, DEVICE_IN_HDMI_EARC = -2013265919, DEVICE_IN_TELEPHONY_RX = -2147483584, DEVICE_IN_BACK_MIC = -2147483520, DEVICE_IN_ANLG_DOCK_HEADSET = -2147483136, DEVICE_IN_DGTL_DOCK_HEADSET = -2147482624, DEVICE_IN_USB_ACCESSORY = -2147481600, DEVICE_IN_USB_DEVICE = -2147479552, DEVICE_IN_FM_TUNER = -2147475456, DEVICE_IN_TV_TUNER = -2147467264, DEVICE_IN_LINE = -2147450880, DEVICE_IN_SPDIF = -2147418112, DEVICE_IN_LOOPBACK = -2147221504, DEVICE_IN_ECHO_REFERENCE = -1879048192, DEVICE_IN_BLE_HEADSET = -1610612736, DEVICE_VOLUME_BEHAVIOR_UNSET = -1, DEVICE_VOLUME_BEHAVIOR_VARIABLE = 0, DEVICE_VOLUME_BEHAVIOR_FULL = 1, DEVICE_VOLUME_BEHAVIOR_FIXED = 2, DEVICE_VOLUME_BEHAVIOR_ABSOLUTE = 3, DEVICE_VOLUME_BEHAVIOR_ABSOLUTE_MULTI_MODE = 4, DEVICE_VOLUME_BEHAVIOR_ABSOLUTE_ADJUST_ONLY = 5, CSD_WARNING_DOSE_REACHED_1X = 1, CSD_WARNING_DOSE_REPEATED_5X = 2, CSD_WARNING_MOMENTARY_EXPOSURE = 3, CSD_WARNING_ACCUMULATION_START = 4, SUCCESS = 0, ERROR = -1, ERROR_BAD_VALUE = -2, ERROR_INVALID_OPERATION = -3, ERROR_PERMISSION_DENIED = -4, ERROR_NO_INIT = -5, ERROR_DEAD_OBJECT = -6, GET_DEVICES_INPUTS = 1, GET_DEVICES_OUTPUTS = 2, GET_DEVICES_ALL = 3, CALL_REDIRECT_NONE = 0, CALL_REDIRECT_PSTN = 1, CALL_REDIRECT_VOIP = 2;
    public interface OnAudioFocusChangeListener { void onAudioFocusChange(int change); }
    static final AudioDeviceInfo SPEAKER = new AudioDeviceInfo(2, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER), MIC = new AudioDeviceInfo(3, AudioDeviceInfo.TYPE_BUILTIN_MIC);
    private static final int[] VOLUME = new int[16];
    private static final boolean[] MUTED = new boolean[16];
    private static int mode, ringer = RINGER_MODE_NORMAL;
    private static boolean speaker = true, micMute;
    private static final CopyOnWriteArrayList<Object> COMMUNICATION = new CopyOnWriteArrayList<>();
    static { for (int i = 0; i < VOLUME.length; i++) VOLUME[i] = getMax(i) * 4 / 5; }
    public AudioManager() {}
    public AudioManager(android.content.Context c) {}
    private static int getMax(int s) { return s == STREAM_VOICE_CALL ? 5 : s == STREAM_MUSIC ? 15 : 7; }
    private static int ok(int s) { if (s < 0 || s >= VOLUME.length) throw new IllegalArgumentException("Bad stream type " + s); return s; }
    public int getStreamMaxVolume(int s) { return getMax(ok(s)); }
    public int getStreamMinVolume(int s) { return s == STREAM_VOICE_CALL ? 1 : 0; }
    public int getStreamVolume(int s) { return MUTED[ok(s)] ? 0 : VOLUME[s]; }
    public void setStreamVolume(int s, int v, int f) { VOLUME[ok(s)] = Math.max(0, Math.min(getMax(s), v)); }
    public void adjustStreamVolume(int s, int d, int f) {
        if (d == ADJUST_MUTE || d == ADJUST_UNMUTE) MUTED[ok(s)] = d == ADJUST_MUTE;
        else if (d == ADJUST_TOGGLE_MUTE) MUTED[ok(s)] = !MUTED[s];
        else setStreamVolume(s, VOLUME[ok(s)] + Integer.signum(d), f);
    }
    public void adjustVolume(int d, int f) { adjustStreamVolume(STREAM_MUSIC, d, f); }
    public void adjustSuggestedStreamVolume(int d, int s, int f) { adjustStreamVolume(s < 0 ? STREAM_MUSIC : s, d, f); }
    public boolean isStreamMute(int s) { return MUTED[ok(s)]; }
    public void setStreamMute(int s, boolean b) { MUTED[ok(s)] = b; }
    public float getStreamVolumeDb(int s, int v, int device) { return v == 0 ? Float.NEGATIVE_INFINITY : (float) (20 * Math.log10(v / (double) getMax(ok(s)))); }
    public boolean isVolumeFixed() { return false; }
    public int getRingerMode() { return ringer; }
    public void setRingerMode(int m) { ringer = m; }
    public int getMode() { return mode; }
    public void setMode(int m) { mode = m; }
    public boolean isSpeakerphoneOn() { return speaker; }
    public void setSpeakerphoneOn(boolean b) { speaker = b; }
    public boolean isMicrophoneMute() { return micMute; }
    public void setMicrophoneMute(boolean b) { micMute = b; }
    public boolean isMusicActive() { return false; }
    public boolean isWiredHeadsetOn() { return false; }
    public boolean isBluetoothScoOn() { return false; }
    public boolean isBluetoothA2dpOn() { return false; }
    public boolean isBluetoothScoAvailableOffCall() { return false; }
    public void setBluetoothScoOn(boolean b) {}
    public void startBluetoothSco() {}
    public void stopBluetoothSco() {}
    public int generateAudioSessionId() { return AudioTrack.session(); }
    public String getProperty(String k) {
        if (PROPERTY_OUTPUT_SAMPLE_RATE.equals(k)) return "48000";
        return PROPERTY_OUTPUT_FRAMES_PER_BUFFER.equals(k) ? "480" : null;
    }
    public String getParameters(String k) { return ""; }
    public void setParameters(String k) {}
    public int requestAudioFocus(OnAudioFocusChangeListener l, int stream, int hint) { return AUDIOFOCUS_REQUEST_GRANTED; }
    public int requestAudioFocus(AudioFocusRequest r) { if (r == null) throw new NullPointerException("Illegal null AudioFocusRequest"); return AUDIOFOCUS_REQUEST_GRANTED; }
    public int abandonAudioFocus(OnAudioFocusChangeListener l) { return AUDIOFOCUS_REQUEST_GRANTED; }
    public int abandonAudioFocus(OnAudioFocusChangeListener l, AudioAttributes a) { return AUDIOFOCUS_REQUEST_GRANTED; }
    public int abandonAudioFocusRequest(AudioFocusRequest r) { return AUDIOFOCUS_REQUEST_GRANTED; }
    public AudioDeviceInfo[] getDevices(int flags) {
        List<AudioDeviceInfo> l = new ArrayList<>();
        if ((flags & GET_DEVICES_OUTPUTS) != 0) l.add(SPEAKER);
        if ((flags & GET_DEVICES_INPUTS) != 0) l.add(MIC);
        return l.toArray(new AudioDeviceInfo[0]);
    }
    public List<AudioDeviceInfo> getAvailableCommunicationDevices() { return List.of(SPEAKER); }
    public List<AudioDeviceInfo> getAudioDevicesForAttributes(AudioAttributes a) { return List.of(SPEAKER); }
    public AudioDeviceInfo getCommunicationDevice() { return SPEAKER; }
    public boolean setCommunicationDevice(AudioDeviceInfo d) { return d == SPEAKER; }
    public void clearCommunicationDevice() {}
    public void registerAudioDeviceCallback(AudioDeviceCallback c, Handler h) {
        if (c == null) return;
        (h != null ? h : new Handler(android.os.Looper.myLooper() != null ? android.os.Looper.myLooper() : android.os.Looper.getMainLooper())).post(() -> c.onAudioDevicesAdded(getDevices(GET_DEVICES_ALL)));
    }
    public void unregisterAudioDeviceCallback(AudioDeviceCallback c) {}
    public void playSoundEffect(int e) {}
    public void loadSoundEffects() {}
    public void unloadSoundEffects() {}
    private static final Spatializer SPATIALIZER = new Spatializer();
    public Spatializer getSpatializer() { return SPATIALIZER; }
    public java.util.List<AudioRecordingConfiguration> getActiveRecordingConfigurations() { return new ArrayList<>(); }
    public java.util.List<AudioPlaybackConfiguration> getActivePlaybackConfigurations() { return new ArrayList<>(); }
    public static int getPlaybackOffloadSupport(AudioFormat f, AudioAttributes a) { return PLAYBACK_OFFLOAD_NOT_SUPPORTED; }
}
