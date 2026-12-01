package dev.droine.host;

/** Functions implemented by droine-platform (see crates/droine-platform/src/bridge.rs). */
public final class Native {
    private Native() {}
    public static native void log(int prio, String tag, String msg);
    public static native byte[] nextEvent();
    public static native void submit(byte[] displayList);
    public static native void setTitle(String title);
    public static native void quit();
    /** Minimises the window; nothing happens headless. */
    public static native void minimize();
    public static native void putImage(int id, int w, int h, int[] argb);
    /** Draws a display list over the given pixels. */
    public static native void rasterize(byte[] list, int w, int h, int[] argb);
    public static native void freeImage(int id);
    public static native int[] decodeImage(byte[] data);
    /** Width and height from the image's header, without decoding it; null if it is no image. */
    public static native int[] imageSize(byte[] data);
    /** The pixels of the image made {@code sample} times smaller; its size goes to size[0..2]. */
    public static native int[] decodePixels(byte[] data, int sample, int[] size);
    /** The thumbnail Windows has for a file (pictures and videos), about w by h; its size goes to
     *  size[0..2]. Null if there is none. Slow the first time for a file; Windows caches them. */
    public static native int[] thumbnail(String path, int w, int h, int[] size);
    /** Latitude, longitude, altitude (NaN if unknown), accuracy in metres, time in ms; null without a position. Slow. */
    public static native double[] location();
    /** Compiled XML given by the app, flattened as resXml does; null if it does not parse. */
    public static native byte[] xmlOf(byte[] compiled);
    /** Web views (WebView2 windows over the app). webInit sets their data folder; false without a window. */
    public static native boolean webInit(String dataDir);
    public static native void webOpen(int id, int x, int y, int w, int h, boolean visible);
    public static native void webBounds(int id, int x, int y, int w, int h, boolean visible);
    public static native void webUrl(int id, String url);
    public static native void webHtml(int id, String html);
    public static native void webEval(int id, String js, int callback);
    public static native void webClose(int id);
    /** True if Windows shows apps dark. */
    public static native boolean night();
    /** Chooses day or night resources for the whole app. */
    public static native void setNight(boolean on);
    public static native float[] pathOp(float[] a, int[] na, boolean evenA, float[] b, int[] nb, boolean evenB, int op);
    public static native long glContext(long share);
    public static native boolean glCurrent(long c);
    public static native void glDelete(long c);
    public static native long glFunction(String name);
    public static native long glCall(long f, long[] a, int floats);
    public static native long glAddress(java.nio.ByteBuffer b);
    public static native String glText(long p);
    public static native void glSource(int shader, String s);
    public static native void glRead(int w, int h, int[] out);
    public static native boolean videoSupported(String mime);
    public static native long videoOpen(String mime, int w, int h);
    public static native boolean videoSend(long h, byte[] unit, long time);
    public static native boolean videoReceive(long h, long[] frame);
    public static native int[] videoPixels(long frame);
    public static native byte[] videoBytes(long frame);
    public static native void videoFree(long frame);
    public static native int cameraCount();
    public static native long cameraOpen(int w, int h);
    public static native long cameraRead(long c, int w, int h);
    public static native void cameraClose(long c);
    public static native void videoControl(long h, int what);
    /** Audio decoders of Windows (AAC, Opus, FLAC, MP3, ALAC), by MIME type. */
    public static native boolean aacSupported(String mime);
    public static native long aacOpen(String mime, int rate, int channels, byte[] config);
    public static native short[] aacDecode(long h, byte[] unit, long us);
    public static native long aacShape(long h);
    public static native void aacControl(long h, int what);
    public static native long audioOpen(int rate, int channels, int frames);
    public static native int audioWrite(long h, short[] d, int at, int n, boolean block);
    public static native void audioControl(long h, int what);
    public static native long audioPosition(long h, boolean written);
    public static native void audioVolume(long h, float l, float r);
    public static native long micOpen(int rate, int channels);
    public static native int micRead(long h, short[] d, int at, int n, boolean block);
    public static native void micClose(long h);
    public static native short[] decodeSound(byte[] file);
    public static native byte[] encodeImage(int w, int h, int[] px, int format, int quality);
    public static native float[] advances(String text, float size, int flags);
    public static native byte[] resValue(int id);
    public static native String resName(int id);
    public static native int resFind(String type, String name);
    public static native byte[] resXml(String path);
    public static native byte[] readEntry(String path);
    public static native String listEntries(String dir);
    public static native String getClipboard();
    public static native void setClipboard(String text);
    public static native byte[] sqlOpen(String path, int flags);
    public static native void sqlClose(long db);
    public static native byte[] sqlRun(long db, String sql, byte[] args, int mode);
    public static native boolean ask(String title, String message);
}
