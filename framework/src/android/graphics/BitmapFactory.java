package android.graphics;

import android.content.res.Resources;
import dev.droine.host.Native;
import java.io.IOException;
import java.io.InputStream;

public class BitmapFactory {
    public static class Options { public boolean inJustDecodeBounds, inMutable, inScaled = true; public int inSampleSize = 1, outWidth, outHeight, inDensity, inTargetDensity; public Bitmap.Config inPreferredConfig; public String outMimeType; }
    public static Bitmap decodeByteArray(byte[] b, int off, int len) { int[] d = Native.decodeImage(java.util.Arrays.copyOfRange(b, off, off + len)); return d == null ? null : Bitmap.of(d); }
    public static Bitmap decodeByteArray(byte[] b, int off, int len, Options o) {
        Bitmap x = decodeByteArray(b, off, len);
        if (o == null || x == null) return x;
        int s = Math.max(1, o.inSampleSize);
        o.outWidth = Math.max(1, x.getWidth() / s);
        o.outHeight = Math.max(1, x.getHeight() / s);
        if (o.inJustDecodeBounds) return null;
        return s == 1 ? x : Bitmap.createScaledBitmap(x, o.outWidth, o.outHeight, true);
    }
    public static Bitmap decodeStream(InputStream i) { return decodeStream(i, null, null); }
    public static Bitmap decodeStream(InputStream i, Rect pad, Options o) { try { byte[] b = i.readAllBytes(); return decodeByteArray(b, 0, b.length, o); } catch (IOException e) { return null; } }
    public static Bitmap decodeFile(String p) { return decodeFile(p, null); }
    public static Bitmap decodeFile(String p, Options o) { try (InputStream i = new java.io.FileInputStream(p)) { return decodeStream(i, null, o); } catch (IOException e) { return null; } }
    public static Bitmap decodeResource(Resources r, int id) { return decodeResource(r, id, null); }
    public static Bitmap decodeResource(Resources r, int id, Options o) { return decodeStream(r.openRawResource(id), null, o); }
}
