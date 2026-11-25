package android.media;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import dev.droine.host.Native;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.InputStream;

/** Plays sound files, which are decoded as a whole. Pictures of videos are not shown. */
public class MediaPlayer {
    public static final int VIDEO_SCALING_MODE_SCALE_TO_FIT = 1, VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING = 2, PLAYBACK_RATE_AUDIO_MODE_RESAMPLE = 2, PLAYBACK_RATE_AUDIO_MODE_STRETCH = 1, PLAYBACK_RATE_AUDIO_MODE_DEFAULT = 0, SEEK_PREVIOUS_SYNC = 0, SEEK_NEXT_SYNC = 1, SEEK_CLOSEST_SYNC = 2, SEEK_CLOSEST = 3, MEDIA_ERROR_UNKNOWN = 1, MEDIA_ERROR_SERVER_DIED = 100, MEDIA_ERROR_NOT_VALID_FOR_PROGRESSIVE_PLAYBACK = 200, MEDIA_ERROR_IO = -1004, MEDIA_ERROR_MALFORMED = -1007, MEDIA_ERROR_UNSUPPORTED = -1010, MEDIA_ERROR_TIMED_OUT = -110, MEDIA_ERROR_SYSTEM = -2147483648, MEDIA_INFO_UNKNOWN = 1, MEDIA_INFO_STARTED_AS_NEXT = 2, MEDIA_INFO_VIDEO_RENDERING_START = 3, MEDIA_INFO_VIDEO_TRACK_LAGGING = 700, MEDIA_INFO_BUFFERING_START = 701, MEDIA_INFO_BUFFERING_END = 702, MEDIA_INFO_NETWORK_BANDWIDTH = 703, MEDIA_INFO_BAD_INTERLEAVING = 800, MEDIA_INFO_NOT_SEEKABLE = 801, MEDIA_INFO_METADATA_UPDATE = 802, MEDIA_INFO_EXTERNAL_METADATA_UPDATE = 803, MEDIA_INFO_AUDIO_NOT_PLAYING = 804, MEDIA_INFO_VIDEO_NOT_PLAYING = 805, MEDIA_INFO_TIMED_TEXT_ERROR = 900, MEDIA_INFO_UNSUPPORTED_SUBTITLE = 901, MEDIA_INFO_SUBTITLE_TIMED_OUT = 902, PREPARE_DRM_STATUS_SUCCESS = 0, PREPARE_DRM_STATUS_PROVISIONING_NETWORK_ERROR = 1, PREPARE_DRM_STATUS_PROVISIONING_SERVER_ERROR = 2, PREPARE_DRM_STATUS_PREPARATION_ERROR = 3;
    public static final String MEDIA_MIMETYPE_TEXT_SUBRIP = "application/x-subrip", MEDIA_MIMETYPE_TEXT_VTT = "text/vtt", MEDIA_MIMETYPE_TEXT_CEA_608 = "text/cea-608", MEDIA_MIMETYPE_TEXT_CEA_708 = "text/cea-708";
    public static class TrackInfo {
        public static final int MEDIA_TRACK_TYPE_UNKNOWN = 0, MEDIA_TRACK_TYPE_VIDEO = 1, MEDIA_TRACK_TYPE_AUDIO = 2;
        public int getTrackType() { return MEDIA_TRACK_TYPE_AUDIO; }
    }
    public interface OnPreparedListener { void onPrepared(MediaPlayer p); }
    public interface OnCompletionListener { void onCompletion(MediaPlayer p); }
    public interface OnErrorListener { boolean onError(MediaPlayer p, int what, int extra); }
    public interface OnInfoListener { boolean onInfo(MediaPlayer p, int what, int extra); }
    public interface OnSeekCompleteListener { void onSeekComplete(MediaPlayer p); }
    public interface OnBufferingUpdateListener { void onBufferingUpdate(MediaPlayer p, int percent); }
    public interface OnVideoSizeChangedListener { void onVideoSizeChanged(MediaPlayer p, int w, int h); }
    private interface Source { byte[] read() throws IOException; }
    private final Handler on = new Handler(Looper.myLooper() != null ? Looper.myLooper() : Looper.getMainLooper());
    private final int session = AudioTrack.session();
    private Source source;
    private Pcm pcm;
    private long h;
    /** Counts resets and seeks, which end older feeders and messages. */
    private volatile int turn;
    private int life;
    private volatile boolean playing;
    private boolean loop, released, done;
    private float left = 1, right = 1;
    /** Frame from which the current stream began. */
    private volatile long base;
    private PlaybackParams params = new PlaybackParams().allowDefaults();
    private OnPreparedListener prepared;
    private OnCompletionListener completion;
    private OnErrorListener error;
    private OnInfoListener info;
    private OnSeekCompleteListener seek;
    public MediaPlayer() {}
    public MediaPlayer(Context c) { this(); }
    public static MediaPlayer create(Context c, int res) { return make(c, () -> { try (InputStream i = c.getResources().openRawResource(res)) { return i.readAllBytes(); } }); }
    public static MediaPlayer create(Context c, int res, AudioAttributes a, int session) { return create(c, res); }
    public static MediaPlayer create(Context c, Uri u) { MediaPlayer p = new MediaPlayer(); try { p.setDataSource(c, u); p.prepare(); return p; } catch (IOException | RuntimeException e) { return null; } }
    private static MediaPlayer make(Context c, Source s) { MediaPlayer p = new MediaPlayer(); p.source = s; try { p.prepare(); return p; } catch (IOException | RuntimeException e) { return null; } }
    public void setDataSource(String path) throws IOException {
        Uri u = Uri.parse(path);
        if ("http".equals(u.getScheme()) || "https".equals(u.getScheme())) { source = () -> { try (InputStream i = new java.net.URL(path).openStream()) { return i.readAllBytes(); } }; return; }
        String p = "file".equals(u.getScheme()) ? u.getPath() : path;
        if (!new java.io.File(p).exists()) throw new java.io.FileNotFoundException(p);
        source = () -> java.nio.file.Files.readAllBytes(java.nio.file.Path.of(p));
    }
    public void setDataSource(String path, java.util.Map<String, String> headers) throws IOException { setDataSource(path); }
    public void setDataSource(Context c, Uri u) throws IOException {
        java.io.File f = RingtoneManager.system(u);
        if (f != null) { source = () -> java.nio.file.Files.readAllBytes(f.toPath()); return; }
        if (u.getScheme() == null || u.getScheme().startsWith("http") || "file".equals(u.getScheme())) { setDataSource(u.toString()); return; }
        try (InputStream i = c.getContentResolver().openInputStream(u)) { byte[] b = i.readAllBytes(); source = () -> b; }
    }
    public void setDataSource(Context c, Uri u, java.util.Map<String, String> headers) throws IOException { setDataSource(c, u); }
    public void setDataSource(FileDescriptor f) throws IOException { setDataSource(f, 0, Long.MAX_VALUE); }
    public void setDataSource(AssetFileDescriptor f) throws IOException { setDataSource(f.getFileDescriptor(), f.getStartOffset(), f.getLength()); }
    public void setDataSource(FileDescriptor f, long at, long n) throws IOException {
        byte[] b = SoundPool.read(f, at, n);
        if (b == null) throw new IOException("setDataSource failed.");
        source = () -> b;
    }
    public void setDataSource(MediaDataSource d) {
        source = () -> {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[65536];
            for (long at = 0; ; ) {
                int n = d.readAt(at, b, 0, b.length);
                if (n <= 0) return o.toByteArray();
                o.write(b, 0, n);
                at += n;
            }
        };
    }
    private Pcm open() throws IOException {
        if (source == null) throw new IllegalStateException("no data source");
        byte[] b = source.read();
        Pcm p = b == null ? null : Pcm.decode(b);
        if (p == null || p.data.length == 0) throw new IOException("Prepare failed.: status=0x1");
        return p;
    }
    private synchronized void ready(Pcm p) {
        pcm = p;
        h = Native.audioOpen(p.rate, p.channels, p.rate / 5);
        Native.audioVolume(h, left, right);
    }
    public void prepare() throws IOException { ready(open()); }
    public void prepareAsync() {
        if (source == null) throw new IllegalStateException("no data source");
        int my = life;
        Thread t = new Thread(() -> {
            try {
                Pcm p = open();
                on.post(() -> { if (my == life) { ready(p); if (prepared != null) prepared.onPrepared(this); } });
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("MediaPlayer", "cannot prepare: " + e);
                on.post(() -> { if (my == life) fail(); });
            }
        }, "MediaPlayer");
        t.setDaemon(true);
        t.start();
    }
    private void fail() {
        if ((error == null || !error.onError(this, MEDIA_ERROR_UNKNOWN, MEDIA_ERROR_UNSUPPORTED)) && completion != null) completion.onCompletion(this);
    }
    private void need() { if (h == 0) throw new IllegalStateException(); }
    public synchronized void start() {
        need();
        if (playing) return;
        playing = true;
        if (done) { done = false; rewind(0); }
        Native.audioControl(h, 1);
        feed(++turn, base + Native.audioPosition(h, true));
    }
    private void feed(int my, long from) {
        Pcm p = pcm;
        long h = this.h;
        Thread t = new Thread(() -> {
            int at = (int) from * p.channels;
            while (my == turn) {
                if (at >= p.data.length) {
                    if (loop) { at = 0; continue; }
                    long end = Native.audioPosition(h, true);
                    for (int i = 0; i < 300 && my == turn && Native.audioPosition(h, false) < end; i++) nap();
                    on.post(() -> ended(my));
                    return;
                }
                int n = Native.audioWrite(h, p.data, at, Math.min(p.data.length - at, p.rate / 10 * p.channels), true);
                at += n;
                if (n == 0) nap();
            }
        }, "MediaPlayer");
        t.setDaemon(true);
        t.start();
    }
    private static void nap() { try { Thread.sleep(10); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
    private void ended(int my) {
        synchronized (this) {
            if (my != turn) return;
            playing = false;
            done = true;
            turn++;
        }
        if (completion != null) completion.onCompletion(this);
    }
    private void rewind(long frame) {
        Native.audioControl(h, 0);
        Native.audioControl(h, 2);
        base = frame;
    }
    public synchronized void pause() {
        need();
        if (!playing) return;
        playing = false;
        turn++;
        Native.audioControl(h, 0);
    }
    public synchronized void stop() { need(); turn++; playing = false; done = false; rewind(0); }
    public void seekTo(int ms) { seekTo((long) ms, SEEK_PREVIOUS_SYNC); }
    public void seekTo(long ms, int m) {
        synchronized (this) {
            need();
            boolean was = playing;
            turn++;
            done = false;
            rewind(Math.max(0, Math.min(pcm.frames(), ms * pcm.rate / 1000)));
            if (was) { Native.audioControl(h, 1); feed(++turn, base); }
        }
        int my = life;
        on.post(() -> { if (my == life && seek != null) seek.onSeekComplete(this); });
    }
    public boolean isPlaying() { return playing; }
    public int getCurrentPosition() {
        Pcm p = pcm;
        if (p == null || h == 0) return 0;
        return (int) ((base + Native.audioPosition(h, false)) % Math.max(1, loop ? p.frames() : Integer.MAX_VALUE) * 1000L / p.rate);
    }
    public int getDuration() { return pcm == null ? -1 : (int) (pcm.frames() * 1000L / pcm.rate); }
    public int getVideoWidth() { return 0; }
    public int getVideoHeight() { return 0; }
    public void setLooping(boolean b) { loop = b; }
    public boolean isLooping() { return loop; }
    public void setVolume(float l, float r) { left = l; right = r; if (h != 0) Native.audioVolume(h, l, r); }
    public synchronized void reset() {
        life++;
        turn++;
        playing = done = false;
        if (h != 0) Native.audioControl(h, 3);
        h = 0;
        base = 0;
        pcm = null;
        source = null;
    }
    public void release() { reset(); released = true; prepared = null; completion = null; error = null; info = null; seek = null; }
    public void setOnPreparedListener(OnPreparedListener l) { prepared = l; }
    public void setOnCompletionListener(OnCompletionListener l) { completion = l; }
    public void setOnErrorListener(OnErrorListener l) { error = l; }
    public void setOnInfoListener(OnInfoListener l) { info = l; }
    public void setOnSeekCompleteListener(OnSeekCompleteListener l) { seek = l; }
    public void setOnBufferingUpdateListener(OnBufferingUpdateListener l) {}
    public void setOnVideoSizeChangedListener(OnVideoSizeChangedListener l) {}
    public void setAudioStreamType(int t) {}
    public void setAudioAttributes(AudioAttributes a) {}
    public int getAudioSessionId() { return session; }
    public void setAudioSessionId(int s) {}
    public void setScreenOnWhilePlaying(boolean b) {}
    public void setWakeMode(Context c, int m) {}
    public void setDisplay(android.view.SurfaceHolder s) {}
    public void setSurface(android.view.Surface s) {}
    public void setVideoScalingMode(int m) {}
    public void setNextMediaPlayer(MediaPlayer p) {}
    public PlaybackParams getPlaybackParams() { return params; }
    public void setPlaybackParams(PlaybackParams p) { params = p; }
    public TrackInfo[] getTrackInfo() { return new TrackInfo[0]; }
    public boolean setPreferredDevice(AudioDeviceInfo d) { return true; }
    public AudioDeviceInfo getRoutedDevice() { return AudioManager.SPEAKER; }
}
