package android.graphics.drawable;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlendMode;
import android.graphics.PorterDuff;
import android.net.Uri;
import android.os.Handler;
import android.os.Parcel;
import android.os.Parcelable;

/** An image named by resource, bitmap, bytes or URI, turned into a drawable when needed. */
public final class Icon implements Parcelable {
    public static final int TYPE_BITMAP = 1, TYPE_RESOURCE = 2, TYPE_DATA = 3, TYPE_URI = 4, TYPE_ADAPTIVE_BITMAP = 5, TYPE_URI_ADAPTIVE_BITMAP = 6;

    public interface OnDrawableLoadedListener { void onDrawableLoaded(Drawable d); }

    private final int type;
    private Bitmap bitmap;
    private String pkg, uri;
    private int resId, offset, length;
    private byte[] data;
    private ColorStateList tint;
    private PorterDuff.Mode mode = PorterDuff.Mode.SRC_IN;
    private static final java.util.Map<Integer, Bitmap> PARCELLED = new java.util.concurrent.ConcurrentHashMap<>();

    private Icon(int type) { this.type = type; }

    public static Icon createWithResource(Context c, int id) { if (c == null) throw new IllegalArgumentException("Context must not be null."); return createWithResource(c.getPackageName(), id); }
    public static Icon createWithResource(String pkg, int id) {
        if (pkg == null) throw new IllegalArgumentException("Resource package name must not be null.");
        Icon i = new Icon(TYPE_RESOURCE);
        i.pkg = pkg;
        i.resId = id;
        return i;
    }
    public static Icon createWithBitmap(Bitmap b) { if (b == null) throw new IllegalArgumentException("Bitmap must not be null."); Icon i = new Icon(TYPE_BITMAP); i.bitmap = b; return i; }
    public static Icon createWithAdaptiveBitmap(Bitmap b) { if (b == null) throw new IllegalArgumentException("Bitmap must not be null."); Icon i = new Icon(TYPE_ADAPTIVE_BITMAP); i.bitmap = b; return i; }
    public static Icon createWithData(byte[] d, int off, int len) {
        if (d == null) throw new IllegalArgumentException("Data must not be null.");
        Icon i = new Icon(TYPE_DATA);
        i.data = d; i.offset = off; i.length = len;
        return i;
    }
    public static Icon createWithContentUri(String u) { if (u == null) throw new IllegalArgumentException("Uri must not be null."); Icon i = new Icon(TYPE_URI); i.uri = u; return i; }
    public static Icon createWithContentUri(Uri u) { if (u == null) throw new IllegalArgumentException("Uri must not be null."); return createWithContentUri(u.toString()); }
    public static Icon createWithAdaptiveBitmapContentUri(String u) { if (u == null) throw new IllegalArgumentException("Uri must not be null."); Icon i = new Icon(TYPE_URI_ADAPTIVE_BITMAP); i.uri = u; return i; }
    public static Icon createWithAdaptiveBitmapContentUri(Uri u) { if (u == null) throw new IllegalArgumentException("Uri must not be null."); return createWithAdaptiveBitmapContentUri(u.toString()); }
    public static Icon createWithFilePath(String path) { if (path == null) throw new IllegalArgumentException("Path must not be null."); Icon i = new Icon(TYPE_URI); i.uri = path; return i; }

    public int getType() { return type; }
    private void need(int... types) { for (int t : types) if (t == type) return; throw new IllegalStateException("called on the wrong type of icon: " + type); }
    public int getResId() { need(TYPE_RESOURCE); return resId; }
    public String getResPackage() { need(TYPE_RESOURCE); return pkg; }
    public Uri getUri() { need(TYPE_URI, TYPE_URI_ADAPTIVE_BITMAP); return Uri.parse(uri); }
    public String getUriString() { need(TYPE_URI, TYPE_URI_ADAPTIVE_BITMAP); return uri; }
    public Bitmap getBitmap() { need(TYPE_BITMAP, TYPE_ADAPTIVE_BITMAP); return bitmap; }
    public byte[] getDataBytes() { need(TYPE_DATA); return data; }
    public int getDataOffset() { need(TYPE_DATA); return offset; }
    public int getDataLength() { need(TYPE_DATA); return length; }

    public Icon setTint(int c) { return setTintList(ColorStateList.valueOf(c)); }
    public Icon setTintList(ColorStateList c) { tint = c; return this; }
    public Icon setTintMode(PorterDuff.Mode m) { mode = m; return this; }
    public Icon setTintBlendMode(BlendMode m) { mode = BlendMode.blendModeToPorterDuffMode(m); return this; }
    public boolean hasTint() { return tint != null; }

    public Drawable loadDrawable(Context c) {
        Drawable d = load(c);
        if (d != null && tint != null) { d = d.mutate(); d.setTintList(tint); if (mode != null) d.setTintMode(mode); }
        return d;
    }
    public void loadDrawableAsync(Context c, OnDrawableLoadedListener l, Handler h) {
        Drawable d = loadDrawable(c);
        (h != null ? h : new Handler(c.getMainLooper())).post(() -> l.onDrawableLoaded(d));
    }
    public void loadDrawableAsync(Context c, android.os.Message m) { m.obj = loadDrawable(c); m.sendToTarget(); }

    private Drawable load(Context c) {
        switch (type) {
            case TYPE_BITMAP: case TYPE_ADAPTIVE_BITMAP:
                return new BitmapDrawable(c.getResources(), bitmap);
            case TYPE_RESOURCE:
                try { return c.getResources().getDrawable(resId, c.getTheme()); } catch (RuntimeException e) { return null; }
            case TYPE_DATA: {
                Bitmap b = BitmapFactory.decodeByteArray(data, offset, length);
                return b == null ? null : new BitmapDrawable(c.getResources(), b);
            }
            default: {
                Uri u = Uri.parse(uri);
                String s = u.getScheme();
                try (java.io.InputStream in = s == null || "file".equals(s) ? new java.io.FileInputStream(s == null ? uri : u.getPath()) : c.getContentResolver().openInputStream(u)) {
                    Bitmap b = BitmapFactory.decodeStream(in);
                    return b == null ? null : new BitmapDrawable(c.getResources(), b);
                } catch (java.io.IOException | RuntimeException e) {
                    return null;
                }
            }
        }
    }

    @Override public String toString() {
        return switch (type) {
            case TYPE_BITMAP, TYPE_ADAPTIVE_BITMAP -> "Icon(typ=BITMAP size=" + bitmap.getWidth() + "x" + bitmap.getHeight() + ")";
            case TYPE_RESOURCE -> "Icon(typ=RESOURCE pkg=" + pkg + " id=0x" + Integer.toHexString(resId) + ")";
            case TYPE_DATA -> "Icon(typ=DATA len=" + length + ")";
            default -> "Icon(typ=URI uri=" + uri + ")";
        };
    }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) {
        p.writeInt(type);
        switch (type) {
            // Bitmaps stay in this process; the parcel names them.
            case TYPE_BITMAP, TYPE_ADAPTIVE_BITMAP -> { int k = System.identityHashCode(bitmap); PARCELLED.put(k, bitmap); p.writeInt(k); }
            case TYPE_RESOURCE -> { p.writeString(pkg); p.writeInt(resId); }
            case TYPE_DATA -> { p.writeInt(length); p.writeByteArray(java.util.Arrays.copyOfRange(data, offset, offset + length)); }
            default -> p.writeString(uri);
        }
    }
    public static final Parcelable.Creator<Icon> CREATOR = new Parcelable.Creator<>() {
        public Icon createFromParcel(Parcel in) {
            int t = in.readInt();
            Icon i = new Icon(t);
            switch (t) {
                case TYPE_BITMAP, TYPE_ADAPTIVE_BITMAP -> i.bitmap = PARCELLED.get(in.readInt());
                case TYPE_RESOURCE -> { i.pkg = in.readString(); i.resId = in.readInt(); }
                case TYPE_DATA -> { i.length = in.readInt(); i.data = in.createByteArray(); }
                default -> i.uri = in.readString();
            }
            return i;
        }
        public Icon[] newArray(int n) { return new Icon[n]; }
    };
}
