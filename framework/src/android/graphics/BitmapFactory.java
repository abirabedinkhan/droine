package android.graphics;

import android.content.res.Resources;
import dev.droine.host.Native;
import java.io.IOException;
import java.io.InputStream;

public class BitmapFactory {
    public static class Options { public boolean inJustDecodeBounds, inMutable, inScaled = true; public int inSampleSize = 1, outWidth, outHeight, inDensity, inTargetDensity; public Bitmap.Config inPreferredConfig = Bitmap.Config.ARGB_8888, outConfig; public String outMimeType; public Bitmap inBitmap; public byte[] inTempStorage; public boolean inPremultiplied = true, inDither, inPurgeable, inInputShareable, inPreferQualityOverSpeed, mCancel; public int inScreenDensity; public void requestCancelDecode() { mCancel = true; } }
    public static Bitmap decodeByteArray(byte[] b, int off, int len) { return decodeByteArray(b, off, len, null); }
    /** Bounds come from the header alone, and sampled images are made small before they reach the
     *  heap, so pickers and galleries that ask for small pictures of large photos stay small. */
    public static Bitmap decodeByteArray(byte[] b, int off, int len, Options o) {
        byte[] d = off == 0 && len == b.length ? b : java.util.Arrays.copyOfRange(b, off, off + len);
        int s = o == null ? 1 : Math.max(1, o.inSampleSize);
        if (o != null) {
            o.outMimeType = mime(b, off, len);
            o.outConfig = Bitmap.Config.ARGB_8888;
            if (o.inJustDecodeBounds) {
                int[] wh = Native.imageSize(d);
                if (wh == null) { o.outWidth = o.outHeight = -1; o.outMimeType = null; return null; }
                o.outWidth = Math.max(1, wh[0] / s);
                o.outHeight = Math.max(1, wh[1] / s);
                return null;
            }
        }
        int[] size = new int[2];
        int[] px = Native.decodePixels(d, s, size);
        if (px == null) {
            if (o != null) { o.outWidth = o.outHeight = -1; o.outMimeType = null; }
            return null;
        }
        Bitmap x = Bitmap.wrap(size[0], size[1], px);
        if (o == null) return x;
        o.outWidth = size[0];
        o.outHeight = size[1];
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
            byte[] b = readImage(i, o);
            i.getChannel().position(at);
            return b == null ? null : decodeByteArray(b, 0, b.length, o);
        } catch (IOException e) {
            return null;
        }
    }
    public static Bitmap decodeStream(InputStream i) { return decodeStream(i, null, null); }
    public static Bitmap decodeStream(InputStream i, Rect pad, Options o) {
        try {
            byte[] b = readImage(i, o);
            return b == null ? null : decodeByteArray(b, 0, b.length, o);
        } catch (IOException e) {
            return null;
        }
    }
    /** The whole of a stream that starts like an image, or null after reading only its header:
     *  apps that scan a folder hand videos and other large files to the decoder, and on Android
     *  those come back null without being read into memory. */
    private static byte[] readImage(InputStream i, Options o) throws IOException {
        byte[] head = i.readNBytes(12);
        if (mime(head, 0, head.length) == null) {
            if (o != null) { o.outWidth = o.outHeight = -1; o.outMimeType = null; }
            return null;
        }
        byte[] rest = i.readAllBytes();
        byte[] b = java.util.Arrays.copyOf(head, head.length + rest.length);
        System.arraycopy(rest, 0, b, head.length, rest.length);
        return b;
    }
    public static Bitmap decodeFile(String p) { return decodeFile(p, null); }
    public static Bitmap decodeFile(String p, Options o) { try (InputStream i = new java.io.FileInputStream(p)) { return decodeStream(i, null, o); } catch (IOException e) { return null; } }
    public static Bitmap decodeResource(Resources r, int id) { return decodeResource(r, id, null); }
    /** As on Android, pictures made for another density are scaled to the screen's (unless
     *  inScaled is off): a 64-pixel icon for 640 dpi is 16 pixels at 160. */
    public static Bitmap decodeResource(Resources r, int id, Options o) {
        android.util.TypedValue v = new android.util.TypedValue();
        Bitmap b;
        try (InputStream in = r.openRawResource(id, v)) {
            b = decodeStream(in, null, o);
        } catch (IOException e) {
            return null;
        }
        int from = v.density == 0 ? 160 : v.density;
        int to = o != null && o.inTargetDensity != 0 ? o.inTargetDensity : r.getDisplayMetrics().densityDpi;
        if ((o != null && !o.inScaled) || from >= 0xfffe || from == to || to <= 0) return b;
        float k = to / (float) from;
        if (o != null) {
            o.inDensity = from;
            o.inTargetDensity = to;
            if (o.outWidth > 0) { o.outWidth = Math.max(1, Math.round(o.outWidth * k)); o.outHeight = Math.max(1, Math.round(o.outHeight * k)); }
        }
        if (b == null) return null;
        return Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
    }
}
