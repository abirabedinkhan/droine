package android.opengl;

import android.graphics.Bitmap;
import dev.droine.host.Gl;

public final class GLUtils {
    private GLUtils() {}
    public static int getInternalFormat(Bitmap b) { return GLES20.GL_RGBA; }
    public static int getType(Bitmap b) { return GLES20.GL_UNSIGNED_BYTE; }
    /** Bitmaps are uploaded premultiplied, as on Android. */
    public static void texImage2D(int target, int level, Bitmap b, int border) {
        int[] px = b.hostPixels().clone();
        for (int i = 0; i < px.length; i++) {
            int c = px[i], a = c >>> 24;
            if (a != 255) px[i] = a << 24 | (c >>> 16 & 255) * a / 255 << 16 | (c >>> 8 & 255) * a / 255 << 8 | (c & 255) * a / 255;
        }
        if (level == 0) Gl.upload(px, b.getWidth(), b.getHeight());
    }
    public static void texImage2D(int target, int level, int internal, Bitmap b, int border) { texImage2D(target, level, b, border); }
    public static void texImage2D(int target, int level, int internal, Bitmap b, int type, int border) { texImage2D(target, level, b, border); }
    public static void texSubImage2D(int target, int level, int x, int y, Bitmap b) {
        java.nio.ByteBuffer d = java.nio.ByteBuffer.allocateDirect(b.getByteCount()).order(java.nio.ByteOrder.nativeOrder());
        b.copyPixelsToBuffer(d);
        d.rewind();
        GLES20.glTexSubImage2D(target, level, x, y, b.getWidth(), b.getHeight(), GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, d);
    }
    public static String getEGLErrorString(int e) { return "EGL 0x" + Integer.toHexString(e); }
}
