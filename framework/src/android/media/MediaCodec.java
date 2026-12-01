package android.media;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import dev.droine.host.Gl;
import dev.droine.host.Native;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;

/** Decodes video, and AAC sound, with the decoders of Windows. There are no encoders. */
public final class MediaCodec {
    public static final int BUFFER_FLAG_SYNC_FRAME = 1, BUFFER_FLAG_KEY_FRAME = 1, BUFFER_FLAG_CODEC_CONFIG = 2, BUFFER_FLAG_END_OF_STREAM = 4, BUFFER_FLAG_PARTIAL_FRAME = 8, BUFFER_FLAG_MUXER_DATA = 16, BUFFER_FLAG_DECODE_ONLY = 32, CONFIGURE_FLAG_ENCODE = 1, CONFIGURE_FLAG_USE_BLOCK_MODEL = 2, CONFIGURE_FLAG_USE_CRYPTO_ASYNC = 4, CRYPTO_MODE_UNENCRYPTED = 0, CRYPTO_MODE_AES_CTR = 1, CRYPTO_MODE_AES_CBC = 2, INFO_TRY_AGAIN_LATER = -1, INFO_OUTPUT_FORMAT_CHANGED = -2, INFO_OUTPUT_BUFFERS_CHANGED = -3, VIDEO_SCALING_MODE_SCALE_TO_FIT = 1, VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING = 2;
    public static final String PARAMETER_KEY_VIDEO_BITRATE = "video-bitrate", PARAMETER_KEY_SUSPEND = "drop-input-frames", PARAMETER_KEY_SUSPEND_TIME = "drop-start-time-us", PARAMETER_KEY_OFFSET_TIME = "time-offset-us", PARAMETER_KEY_REQUEST_SYNC_FRAME = "request-sync", PARAMETER_KEY_HDR10_PLUS_INFO = "hdr10-plus-info", PARAMETER_KEY_LOW_LATENCY = "low-latency", PARAMETER_KEY_TUNNEL_PEEK = "tunnel-peek";
    public interface OnFrameRenderedListener { void onFrameRendered(MediaCodec c, long us, long nanos); }
    public static final class CryptoException extends RuntimeException {
        private final int code;
        public CryptoException(int c, String m) { super(m); code = c; }
        public int getErrorCode() { return code; }
    }
    public static final class BufferInfo {
        public int offset, size, flags;
        public long presentationTimeUs;
        public void set(int o, int n, long t, int f) { offset = o; size = n; presentationTimeUs = t; flags = f; }
    }
    public abstract static class Callback {
        public abstract void onInputBufferAvailable(MediaCodec c, int i);
        public abstract void onOutputBufferAvailable(MediaCodec c, int i, BufferInfo b);
        public abstract void onError(MediaCodec c, CodecException e);
        public abstract void onOutputFormatChanged(MediaCodec c, MediaFormat f);
    }
    public static final class CodecException extends IllegalStateException {
        public static final int ERROR_INSUFFICIENT_RESOURCE = 1100, ERROR_RECLAIMED = 1101;
        private final int code;
        CodecException(int c, String m) { super(m); code = c; }
        public boolean isTransient() { return false; }
        public boolean isRecoverable() { return false; }
        public int getErrorCode() { return code; }
        public String getDiagnosticInfo() { return "droine_" + code; }
    }
    public static final class CryptoInfo {
        public static final class Pattern {
            private int e, k;
            public Pattern(int e, int k) { set(e, k); }
            public void set(int e, int k) { this.e = e; this.k = k; }
            public int getEncryptBlocks() { return e; }
            public int getSkipBlocks() { return k; }
        }
        public int numSubSamples, mode;
        public int[] numBytesOfClearData, numBytesOfEncryptedData;
        public byte[] key, iv;
        public void set(int n, int[] c, int[] e, byte[] k, byte[] i, int m) { numSubSamples = n; numBytesOfClearData = c; numBytesOfEncryptedData = e; key = k; iv = i; mode = m; }
        public void setPattern(Pattern p) {}
    }
    private static final class Out { long frame, time; int flags, size; ByteBuffer data; boolean held; }
    private static final int INPUTS = 8, OUTPUTS = 10;
    private final String mime, name;
    private final ByteBuffer[] in = new ByteBuffer[INPUTS];
    private final boolean[] used = new boolean[INPUTS];
    private final Out[] out = new Out[OUTPUTS];
    private final ArrayDeque<long[]> ready = new ArrayDeque<>();
    private long h;
    private Surface surface;
    private MediaFormat given, shape;
    private int w, hh;
    private boolean started, told, ended, buffersChanged, drained, released;
    private Callback callback;
    private Handler on;
    private OnFrameRenderedListener rendered;
    private Handler renderedOn;
    private int epoch;
    /** AAC: PCM decoded from the input, with its time, oldest first; times of inputs not yet out. */
    private final boolean audio;
    private final ArrayDeque<Object[]> pcm = new ArrayDeque<>();
    private final ArrayDeque<Long> times = new ArrayDeque<>();
    private int rate, channels;
    private MediaCodec(String mime, String name) { this.mime = mime; this.name = name; audio = mime.startsWith("audio/"); }
    private static MediaCodec make(String mime, String name) throws IOException {
        if (mime.equalsIgnoreCase(MediaFormat.MIMETYPE_AUDIO_AAC)) {
            if (!Native.aacSupported()) throw new IOException("no decoder for " + mime);
            return new MediaCodec(MediaFormat.MIMETYPE_AUDIO_AAC, name);
        }
        if (!Native.videoSupported(mime)) throw new IOException("no decoder for " + mime);
        return new MediaCodec(mime, name);
    }
    public static MediaCodec createDecoderByType(String mime) throws IOException {
        MediaCodecInfo i = MediaCodecList.decoder(mime);
        if (i == null) throw new IOException("Failed to initialize decoder for " + mime + ", error 0xfffffffe");
        return make(i.getSupportedTypes()[0], i.getName());
    }
    public static MediaCodec createEncoderByType(String mime) throws IOException { throw new IOException("Failed to initialize encoder for " + mime + ", error 0xfffffffe"); }
    public static MediaCodec createByCodecName(String n) throws IOException {
        for (MediaCodecInfo i : MediaCodecList.all()) if (i.getName().equals(n)) return make(i.getSupportedTypes()[0], n);
        throw new IOException("Failed to initialize " + n + ", error 0xfffffffe");
    }
    public String getName() { return name; }
    public String getCanonicalName() { return name; }
    public MediaCodecInfo getCodecInfo() { return MediaCodecList.decoder(mime); }
    private void need(boolean ok) { if (!ok || released) throw new IllegalStateException(); }
    public void configure(MediaFormat f, Surface s, MediaCrypto c, int flags) {
        need(!started);
        if ((flags & CONFIGURE_FLAG_ENCODE) != 0) throw new IllegalArgumentException();
        given = f;
        surface = s;
        w = f.containsKey(MediaFormat.KEY_WIDTH) ? f.getInteger(MediaFormat.KEY_WIDTH) : 0;
        hh = f.containsKey(MediaFormat.KEY_HEIGHT) ? f.getInteger(MediaFormat.KEY_HEIGHT) : 0;
        int max = f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE) ? f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) : 0;
        max = audio ? Math.max(max, 1 << 16) : Math.max(max, Math.max(1 << 19, w * hh * 3 / 4));
        rate = f.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? f.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 0;
        channels = f.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 0;
        for (int i = 0; i < INPUTS; i++) in[i] = ByteBuffer.allocateDirect(max).order(ByteOrder.nativeOrder());
        for (int i = 0; i < OUTPUTS; i++) out[i] = new Out();
        room(w, hh);
    }
    public void configure(MediaFormat f, Surface s, int flags, MediaDescrambler d) { configure(f, s, null, flags); }
    private void room(int x, int y) {
        int n = audio ? 1 << 17 : surface != null ? 16 : Math.max(16, x * y * 3 / 2);
        for (Out o : out) if (o.data == null || o.data.capacity() < n) { o.data = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder()); buffersChanged = started; }
    }
    public synchronized void start() {
        need(given != null && !started);
        if (audio) {
            ByteBuffer c = given.containsKey("csd-0") ? given.getByteBuffer("csd-0") : null;
            byte[] config = new byte[c == null ? 0 : c.duplicate().rewind().remaining()];
            if (c != null) c.duplicate().rewind().get(config);
            h = Native.aacOpen(rate, channels, config);
            if (h == 0) throw new IllegalStateException("start failed");
            long s = Native.aacShape(h);
            rate = (int) (s >>> 32);
            channels = (int) s;
            started = true;
            clear();
            tell();
            return;
        }
        h = Native.videoOpen(mime, w, hh);
        if (h == 0) throw new IllegalStateException("start failed");
        started = true;
        clear();
        // The parameter sets come first.
        for (String k : new String[] {"csd-0", "csd-1", "csd-2"}) {
            ByteBuffer b = given.containsKey(k) ? given.getByteBuffer(k) : null;
            if (b == null) continue;
            byte[] d = new byte[b.duplicate().rewind().remaining()];
            b.duplicate().rewind().get(d);
            d = parameters(d);
            if (d.length > 0) Native.videoSend(h, d, 0);
        }
        tell();
    }
    /** Codec data as the decoder takes it: of an AV1 configuration record (av1C), only the
     *  sequence header that may follow its four bytes. */
    private byte[] parameters(byte[] d) {
        if (MediaFormat.MIMETYPE_VIDEO_AV1.equals(mime) && d.length >= 4 && (d[0] & 0xff) == 0x81) return java.util.Arrays.copyOfRange(d, 4, d.length);
        return d;
    }
    private void clear() {
        for (int i = 0; i < INPUTS; i++) used[i] = false;
        for (Out o : out) { if (o.frame != 0) Native.videoFree(o.frame); o.frame = 0; o.held = false; }
        for (long[] f : ready) if (f[0] != 0) Native.videoFree(f[0]);
        ready.clear();
        pcm.clear();
        times.clear();
        ended = drained = false;
        epoch++;
    }
    public synchronized void stop() {
        if (released) throw new IllegalStateException();
        if (!started) return;
        started = told = false;
        clear();
        if (audio) Native.aacControl(h, 2); else Native.videoControl(h, 2);
        h = 0;
        notifyAll();
    }
    public synchronized void reset() { stop(); given = null; shape = null; callback = null; }
    public synchronized void flush() {
        need(started);
        if (audio) Native.aacControl(h, 0); else Native.videoControl(h, 0);
        clear();
        notifyAll();
    }
    public synchronized void release() {
        if (released) return;
        if (started) stop();
        released = true;
        callback = null;
    }
    private void pull() {
        if (audio) { if (!pcm.isEmpty()) notifyAll(); return; }
        long[] f = new long[4];
        while (h != 0 && ready.size() < 32 && Native.videoReceive(h, f)) ready.add(f.clone());
        if (drained && !ended) { ended = true; ready.add(new long[] {0, 0, 0, 0}); }
        if (!ready.isEmpty()) notifyAll();
    }
    private static void hold(Object o, long ms) { try { o.wait(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
    public synchronized int dequeueInputBuffer(long us) {
        need(started && callback == null);
        long end = us < 0 ? Long.MAX_VALUE : System.nanoTime() + us * 1000;
        while (started) {
            int i = input();
            if (i >= 0) return i;
            long left = end == Long.MAX_VALUE ? 50 : (end - System.nanoTime() + 999_999) / 1_000_000;
            if (left <= 0) break;
            hold(this, Math.min(50, left));
        }
        return INFO_TRY_AGAIN_LATER;
    }
    private int input() {
        // Pictures that nobody takes hold the decoder back.
        if (drained || ready.size() > 6 || pcm.size() > 16) return -1;
        for (int i = 0; i < INPUTS; i++) if (!used[i]) {
            used[i] = true;
            in[i].clear();
            return i;
        }
        return -1;
    }
    public synchronized void queueInputBuffer(int i, int at, int n, long us, int flags) {
        need(started);
        if (i < 0 || i >= INPUTS || !used[i]) throw new IllegalArgumentException();
        byte[] d = new byte[n];
        in[i].clear();
        in[i].get(at, d);
        if (audio) {
            boolean config = (flags & BUFFER_FLAG_CODEC_CONFIG) != 0;
            if (n > 0 && !config) {
                times.add(us);
                short[] s = Native.aacDecode(h, d, us);
                if (s != null && s.length > 0) pcm.add(new Object[] {s, times.isEmpty() ? us : times.poll(), 0});
            }
            if ((flags & BUFFER_FLAG_END_OF_STREAM) != 0) { pcm.add(new Object[] {new short[0], us, BUFFER_FLAG_END_OF_STREAM}); drained = true; }
            used[i] = false;
            notifyAll();
            tell();
            return;
        }
        if ((flags & BUFFER_FLAG_CODEC_CONFIG) != 0) { d = parameters(d); n = d.length; }
        while (n > 0 && h != 0 && !Native.videoSend(h, d, us)) {
            int before = ready.size();
            pull();
            if (ready.size() == before) break;
        }
        if ((flags & BUFFER_FLAG_END_OF_STREAM) != 0) { Native.videoControl(h, 1); drained = true; }
        used[i] = false;
        pull();
        notifyAll();
        tell();
    }
    public void queueSecureInputBuffer(int i, int at, CryptoInfo c, long us, int flags) { throw new CryptoException(CryptoException_UNSUPPORTED, "no content protection"); }
    private static final int CryptoException_UNSUPPORTED = 6;
    /** Puts the next picture into a free slot; an index, or a negative code. */
    private int output(BufferInfo b) {
        if (audio) return sound(b);
        long[] f = ready.peek();
        if (f == null) return INFO_TRY_AGAIN_LATER;
        if (f[0] != 0 && (!told || f[1] != w || f[2] != hh)) {
            told = true;
            w = (int) f[1];
            hh = (int) f[2];
            room(w, hh);
            MediaFormat m = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_RAW, w, hh);
            m.setInteger(MediaFormat.KEY_COLOR_FORMAT, 21);
            m.setInteger("stride", w);
            m.setInteger("slice-height", hh);
            m.setInteger("crop-left", 0);
            m.setInteger("crop-top", 0);
            m.setInteger("crop-right", w - 1);
            m.setInteger("crop-bottom", hh - 1);
            shape = m;
            return INFO_OUTPUT_FORMAT_CHANGED;
        }
        if (buffersChanged) { buffersChanged = false; return INFO_OUTPUT_BUFFERS_CHANGED; }
        for (int i = 0; i < OUTPUTS; i++) {
            Out o = out[i];
            if (o.held) continue;
            ready.poll();
            o.held = true;
            o.frame = f[0];
            o.time = f[3];
            o.flags = f[0] == 0 ? BUFFER_FLAG_END_OF_STREAM : 0;
            o.size = f[0] == 0 ? 0 : w * hh * 3 / 2;
            if (f[0] != 0 && surface == null) {
                byte[] d = Native.videoBytes(f[0]);
                o.data.clear();
                if (d != null) o.data.put(d, 0, Math.min(d.length, o.data.capacity()));
                o.data.position(0).limit(Math.min(o.size, o.data.capacity()));
            }
            b.set(0, surface != null && o.size > 0 ? 1 : o.size, o.time, o.flags);
            notifyAll();
            return i;
        }
        return INFO_TRY_AGAIN_LATER;
    }
    /** The next PCM into a free slot, after the format. */
    private int sound(BufferInfo b) {
        if (!told) {
            told = true;
            MediaFormat m = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_RAW, rate, channels);
            m.setInteger(MediaFormat.KEY_PCM_ENCODING, 2);
            shape = m;
            return INFO_OUTPUT_FORMAT_CHANGED;
        }
        Object[] p = pcm.peek();
        if (p == null) return INFO_TRY_AGAIN_LATER;
        for (int i = 0; i < OUTPUTS; i++) {
            Out o = out[i];
            if (o.held) continue;
            pcm.poll();
            short[] s = (short[]) p[0];
            o.held = true;
            o.frame = 0;
            o.time = (Long) p[1];
            o.flags = (Integer) p[2];
            o.size = Math.min(s.length * 2, o.data.capacity());
            o.data.clear();
            o.data.asShortBuffer().put(s, 0, o.size / 2);
            o.data.position(0).limit(o.size);
            b.set(0, o.size, o.time, o.flags);
            notifyAll();
            return i;
        }
        return INFO_TRY_AGAIN_LATER;
    }
    public synchronized int dequeueOutputBuffer(BufferInfo b, long us) {
        need(started && callback == null);
        long end = us < 0 ? Long.MAX_VALUE : System.nanoTime() + us * 1000;
        while (true) {
            pull();
            int i = output(b);
            if (i != INFO_TRY_AGAIN_LATER) return i;
            long left = end == Long.MAX_VALUE ? 50 : (end - System.nanoTime() + 999_999) / 1_000_000;
            if (left <= 0) return i;
            hold(this, Math.min(50, left));
            if (!started) throw new IllegalStateException();
        }
    }
    public void releaseOutputBuffer(int i, boolean render) { free(i, render, System.nanoTime()); }
    public void releaseOutputBuffer(int i, long nanos) {
        long wait = (nanos - System.nanoTime()) / 1_000_000;
        // Shown when due, but never long after.
        if (wait > 1 && wait < 200) try { Thread.sleep(wait); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        free(i, true, nanos);
    }
    private void free(int i, boolean render, long nanos) {
        int[] px = null;
        long us;
        int x, y;
        Gl.Sink to;
        synchronized (this) {
            need(started);
            if (i < 0 || i >= OUTPUTS || !out[i].held) return;
            Out o = out[i];
            to = surface == null ? null : surface.hostSink();
            if (render && o.frame != 0 && to != null) px = Native.videoPixels(o.frame);
            if (o.frame != 0) Native.videoFree(o.frame);
            o.frame = 0;
            o.held = false;
            us = o.time;
            x = w;
            y = hh;
            notifyAll();
            tell();
        }
        if (px == null || px.length != x * y) return;
        to.frame(px, x, y, nanos);
        OnFrameRenderedListener l = rendered;
        if (l != null) (renderedOn != null ? renderedOn : new Handler(Looper.getMainLooper())).post(() -> l.onFrameRendered(this, us, System.nanoTime()));
    }
    /** Callbacks for what is available now. */
    private void tell() {
        Callback c = callback;
        if (c == null || !started) return;
        int my = epoch;
        for (int i; (i = input()) >= 0; ) { int n = i; on.post(() -> { if (my == epoch && started) c.onInputBufferAvailable(this, n); }); }
        pull();
        while (true) {
            BufferInfo b = new BufferInfo();
            int i = output(b);
            if (i == INFO_TRY_AGAIN_LATER) return;
            if (i == INFO_OUTPUT_FORMAT_CHANGED) { MediaFormat m = shape; on.post(() -> { if (my == epoch && started) c.onOutputFormatChanged(this, m); }); }
            else if (i >= 0) on.post(() -> { if (my == epoch && started) c.onOutputBufferAvailable(this, i, b); });
        }
    }
    public void setCallback(Callback c) { setCallback(c, null); }
    public synchronized void setCallback(Callback c, Handler k) {
        callback = c;
        on = c == null ? null : k != null ? k : new Handler(Looper.myLooper() != null ? Looper.myLooper() : Looper.getMainLooper());
    }
    public void setOnFrameRenderedListener(OnFrameRenderedListener l, Handler k) { rendered = l; renderedOn = k; }
    public MediaFormat getOutputFormat() { if (shape == null) { need(given != null); return given; } return shape; }
    public MediaFormat getOutputFormat(int i) { return getOutputFormat(); }
    public MediaFormat getInputFormat() { return given; }
    public ByteBuffer[] getInputBuffers() { need(started); return in.clone(); }
    public synchronized ByteBuffer[] getOutputBuffers() {
        need(started);
        ByteBuffer[] b = new ByteBuffer[OUTPUTS];
        for (int i = 0; i < OUTPUTS; i++) b[i] = out[i].data;
        return b;
    }
    public synchronized ByteBuffer getInputBuffer(int i) { need(started); if (i < 0 || i >= INPUTS || !used[i]) return null; in[i].clear(); return in[i]; }
    public synchronized ByteBuffer getOutputBuffer(int i) { need(started); return i < 0 || i >= OUTPUTS || !out[i].held || surface != null ? null : out[i].data; }
    public Image getInputImage(int i) { return null; }
    public Image getOutputImage(int i) { return null; }
    public synchronized void setOutputSurface(Surface s) { if (s == null) throw new IllegalArgumentException(); surface = s; }
    public static Surface createPersistentInputSurface() { throw new IllegalStateException(); }
    public Surface createInputSurface() { throw new IllegalStateException(); }
    public void setInputSurface(Surface s) { throw new IllegalStateException(); }
    public void signalEndOfInputStream() { throw new IllegalStateException(); }
    public void setVideoScalingMode(int m) {}
    public void setParameters(Bundle b) {}
}
