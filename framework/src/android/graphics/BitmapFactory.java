package android.graphics;

import android.content.res.Resources;
import dev.droine.host.Native;
import java.io.IOException;
import java.io.InputStream;

public class BitmapFactory {
    public static class Options { public boolean inJustDecodeBounds, inMutable, inScaled = true; public int inSampleSize = 1, outWidth, outHeight, inDensity, inTargetDensity; public Bitmap.Config inPreferredConfig = Bitmap.Config.ARGB_8888, outConfig; public String outMimeType; public Bitmap inBitmap; public byte[] inTempStorage; public boolean inPremultiplied = true, inDither, inPurgeable, inInputShareable, inPreferQualityOverSpeed, mCancel; public int inScreenDensity; public void requestCancelDecode() { mCancel = true; } }
    public static Bitmap decodeByteArray(byte[] b, int off, int len) { int[] d = Native.decodeImage(java.util.Arrays.copyOfRange(b, off, off + len)); return d == null ? null : Bitmap.of(d); }
    public static Bitmap decodeByteArray(byte[] b, int off, int len, Options o) {
        Bitmap x = decodeByteArray(b, off, len);
        if (o != null && x == null) o.outWidth = o.outHeight = -1;
        if (o == null || x == null) return x;
        o.outMimeType = mime(b, off, len);
        o.outConfig = Bitmap.Config.ARGB_8888;
        int s = Math.max(1, o.inSampleSize);
        o.outWidth = Math.max(1, x.getWidth() / s);
        o.outHeight = Math.max(1, x.getHeight() / s);
        if (o.inJustDecodeBounds) return null;
        if (s > 1) x = Bitmap.createScaledBitmap(x, o.outWidth, o.outHeight, true);
        return o.inBitmap == null ? x : x.into(o.inBitmap);
    }
    private static String mime(byte[] b, int off, int len) {
        if (len < 12) return null;
        String s = new String(b, off, 12, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (s.startsWith("ÿØ")) return "image/jpeg";
        if (s.startsWith("PNG")) return "image/png";
        if (s.startsWith("GIF8")) return "image/gif";
        if (s.startsWith("BM")) return "image/bmp";
        return s.startsWith("RIFF") && s.endsWith("WEBP") ? "image/webp" : null;
    }
    public static Bitmap decodeFileDescriptor(java.io.FileDescriptor f) { return decodeFileDescriptor(f, null, null); }
    /** Reads from where the file stands, and returns there. */
    public static Bitmap decodeFileDescriptor(java.io.FileDescriptor f, Rect pad, Options o) {
        try {
            java.io.FileInputStream i = new java.io.FileInputStream(f);
            long at = i.getChannel().position();
            byte[] b = i.readAllBytes();
            i.getChannel().position(at);
            return decodeByteArray(b, 0, b.length, o);
        } catch (IOException e) {
            return null;
        }
    }
    public static Bitmap decodeStream(InputStream i) { return decodeStream(i, null, null); }
    public static Bitmap decodeStream(InputStream i, Rect pad, Options o) { try { byte[] b = i.readAllBytes(); return decodeByteArray(b, 0, b.length, o); } catch (IOException e) { return null; } }
    public static Bitmap decodeFile(String p) { return decodeFile(p, null); }
    public static Bitmap decodeFile(String p, Options o) { try (InputStream i = new java.io.FileInputStream(p)) { return decodeStream(i, null, o); } catch (IOException e) { return null; } }
    public static Bitmap decodeResource(Resources r, int id) { return decodeResource(r, id, null); }
    public static Bitmap decodeResource(Resources r, int id, Options o) { return decodeStream(r.openRawResource(id), null, o); }
}
