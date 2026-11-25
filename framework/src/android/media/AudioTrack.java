package android.media;

import android.os.Handler;
import android.os.Looper;
import dev.droine.host.Native;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Plays PCM. More than two channels are reduced to the front ones. */
public class AudioTrack {
    public static final int PLAYSTATE_STOPPED = 1, PLAYSTATE_PAUSED = 2, PLAYSTATE_PLAYING = 3, MODE_STATIC = 0, MODE_STREAM = 1, STATE_UNINITIALIZED = 0, STATE_INITIALIZED = 1, STATE_NO_STATIC_DATA = 2, SUCCESS = 0, ERROR = -1, ERROR_BAD_VALUE = -2, ERROR_INVALID_OPERATION = -3, ERROR_DEAD_OBJECT = -6, ERROR_WOULD_BLOCK = -7, ENCAPSULATION_MODE_NONE = 0, ENCAPSULATION_MODE_ELEMENTARY_STREAM = 1, ENCAPSULATION_MODE_HANDLE = 2, ENCAPSULATION_METADATA_TYPE_NONE = 0, ENCAPSULATION_METADATA_TYPE_FRAMEWORK_TUNER = 1, ENCAPSULATION_METADATA_TYPE_DVB_AD_DESCRIPTOR = 2, ENCAPSULATION_METADATA_TYPE_SUPPLEMENTARY_AUDIO_PLACEMENT = 3, SUPPLEMENTARY_AUDIO_PLACEMENT_NORMAL = 0, SUPPLEMENTARY_AUDIO_PLACEMENT_LEFT = 1, SUPPLEMENTARY_AUDIO_PLACEMENT_RIGHT = 2, DUAL_MONO_MODE_OFF = 0, DUAL_MONO_MODE_LR = 1, DUAL_MONO_MODE_LL = 2, DUAL_MONO_MODE_RR = 3, WRITE_BLOCKING = 0, WRITE_NON_BLOCKING = 1, PERFORMANCE_MODE_NONE = 0, PERFORMANCE_MODE_LOW_LATENCY = 1, PERFORMANCE_MODE_POWER_SAVING = 2;
    public interface OnPlaybackPositionUpdateListener { void onMarkerReached(AudioTrack t); void onPeriodicNotification(AudioTrack t); }
    public abstract static class StreamEventCallback {
        public void onTearDown(AudioTrack t) {}
        public void onPresentationEnded(AudioTrack t) {}
        public void onDataRequest(AudioTrack t, int size) {}
    }
    private static int sessions = 100;
    private final int rate, channels, encoding, mode, bufferFrames, session, mask, stream;
    private long h;
    private int play = PLAYSTATE_STOPPED;
    private byte[] fixed;
    private int loops;
    private float left = 1, right = 1;
    private PlaybackParams params = new PlaybackParams().allowDefaults();
    static synchronized int session() { return sessions++; }
    public AudioTrack(int stream, int rate, int cfg, int enc, int size, int mode) { this(stream, rate, cfg, enc, size, mode, 0); }
    public AudioTrack(int stream, int rate, int cfg, int enc, int size, int mode, int session) { this(stream, rate, cfg, enc, size, mode, session, true); }
    public AudioTrack(AudioAttributes a, AudioFormat f, int size, int mode, int session) { this(AudioManager.STREAM_MUSIC, f.getSampleRate() > 0 ? f.getSampleRate() : 48000, f.getChannelMask() != 0 ? f.getChannelMask() : AudioFormat.CHANNEL_OUT_STEREO, f.getEncoding(), size, mode, session, true); }
    private AudioTrack(int stream, int rate, int cfg, int enc, int size, int mode, int session, boolean own) {
        if (rate < 4000 || rate > 192000) throw new IllegalArgumentException(rate + "Hz is not a supported sample rate.");
        if (Pcm.size(enc) == 0) throw new IllegalArgumentException("Unsupported audio encoding " + enc);
        if (size <= 0) throw new IllegalArgumentException("Invalid audio buffer size.");
        this.stream = stream;
        this.rate = rate;
        mask = cfg;
        channels = count(cfg);
        encoding = enc;
        this.mode = mode;
        this.session = session > 0 ? session : session();
        bufferFrames = size / (channels * Pcm.size(enc));
        h = Native.audioOpen(rate, Math.min(2, channels), mode == MODE_STATIC ? rate : bufferFrames);
    }
    private static int count(int cfg) {
        if (cfg == AudioFormat.CHANNEL_CONFIGURATION_MONO || cfg == AudioFormat.CHANNEL_OUT_DEFAULT) return 1;
        if (cfg == AudioFormat.CHANNEL_CONFIGURATION_STEREO) return 2;
        return Math.max(1, Integer.bitCount(cfg));
    }
    public static int getMinBufferSize(int rate, int cfg, int enc) {
        int z = Pcm.size(enc);
        if (z == 0 || rate < 4000 || rate > 192000) return ERROR_BAD_VALUE;
        return rate / 20 * count(cfg) * z;
    }
    public static int getNativeOutputSampleRate(int stream) { return 48000; }
    public static boolean isDirectPlaybackSupported(AudioFormat f, AudioAttributes a) { return false; }
    public static float getMinVolume() { return 0; }
    public static float getMaxVolume() { return 1; }
    public int getState() { return h == 0 ? STATE_UNINITIALIZED : mode == MODE_STATIC && fixed == null ? STATE_NO_STATIC_DATA : STATE_INITIALIZED; }
    public int getPlayState() { return play; }
    public int getSampleRate() { return rate; }
    public int getPlaybackRate() { return rate; }
    public int setPlaybackRate(int r) { return SUCCESS; }
    public int getAudioFormat() { return encoding; }
    public int getChannelConfiguration() { return mask; }
    public int getChannelCount() { return channels; }
    public int getStreamType() { return stream; }
    public int getAudioSessionId() { return session; }
    public int getBufferSizeInFrames() { return bufferFrames; }
    public int getBufferCapacityInFrames() { return bufferFrames; }
    public int setBufferSizeInFrames(int n) { return bufferFrames; }
    public AudioFormat getFormat() { return new AudioFormat.Builder().setSampleRate(rate).setEncoding(encoding).setChannelMask(mask).build(); }
    public int getUnderrunCount() { return 0; }
    public boolean isOffloadedPlayback() { return false; }
    public int getPerformanceMode() { return 0; }
    public int getPlaybackHeadPosition() { return (int) Native.audioPosition(h, false); }
    public boolean getTimestamp(AudioTimestamp t) {
        if (play != PLAYSTATE_PLAYING) return false;
        t.framePosition = Native.audioPosition(h, false);
        t.nanoTime = System.nanoTime();
        return t.framePosition > 0;
    }
    public synchronized void play() {
        if (h == 0) throw new IllegalStateException("play() called on uninitialized AudioTrack.");
        boolean fresh = play == PLAYSTATE_STOPPED;
        play = PLAYSTATE_PLAYING;
        Native.audioControl(h, 1);
        if (mode == MODE_STATIC && fresh && fixed != null) {
            byte[] d = fixed;
            int n = loops;
            Thread t = new Thread(() -> {
                for (int i = 0; n < 0 || i <= n; i++) {
                    push(ByteBuffer.wrap(d).order(ByteOrder.nativeOrder()), d.length, true);
                    if (play != PLAYSTATE_PLAYING) return;
                }
            }, "AudioTrack");
            t.setDaemon(true);
            t.start();
        }
    }
    public synchronized void pause() {
        if (h == 0) throw new IllegalStateException("pause() called on uninitialized AudioTrack.");
        play = PLAYSTATE_PAUSED;
        Native.audioControl(h, 0);
    }
    /** What was written still plays, as on Android. */
    public synchronized void stop() {
        if (h == 0) throw new IllegalStateException("stop() called on uninitialized AudioTrack.");
        if (play == PLAYSTATE_PAUSED || mode == MODE_STATIC) { Native.audioControl(h, 0); Native.audioControl(h, 2); }
        play = PLAYSTATE_STOPPED;
    }
    public synchronized void flush() { if (h != 0 && play != PLAYSTATE_PLAYING) Native.audioControl(h, 2); }
    public synchronized void release() {
        play = PLAYSTATE_STOPPED;
        if (h != 0) Native.audioControl(h, 3);
        h = 0;
    }
    /** Returns bytes taken. */
    private int push(ByteBuffer b, int bytes, boolean block) {
        long h = this.h;
        if (h == 0) return ERROR_INVALID_OPERATION;
        short[] s = Pcm.shorts(b, bytes, encoding);
        int out = Math.min(2, channels);
        if (channels > 2) {
            short[] t = new short[s.length / channels * 2];
            for (int i = 0; i < t.length / 2; i++) { t[2 * i] = s[i * channels]; t[2 * i + 1] = s[i * channels + 1]; }
            s = t;
        }
        int done = 0;
        do {
            int n = Native.audioWrite(h, s, done, s.length - done, block);
            done += n;
            // A stopped or paused track takes what fits.
            if (n == 0 || !block) break;
        } while (done < s.length && play == PLAYSTATE_PLAYING);
        return done / out * channels * Pcm.size(encoding);
    }
    private int give(ByteBuffer b, int bytes, boolean block) {
        bytes -= bytes % (channels * Pcm.size(encoding));
        if (mode != MODE_STATIC) return push(b, bytes, block);
        byte[] d = new byte[bytes];
        b.slice().get(d);
        fixed = d;
        return bytes;
    }
    public int write(byte[] d, int at, int n) { return write(d, at, n, WRITE_BLOCKING); }
    public int write(byte[] d, int at, int n, int m) {
        if (d == null || at < 0 || n < 0 || at + n > d.length) return ERROR_BAD_VALUE;
        return give(ByteBuffer.wrap(d, at, n), n, m == WRITE_BLOCKING);
    }
    public int write(short[] d, int at, int n) { return write(d, at, n, WRITE_BLOCKING); }
    public int write(short[] d, int at, int n, int m) {
        if (d == null || at < 0 || n < 0 || at + n > d.length) return ERROR_BAD_VALUE;
        ByteBuffer b = ByteBuffer.allocate(n * 2).order(ByteOrder.nativeOrder());
        b.asShortBuffer().put(d, at, n);
        int r = give(b, n * 2, m == WRITE_BLOCKING);
        return r < 0 ? r : r / 2;
    }
    public int write(float[] d, int at, int n, int m) {
        if (d == null || at < 0 || n < 0 || at + n > d.length) return ERROR_BAD_VALUE;
        ByteBuffer b = ByteBuffer.allocate(n * 4).order(ByteOrder.nativeOrder());
        b.asFloatBuffer().put(d, at, n);
        int r = give(b, n * 4, m == WRITE_BLOCKING);
        return r < 0 ? r : r / 4;
    }
    public int write(ByteBuffer b, int n, int m) {
        if (b == null || n < 0 || n > b.remaining()) return ERROR_BAD_VALUE;
        int r = give(b, n, m == WRITE_BLOCKING);
        if (r > 0) b.position(b.position() + r);
        return r;
    }
    public int write(ByteBuffer b, int n, int m, long when) { return write(b, n, m); }
    public int reloadStaticData() { return mode == MODE_STATIC ? SUCCESS : ERROR_INVALID_OPERATION; }
    public int setLoopPoints(int a, int b, int n) { loops = n; return SUCCESS; }
    public int setPlaybackHeadPosition(int p) { return SUCCESS; }
    public int setStereoVolume(float l, float r) { left = l; right = r; Native.audioVolume(h, l, r); return SUCCESS; }
    public int setVolume(float v) { return setStereoVolume(v, v); }
    public PlaybackParams getPlaybackParams() { return params; }
    public void setPlaybackParams(PlaybackParams p) { params = p; }
    public int attachAuxEffect(int id) { return SUCCESS; }
    public int setAuxEffectSendLevel(float v) { return SUCCESS; }
    public boolean setPreferredDevice(AudioDeviceInfo d) { return true; }
    public AudioDeviceInfo getPreferredDevice() { return null; }
    public AudioDeviceInfo getRoutedDevice() { return AudioManager.SPEAKER; }
    private int marker;
    private OnPlaybackPositionUpdateListener listener;
    public int setNotificationMarkerPosition(int p) { marker = p; return SUCCESS; }
    public int getNotificationMarkerPosition() { return marker; }
    public int setPositionNotificationPeriod(int n) { return SUCCESS; }
    public void setPlaybackPositionUpdateListener(OnPlaybackPositionUpdateListener l) { setPlaybackPositionUpdateListener(l, null); }
    public void setPlaybackPositionUpdateListener(OnPlaybackPositionUpdateListener l, Handler k) {
        listener = l;
        if (l == null) return;
        Handler on = k != null ? k : new Handler(Looper.myLooper() != null ? Looper.myLooper() : Looper.getMainLooper());
        on.postDelayed(new Runnable() {
            public void run() {
                if (listener != l || h == 0) return;
                if (marker > 0 && getPlaybackHeadPosition() >= marker) { marker = 0; l.onMarkerReached(AudioTrack.this); }
                on.postDelayed(this, 30);
            }
        }, 30);
    }
    public static class Builder {
        private AudioAttributes a = new AudioAttributes.Builder().build();
        private AudioFormat f = new AudioFormat.Builder().setSampleRate(48000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
        private int size, mode = MODE_STREAM, session;
        public Builder setAudioAttributes(AudioAttributes x) { if (x == null) throw new IllegalArgumentException(); a = x; return this; }
        public Builder setAudioFormat(AudioFormat x) { if (x == null) throw new IllegalArgumentException(); f = x; return this; }
        public Builder setBufferSizeInBytes(int n) { if (n <= 0) throw new IllegalArgumentException("Invalid buffer size " + n); size = n; return this; }
        public Builder setTransferMode(int m) { mode = m; return this; }
        public Builder setSessionId(int s) { session = s; return this; }
        public Builder setPerformanceMode(int m) { return this; }
        public Builder setOffloadedPlayback(boolean b) { if (b) throw new UnsupportedOperationException("Offload is not supported"); return this; }
        public Builder setContext(android.content.Context c) { return this; }
        public AudioTrack build() {
            int n = size > 0 ? size : Math.max(1, getMinBufferSize(f.getSampleRate() > 0 ? f.getSampleRate() : 48000, f.getChannelMask(), f.getEncoding()));
            try {
                return new AudioTrack(a, f, n, mode, session);
            } catch (IllegalArgumentException e) {
                throw new UnsupportedOperationException(e.getMessage());
            }
        }
    }
}
