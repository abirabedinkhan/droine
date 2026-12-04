package dev.droine.host;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** OpenGL ES: contexts, surfaces and calls to the driver. */
public final class Gl {
    private Gl() {}
    /** Receives pictures, as a window does on Android. */
    public interface Sink {
        /** Takes over the pixels: ARGB, top row first. Any thread. */
        void frame(int[] px, int w, int h, long nanos);
        int width();
        int height();
    }
    /** A context. */
    public static final class Ctx {
        final long h;
        final Map<Surf, Integer> framebuffers = new HashMap<>();
        boolean dead;
        Ctx(long h) { this.h = h; }
    }
    /** A surface: buffers that are shown in a sink when swapped, or only drawn to. */
    public static final class Surf {
        public final Sink sink;
        public int w, h;
        private int color, depth, made;
        public long time;
        public boolean dead;
        /** How native EGL names this surface. */
        final long id = 0x6a_0000_0000L + IDS.incrementAndGet();
        public Surf(Sink s, int w, int h) { sink = s; this.w = Math.max(1, w); this.h = Math.max(1, h); }
    }
    private static final java.util.concurrent.atomic.AtomicLong IDS = new java.util.concurrent.atomic.AtomicLong();
    private static final class Cur { Ctx ctx; Surf draw; Map<Integer, ByteBuffer> kept = new HashMap<>(); }
    private static final ThreadLocal<Cur> CUR = ThreadLocal.withInitial(Cur::new);
    private static final ConcurrentHashMap<String, Long> FN = new ConcurrentHashMap<>();
    private static Boolean works;
    /** True if the PC has a usable OpenGL ES driver. */
    public static synchronized boolean available() {
        if (works == null) {
            long c = Native.glContext(0);
            works = c != 0;
            if (c != 0) Native.glDelete(c);
            else android.util.Log.w("droine", "no OpenGL ES driver");
        }
        return works;
    }
    public static Ctx create(Ctx share) {
        if (!available()) return null;
        long h = Native.glContext(share == null ? 0 : share.h);
        return h == 0 ? null : new Ctx(h);
    }
    public static void destroy(Ctx c) {
        if (c == null || c.dead) return;
        c.dead = true;
        if (CUR.get().ctx != c) Native.glDelete(c.h);
    }
    public static Ctx context() { return CUR.get().ctx; }
    public static Surf surface() { return CUR.get().draw; }
    public static boolean makeCurrent(Ctx c, Surf s) {
        Cur t = CUR.get();
        if (t.ctx != c) {
            Ctx old = t.ctx;
            if (!Native.glCurrent(c == null ? 0 : c.h)) return false;
            if (old != null && old.dead) Native.glDelete(old.h);
        }
        boolean fresh = t.ctx != c || t.draw != s;
        t.ctx = c;
        t.draw = c == null ? null : s;
        if (c != null && s != null && fresh) {
            if (s.sink != null) resize(s);
            call("glBindFramebuffer", 0, 0x8D40, framebuffer(0));
            call("glViewport", 0, 0, 0, s.w, s.h);
            call("glScissor", 0, 0, 0, s.w, s.h);
        }
        if (fresh) tell(t);
        return true;
    }
    /** Native code on this thread shares the context, and asks native EGL what is current. */
    private static void tell(Cur t) {
        Surf s = t.draw;
        dev.droine.rt.NativeBridge.glCurrent(t.ctx == null ? 0 : t.ctx.h, s == null ? 0 : s.id, s == null ? 0 : framebuffer(0), s == null ? 0 : s.w, s == null ? 0 : s.h);
    }
    private static boolean resize(Surf s) {
        int w = s.sink.width(), h = s.sink.height();
        if (w <= 0 || h <= 0 || w == s.w && h == s.h) return false;
        s.w = w;
        s.h = h;
        s.made = 0;
        return true;
    }
    /** The framebuffer that stands for number 0. */
    public static int framebuffer(int n) {
        Cur t = CUR.get();
        Surf s = t.draw;
        if (n != 0 || s == null || t.ctx == null) return n;
        Integer f = t.ctx.framebuffers.get(s);
        if (f != null && s.made != 0) return f;
        if (f == null) { f = gen("glGenFramebuffers"); t.ctx.framebuffers.put(s, f); }
        long before = get(0x8CA7);
        if (s.color == 0) { s.color = gen("glGenRenderbuffers"); s.depth = gen("glGenRenderbuffers"); }
        call("glBindRenderbuffer", 0, 0x8D41, s.color);
        call("glRenderbufferStorage", 0, 0x8D41, 0x8058, s.w, s.h);
        call("glBindRenderbuffer", 0, 0x8D41, s.depth);
        call("glRenderbufferStorage", 0, 0x8D41, 0x88F0, s.w, s.h);
        call("glBindRenderbuffer", 0, 0x8D41, before);
        call("glBindFramebuffer", 0, 0x8D40, f);
        call("glFramebufferRenderbuffer", 0, 0x8D40, 0x8CE0, 0x8D41, s.color);
        call("glFramebufferRenderbuffer", 0, 0x8D40, 0x8D00, 0x8D41, s.depth);
        call("glFramebufferRenderbuffer", 0, 0x8D40, 0x8D20, 0x8D41, s.depth);
        s.made = 1;
        return f;
    }
    public static boolean swap(Surf s) {
        Cur t = CUR.get();
        if (s == null || s.dead || t.draw != s || t.ctx == null) return false;
        if (s.sink == null) return true;
        long bound = get(0x8CA6);
        int f = framebuffer(0);
        call("glBindFramebuffer", 0, 0x8D40, f);
        int[] px = new int[s.w * s.h];
        Native.glRead(s.w, s.h, px);
        s.sink.frame(px, s.w, s.h, s.time != 0 ? s.time : System.nanoTime());
        s.time = 0;
        boolean again = bound == f || bound == 0;
        if (resize(s)) { f = framebuffer(0); tell(t); }
        call("glBindFramebuffer", 0, 0x8D40, again ? f : bound);
        return true;
    }
    private static int gen(String fn) {
        int[] o = new int[1];
        Scratch s = in(o, 0);
        call(fn, 0, 1, s.at);
        s.out(o, 0, true);
        return o[0];
    }
    private static long get(int what) {
        int[] o = new int[1];
        Scratch s = in(o, 0);
        call("glGetIntegerv", 0, what, s.at);
        s.out(o, 0, true);
        return o[0];
    }
    /** Calls a function; nothing happens without a current context, as on Android. */
    public static long call(String fn, int floats, long... a) {
        if (CUR.get().ctx == null) return 0;
        Long f = FN.get(fn);
        if (f == null) {
            f = Native.glFunction(fn);
            FN.put(fn, f);
            if (f == 0) android.util.Log.w("droine", "OpenGL function " + fn + " is missing in the driver");
        }
        return f == 0 ? 0 : Native.glCall(f, a, floats);
    }
    /** External textures are ordinary ones. */
    public static int texture(int target) { return target == 0x8D65 ? 0x0DE1 : target; }
    public static String text(long p) { return Native.glText(p); }
    public static void source(int shader, String s) { if (CUR.get().ctx != null) Native.glSource(shader, s); }
    public static String log(String fn, String size, int object) {
        int[] n = new int[1];
        Scratch s = in(n, 0);
        call(size, 0, object, 0x8B84, s.at);
        s.out(n, 0, true);
        if (n[0] <= 1) return "";
        ByteBuffer b = ByteBuffer.allocateDirect(n[0] + 1).order(ByteOrder.nativeOrder());
        call(fn, 0, object, n[0], 0, Native.glAddress(b));
        return string(b);
    }
    private static String string(ByteBuffer b) {
        byte[] t = new byte[b.capacity()];
        b.get(0, t);
        int n = 0;
        while (n < t.length && t[n] != 0) n++;
        return new String(t, 0, n, StandardCharsets.UTF_8);
    }
    /** glGetActiveAttrib and glGetActiveUniform that return the name. */
    public static String active(String fn, int program, int index, int[] size, int so, int[] type, int to) {
        ByteBuffer b = ByteBuffer.allocateDirect(512).order(ByteOrder.nativeOrder());
        Scratch s = in(size, so), t = in(type, to);
        call(fn, 0, program, index, 511, 0, s.at, t.at, Native.glAddress(b));
        s.out(size, so, true);
        t.out(type, to, true);
        return string(b);
    }
    /** Vertices that stay in the app's memory until the next draw. */
    public static long keep(int index, Buffer b) {
        Scratch s = in(b);
        CUR.get().kept.put(index, s.b);
        return s.at;
    }
    /** Memory that the driver can read for one call. */
    public static final class Scratch {
        ByteBuffer b;
        public long at;
        private boolean copy;
        public void done() { java.lang.ref.Reference.reachabilityFence(b); }
        /** Number 0 in a query of the bound framebuffer. */
        public void surface() {
            Cur t = CUR.get();
            Integer f = t.ctx == null || t.draw == null ? null : t.ctx.framebuffers.get(t.draw);
            if (f != null && b.getInt(0) == f) b.putInt(0, 0);
        }
        public void out(Object a, int off, boolean back) {
            done();
            if (!back || a == null) return;
            b.rewind();
            if (a instanceof int[] x) b.asIntBuffer().get(x, off, x.length - off);
            else if (a instanceof float[] x) b.asFloatBuffer().get(x, off, x.length - off);
            else if (a instanceof byte[] x) b.get(x, off, x.length - off);
            else if (a instanceof long[] x) b.asLongBuffer().get(x, off, x.length - off);
            else if (a instanceof short[] x) b.asShortBuffer().get(x, off, x.length - off);
            else if (a instanceof boolean[] x) for (int i = off; i < x.length; i++) x[i] = b.get(i - off) != 0;
        }
        public void out(Buffer o, boolean back) {
            done();
            if (!back || o == null || !copy) return;
            b.rewind();
            if (o instanceof ByteBuffer x) x.duplicate().put(b.limit(x.remaining()));
            else if (o instanceof java.nio.IntBuffer x) { int[] v = new int[x.remaining()]; b.asIntBuffer().get(v); x.duplicate().put(v); }
            else if (o instanceof java.nio.FloatBuffer x) { float[] v = new float[x.remaining()]; b.asFloatBuffer().get(v); x.duplicate().put(v); }
            else if (o instanceof java.nio.ShortBuffer x) { short[] v = new short[x.remaining()]; b.asShortBuffer().get(v); x.duplicate().put(v); }
        }
    }
    private static Scratch room(int bytes) {
        Scratch s = new Scratch();
        s.b = ByteBuffer.allocateDirect(Math.max(64, bytes)).order(ByteOrder.nativeOrder());
        s.at = Native.glAddress(s.b);
        return s;
    }
    public static Scratch in(Object a, int off) {
        if (a == null) return new Scratch();
        int n = java.lang.reflect.Array.getLength(a) - off;
        if (n < 0) throw new IllegalArgumentException("length - offset < 0");
        Scratch s = room(n * 8);
        if (a instanceof int[] x) s.b.asIntBuffer().put(x, off, n);
        else if (a instanceof float[] x) s.b.asFloatBuffer().put(x, off, n);
        else if (a instanceof byte[] x) s.b.put(0, x, off, n);
        else if (a instanceof long[] x) s.b.asLongBuffer().put(x, off, n);
        else if (a instanceof short[] x) s.b.asShortBuffer().put(x, off, n);
        return s;
    }
    public static Scratch in(String t) {
        byte[] u = t.getBytes(StandardCharsets.UTF_8);
        Scratch s = room(u.length + 1);
        s.b.put(0, u);
        return s;
    }
    public static Scratch in(Buffer o) {
        if (o == null) return new Scratch();
        if (o instanceof ByteBuffer x && x.isDirect()) {
            Scratch s = new Scratch();
            s.b = x;
            s.at = Native.glAddress(x.duplicate().rewind()) + x.position();
            return s;
        }
        // Views of direct memory are copied too: their memory cannot be told from here.
        Scratch s;
        if (o instanceof java.nio.IntBuffer x) { s = room(x.remaining() * 4); s.b.asIntBuffer().put(x.duplicate()); }
        else if (o instanceof java.nio.FloatBuffer x) { s = room(x.remaining() * 4); s.b.asFloatBuffer().put(x.duplicate()); }
        else if (o instanceof java.nio.ShortBuffer x) { s = room(x.remaining() * 2); s.b.asShortBuffer().put(x.duplicate()); }
        else if (o instanceof ByteBuffer x) { s = room(x.remaining()); s.b.put(0, x, x.position(), x.remaining()); }
        else throw new IllegalArgumentException("buffer of " + o.getClass());
        s.copy = true;
        return s;
    }
    /** Fills the bound texture. */
    public static void upload(int[] px, int w, int h) {
        ByteBuffer b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.LITTLE_ENDIAN);
        int[] o = new int[w * h];
        for (int i = 0; i < o.length; i++) { int c = px[i]; o[i] = c & 0xff00ff00 | c >>> 16 & 255 | (c & 255) << 16; }
        b.asIntBuffer().put(o);
        call("glTexImage2D", 0, 0x0DE1, 0, 0x1908, w, h, 0, 0x1908, 0x1401, Native.glAddress(b));
        java.lang.ref.Reference.reachabilityFence(b);
    }
}
