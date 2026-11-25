package android.media;

import android.app.Permissions;
import android.content.pm.PackageManager;
import dev.droine.host.Native;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Records from the PC's microphone, which is open only between start and stop. */
public class AudioRecord {
    public static final int STATE_UNINITIALIZED = 0, STATE_INITIALIZED = 1, RECORDSTATE_STOPPED = 1, RECORDSTATE_RECORDING = 3, SUCCESS = 0, ERROR = -1, ERROR_BAD_VALUE = -2, ERROR_INVALID_OPERATION = -3, ERROR_DEAD_OBJECT = -6, READ_BLOCKING = 0, READ_NON_BLOCKING = 1;
    public static final String SUBMIX_FIXED_VOLUME = "fixedVolume";
    public interface OnRecordPositionUpdateListener { void onMarkerReached(AudioRecord r); void onPeriodicNotification(AudioRecord r); }
    private final int source, rate, mask, channels, encoding, frames, session = AudioTrack.session();
    private boolean ok, silent;
    private long h, total;
    public AudioRecord(int source, int rate, int cfg, int enc, int size) {
        if (size <= 0 || Pcm.size(enc) == 0 || rate < 4000 || rate > 192000) throw new IllegalArgumentException("Invalid audio format or buffer size.");
        this.source = source;
        this.rate = rate;
        mask = cfg;
        channels = count(cfg);
        encoding = enc;
        frames = size / (channels * Pcm.size(enc));
        ok = Permissions.check("android.permission.RECORD_AUDIO") == PackageManager.PERMISSION_GRANTED;
    }
    private static int count(int cfg) { return cfg == AudioFormat.CHANNEL_IN_STEREO || cfg == AudioFormat.CHANNEL_CONFIGURATION_STEREO ? 2 : 1; }
    public static int getMinBufferSize(int rate, int cfg, int enc) {
        int z = Pcm.size(enc);
        return z == 0 || rate < 4000 || rate > 192000 ? ERROR_BAD_VALUE : rate / 25 * count(cfg) * z;
    }
    public int getState() { return ok ? STATE_INITIALIZED : STATE_UNINITIALIZED; }
    public int getRecordingState() { return h != 0 || silent ? RECORDSTATE_RECORDING : RECORDSTATE_STOPPED; }
    public int getSampleRate() { return rate; }
    public int getAudioFormat() { return encoding; }
    public int getChannelConfiguration() { return mask; }
    public int getChannelCount() { return channels; }
    public int getAudioSource() { return source; }
    public int getAudioSessionId() { return session; }
    public int getBufferSizeInFrames() { return frames; }
    public AudioFormat getFormat() { return new AudioFormat.Builder().setSampleRate(rate).setEncoding(encoding).setChannelMask(mask).build(); }
    public int getTimestamp(AudioTimestamp t, int base) { t.framePosition = total; t.nanoTime = System.nanoTime(); return SUCCESS; }
    public void startRecording() {
        if (!ok) throw new IllegalStateException("startRecording() called on an uninitialized AudioRecord.");
        if (h == 0) h = Native.micOpen(rate, channels);
        // Without a microphone there is silence.
        silent = h == 0;
    }
    public void startRecording(MediaSyncEvent e) { startRecording(); }
    public synchronized void stop() {
        if (h != 0) Native.micClose(h);
        h = 0;
        silent = false;
    }
    public void release() { stop(); ok = false; }
    private short[] take(int n, boolean block) {
        short[] s = new short[n];
        long m = h;
        int k = 0;
        if (m != 0) k = Native.micRead(m, s, 0, n, block);
        else if (silent) {
            try { Thread.sleep(Math.min(1000, 1000L * n / channels / rate)); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            k = n;
        } else return null;
        total += k / channels;
        return k == n ? s : java.util.Arrays.copyOf(s, k);
    }
    public int read(byte[] d, int at, int n) { return read(d, at, n, READ_BLOCKING); }
    public int read(byte[] d, int at, int n, int m) {
        if (d == null || at < 0 || n < 0 || at + n > d.length) return ERROR_BAD_VALUE;
        int z = Pcm.size(encoding);
        short[] s = take(n / z, m == READ_BLOCKING);
        if (s == null) return ERROR_INVALID_OPERATION;
        Pcm.put(s, s.length, ByteBuffer.wrap(d, at, n).order(ByteOrder.nativeOrder()), encoding);
        return s.length * z;
    }
    public int read(short[] d, int at, int n) { return read(d, at, n, READ_BLOCKING); }
    public int read(short[] d, int at, int n, int m) {
        if (d == null || at < 0 || n < 0 || at + n > d.length) return ERROR_BAD_VALUE;
        short[] s = take(n, m == READ_BLOCKING);
        if (s == null) return ERROR_INVALID_OPERATION;
        System.arraycopy(s, 0, d, at, s.length);
        return s.length;
    }
    public int read(float[] d, int at, int n, int m) {
        if (d == null || at < 0 || n < 0 || at + n > d.length) return ERROR_BAD_VALUE;
        short[] s = take(n, m == READ_BLOCKING);
        if (s == null) return ERROR_INVALID_OPERATION;
        for (int i = 0; i < s.length; i++) d[at + i] = s[i] / 32768f;
        return s.length;
    }
    /** The position of the buffer stays, as on Android. */
    public int read(ByteBuffer b, int n) { return read(b, n, READ_BLOCKING); }
    public int read(ByteBuffer b, int n, int m) {
        if (b == null || n < 0) return ERROR_BAD_VALUE;
        int z = Pcm.size(encoding);
        short[] s = take(Math.min(n, b.remaining()) / z, m == READ_BLOCKING);
        if (s == null) return ERROR_INVALID_OPERATION;
        Pcm.put(s, s.length, b.slice().order(ByteOrder.nativeOrder()), encoding);
        return s.length * z;
    }
    public int setNotificationMarkerPosition(int p) { return SUCCESS; }
    public int setPositionNotificationPeriod(int n) { return SUCCESS; }
    public void setRecordPositionUpdateListener(OnRecordPositionUpdateListener l) {}
    public void setRecordPositionUpdateListener(OnRecordPositionUpdateListener l, android.os.Handler h) {}
    public AudioDeviceInfo getRoutedDevice() { return AudioManager.MIC; }
    public boolean setPreferredDevice(AudioDeviceInfo d) { return true; }
    public static class Builder {
        private int source, size;
        private AudioFormat f = new AudioFormat.Builder().setSampleRate(48000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build();
        public Builder setAudioSource(int s) { source = s; return this; }
        public Builder setAudioFormat(AudioFormat x) { f = x; return this; }
        public Builder setBufferSizeInBytes(int n) { size = n; return this; }
        public Builder setContext(android.content.Context c) { return this; }
        public Builder setPrivacySensitive(boolean b) { return this; }
        public AudioRecord build() {
            int r = f.getSampleRate() > 0 ? f.getSampleRate() : 48000, m = f.getChannelMask() != 0 ? f.getChannelMask() : AudioFormat.CHANNEL_IN_MONO;
            AudioRecord a = new AudioRecord(source, r, m, f.getEncoding(), size > 0 ? size : Math.max(1, getMinBufferSize(r, m, f.getEncoding())));
            if (a.getState() != STATE_INITIALIZED) throw new UnsupportedOperationException("Cannot create AudioRecord");
            return a;
        }
    }
}
