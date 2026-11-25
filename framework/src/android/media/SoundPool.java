package android.media;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import dev.droine.host.Native;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

/** Short sounds, decoded when loaded. */
public class SoundPool {
    public interface OnLoadCompleteListener { void onLoadComplete(SoundPool p, int id, int status); }
    private static final class Stream { long h; volatile boolean stop; boolean paused; }
    private final ConcurrentHashMap<Integer, Pcm> sounds = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, Stream> streams = new ConcurrentHashMap<>();
    private int next = 1;
    private volatile OnLoadCompleteListener listener;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    public SoundPool(int max, int stream, int quality) {}
    private synchronized int id() { return next++; }
    private interface Source { byte[] read() throws IOException; }
    private int load(Source s) {
        int id = id();
        Thread t = new Thread(() -> {
            Pcm p = null;
            try { byte[] b = s.read(); p = b == null ? null : Pcm.decode(b); } catch (IOException | RuntimeException e) { android.util.Log.w("SoundPool", "cannot load: " + e); }
            if (p != null) sounds.put(id, p);
            int status = p == null ? 1 : 0;
            main.post(() -> { OnLoadCompleteListener l = listener; if (l != null) l.onLoadComplete(this, id, status); });
        }, "SoundPool");
        t.setDaemon(true);
        t.start();
        return id;
    }
    public int load(String path, int pr) { return load(() -> java.nio.file.Files.readAllBytes(java.nio.file.Path.of(path))); }
    public int load(Context c, int res, int pr) { return load(() -> { try (var i = c.getResources().openRawResource(res)) { return i.readAllBytes(); } }); }
    public int load(AssetFileDescriptor f, int pr) {
        if (f == null) return 0;
        return load(f.getFileDescriptor(), f.getStartOffset(), f.getLength(), pr);
    }
    /** Read at once: the caller may close the file afterwards. */
    public int load(FileDescriptor f, long at, long n, int pr) {
        byte[] b = read(f, at, n);
        return load(() -> b);
    }
    static byte[] read(FileDescriptor f, long at, long n) {
        try {
            var c = new FileInputStream(f).getChannel();
            long size = Math.min(n < 0 ? Long.MAX_VALUE : n, c.size() - at);
            java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate((int) Math.max(0, size));
            while (b.hasRemaining() && c.read(b, at + b.position()) > 0) { }
            return java.util.Arrays.copyOf(b.array(), b.position());
        } catch (IOException e) {
            return null;
        }
    }
    public boolean unload(int id) { return sounds.remove(id) != null; }
    public int play(int id, float l, float r, int pr, int loop, float speed) {
        Pcm p = sounds.get(id);
        if (p == null) return 0;
        int n = id();
        Stream s = new Stream();
        s.h = Native.audioOpen(Math.round(p.rate * Math.max(.5f, Math.min(2, speed))), p.channels, p.rate / 10);
        Native.audioVolume(s.h, l, r);
        streams.put(n, s);
        Native.audioControl(s.h, 1);
        Thread t = new Thread(() -> {
            for (int i = 0; (loop < 0 || i <= loop) && !s.stop; i++) {
                int at = 0;
                while (at < p.data.length && !s.stop) {
                    int k = Native.audioWrite(s.h, p.data, at, p.data.length - at, true);
                    at += k;
                    if (k == 0) nap();
                }
            }
            long end = Native.audioPosition(s.h, true);
            for (int i = 0; i < 100 && !s.stop && Native.audioPosition(s.h, false) < end; i++) nap();
            Native.audioControl(s.h, 3);
            streams.remove(n);
        }, "SoundPool");
        t.setDaemon(true);
        t.start();
        return n;
    }
    private static void nap() { try { Thread.sleep(10); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
    public void stop(int n) {
        Stream s = streams.remove(n);
        if (s == null) return;
        s.stop = true;
        Native.audioControl(s.h, 3);
    }
    public void pause(int n) { Stream s = streams.get(n); if (s != null) Native.audioControl(s.h, 0); }
    public void resume(int n) { Stream s = streams.get(n); if (s != null) Native.audioControl(s.h, 1); }
    public void autoPause() { for (Stream s : streams.values()) Native.audioControl(s.h, 0); }
    public void autoResume() { for (Stream s : streams.values()) Native.audioControl(s.h, 1); }
    public void setVolume(int n, float l, float r) { Stream s = streams.get(n); if (s != null) Native.audioVolume(s.h, l, r); }
    public void setLoop(int n, int loop) {}
    public void setRate(int n, float r) {}
    public void setPriority(int n, int p) {}
    public void setOnLoadCompleteListener(OnLoadCompleteListener l) { listener = l; }
    public void release() { for (Integer n : streams.keySet()) stop(n); sounds.clear(); }
    public static class Builder {
        public Builder setMaxStreams(int n) { if (n <= 0) throw new IllegalArgumentException("Strictly positive value required"); return this; }
        public Builder setAudioAttributes(AudioAttributes a) { return this; }
        public Builder setContext(Context c) { return this; }
        public Builder setAudioSessionId(int s) { return this; }
        public SoundPool build() { return new SoundPool(1, AudioManager.STREAM_MUSIC, 0); }
    }
}
