package android.content;

import android.content.res.AssetFileDescriptor;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/** Content URIs go to the app's own providers by authority, and "media" to Droine's MediaStore.
 *  Providers of other apps do not exist: their queries find nothing and opens fail. */
public class ContentResolver {
    public static final String SCHEME_CONTENT = "content", SCHEME_FILE = "file", SCHEME_ANDROID_RESOURCE = "android.resource";
    public static final String QUERY_ARG_SQL_SELECTION = "android:query-arg-sql-selection", QUERY_ARG_SQL_SELECTION_ARGS = "android:query-arg-sql-selection-args",
        QUERY_ARG_SQL_SORT_ORDER = "android:query-arg-sql-sort-order", QUERY_ARG_LIMIT = "android:query-arg-limit", QUERY_ARG_OFFSET = "android:query-arg-offset",
        QUERY_ARG_SORT_COLUMNS = "android:query-arg-sort-columns", QUERY_ARG_SORT_DIRECTION = "android:query-arg-sort-direction";
    public static final int QUERY_SORT_DIRECTION_ASCENDING = 0, QUERY_SORT_DIRECTION_DESCENDING = 1;
    private final Context ctx;
    public ContentResolver(Context c) { ctx = c; }

    private static ContentProvider provider(Uri u) {
        return u != null && SCHEME_CONTENT.equals(u.getScheme()) ? ContentProvider.forAuthority(u.getAuthority()) : null;
    }
    /** The app's own provider of the URI's authority; null if the app has none, as on Android. */
    public final ContentProviderClient acquireContentProviderClient(Uri u) { ContentProvider p = provider(u); return p == null ? null : new ContentProviderClient(this, p); }
    public final ContentProviderClient acquireContentProviderClient(String authority) { ContentProvider p = ContentProvider.forAuthority(authority); return p == null ? null : new ContentProviderClient(this, p); }
    public final ContentProviderClient acquireUnstableContentProviderClient(Uri u) { return acquireContentProviderClient(u); }
    public final ContentProviderClient acquireUnstableContentProviderClient(String authority) { return acquireContentProviderClient(authority); }
    private static FileNotFoundException none(Uri u) { return new FileNotFoundException("No content provider: " + u); }

    public final Cursor query(Uri u, String[] p, String s, String[] a, String o) { return query(u, p, s, a, o, null); }
    public final Cursor query(Uri u, String[] p, String s, String[] a, String o, CancellationSignal c) {
        ContentProvider v = provider(u);
        return v == null ? null : v.query(u, p, s, a, o, c);
    }
    public final Cursor query(Uri u, String[] p, Bundle b, CancellationSignal c) {
        ContentProvider v = provider(u);
        return v == null ? null : v.query(u, p, b, c);
    }
    public final Uri insert(Uri u, ContentValues v) { ContentProvider p = provider(u); return p == null ? null : p.insert(u, v); }
    public final Uri insert(Uri u, ContentValues v, Bundle e) { return insert(u, v); }
    public final int bulkInsert(Uri u, ContentValues[] v) { ContentProvider p = provider(u); return p == null ? 0 : p.bulkInsert(u, v); }
    public final int delete(Uri u, String w, String[] a) { ContentProvider p = provider(u); return p == null ? 0 : p.delete(u, w, a); }
    public final int delete(Uri u, Bundle e) { return delete(u, e == null ? null : e.getString(QUERY_ARG_SQL_SELECTION), e == null ? null : e.getStringArray(QUERY_ARG_SQL_SELECTION_ARGS)); }
    public final int update(Uri u, ContentValues v, String w, String[] a) { ContentProvider p = provider(u); return p == null ? 0 : p.update(u, v, w, a); }
    public final int update(Uri u, ContentValues v, Bundle e) { return update(u, v, e == null ? null : e.getString(QUERY_ARG_SQL_SELECTION), e == null ? null : e.getStringArray(QUERY_ARG_SQL_SELECTION_ARGS)); }
    public final String getType(Uri u) {
        ContentProvider p = provider(u);
        if (p != null) return p.getType(u);
        if (u != null && SCHEME_FILE.equals(u.getScheme())) { String t = dev.droine.rt.MediaProvider.mime(u.getPath()); return "application/octet-stream".equals(t) ? null : t; }
        return null;
    }
    public String[] getStreamTypes(Uri u, String f) { ContentProvider p = provider(u); return p == null ? null : p.getStreamTypes(u, f); }
    public final Bundle call(Uri u, String m, String a, Bundle e) { ContentProvider p = provider(u); return p == null ? null : p.call(m, a, e); }
    public final Bundle call(String authority, String m, String a, Bundle e) { ContentProvider p = ContentProvider.forAuthority(authority); return p == null ? null : p.call(authority, m, a, e); }
    public final void registerContentObserver(Uri u, boolean d, ContentObserver o) {}
    public final void unregisterContentObserver(ContentObserver o) {}
    public void notifyChange(Uri u, ContentObserver o) {}
    public void notifyChange(Uri u, ContentObserver o, boolean sync) {}
    public void notifyChange(Uri u, ContentObserver o, int flags) {}
    public List<UriPermission> getPersistedUriPermissions() { return List.of(); }
    public void takePersistableUriPermission(Uri u, int f) {}
    public void releasePersistableUriPermission(Uri u, int f) {}

    /** The Windows file of a file: URI ("/C:/x" is "C:/x"). */
    private static File file(Uri u) { return new File(dev.droine.rt.Storage.windows(u.getPath())); }

    public final AssetFileDescriptor openAssetFileDescriptor(Uri u, String mode) throws FileNotFoundException { return openAssetFileDescriptor(u, mode, null); }
    public final AssetFileDescriptor openAssetFileDescriptor(Uri u, String mode, CancellationSignal c) throws FileNotFoundException {
        if (u != null && SCHEME_FILE.equals(u.getScheme())) return new AssetFileDescriptor(ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.parseMode(mode)), 0, -1);
        ContentProvider p = provider(u);
        if (p == null) throw none(u);
        AssetFileDescriptor f = p.openAssetFile(u, mode, c);
        if (f == null) throw new FileNotFoundException("no file for " + u);
        return f;
    }
    public final AssetFileDescriptor openTypedAssetFileDescriptor(Uri u, String mime, Bundle o) throws FileNotFoundException { return openTypedAssetFileDescriptor(u, mime, o, null); }
    public final AssetFileDescriptor openTypedAssetFileDescriptor(Uri u, String mime, Bundle o, CancellationSignal c) throws FileNotFoundException {
        ContentProvider p = provider(u);
        if (p == null) return openAssetFileDescriptor(u, "r");
        AssetFileDescriptor f = p.openTypedAssetFile(u, mime, o, c);
        if (f == null) throw new FileNotFoundException("no file for " + u);
        return f;
    }
    public final ParcelFileDescriptor openFileDescriptor(Uri u, String mode) throws FileNotFoundException { return openFileDescriptor(u, mode, null); }
    public final ParcelFileDescriptor openFileDescriptor(Uri u, String mode, CancellationSignal c) throws FileNotFoundException {
        return openAssetFileDescriptor(u, mode, c).getParcelFileDescriptor();
    }
    public final InputStream openInputStream(Uri u) throws FileNotFoundException {
        if (u == null) throw new NullPointerException("uri");
        if (SCHEME_FILE.equals(u.getScheme())) return new java.io.FileInputStream(file(u));
        try {
            return openAssetFileDescriptor(u, "r").createInputStream();
        } catch (FileNotFoundException e) {
            throw e;
        } catch (IOException e) {
            throw new FileNotFoundException("Unable to create stream: " + e);
        }
    }
    public final OutputStream openOutputStream(Uri u) throws FileNotFoundException { return openOutputStream(u, "w"); }
    public final OutputStream openOutputStream(Uri u, String mode) throws FileNotFoundException {
        if (u == null) throw new NullPointerException("uri");
        if (SCHEME_FILE.equals(u.getScheme())) return new java.io.FileOutputStream(file(u), mode.contains("a"));
        try {
            return openAssetFileDescriptor(u, mode).createOutputStream();
        } catch (FileNotFoundException e) {
            throw e;
        } catch (IOException e) {
            throw new FileNotFoundException("Unable to create stream: " + e);
        }
    }
    /** Largest picture decoded for a thumbnail when Windows has none; galleries list videos too. */
    private static final long THUMBNAIL_BYTES = 64L << 20;
    /** A small picture of a picture or video: the thumbnail Windows has for its file (as File
     *  Explorer shows), else the picture decoded small. Files are never read whole for it. */
    public Bitmap loadThumbnail(Uri u, android.util.Size size, CancellationSignal c) throws IOException {
        if (c != null) c.throwIfCanceled();
        java.io.File f = localFile(u);
        if (f != null) {
            int[] wh = new int[2];
            int[] px = dev.droine.host.Native.thumbnail(f.getPath(), size.getWidth(), size.getHeight(), wh);
            if (px != null) return fit(Bitmap.createBitmap(px, wh[0], wh[1], Bitmap.Config.ARGB_8888), size);
            if (f.length() > THUMBNAIL_BYTES) throw new IOException("no thumbnail for " + u);
        }
        String type = getType(u);
        if (type != null && !type.startsWith("image/")) throw new IOException("no thumbnail for " + u);
        byte[] data;
        try (InputStream in = openInputStream(u)) {
            data = in.readNBytes((int) THUMBNAIL_BYTES + 1);
        }
        if (data.length > THUMBNAIL_BYTES) throw new IOException("no thumbnail for " + u);
        if (c != null) c.throwIfCanceled();
        // Decoded no larger than needed: a photo's thumbnail costs the thumbnail's memory.
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        o.inJustDecodeBounds = false;
        while (o.outWidth / (o.inSampleSize * 2) >= size.getWidth() && o.outHeight / (o.inSampleSize * 2) >= size.getHeight()) o.inSampleSize *= 2;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (b == null) throw new IOException("cannot decode " + u);
        return fit(b, size);
    }
    private static Bitmap fit(Bitmap b, android.util.Size size) {
        float k = Math.min(1f, Math.max(size.getWidth() / (float) b.getWidth(), size.getHeight() / (float) b.getHeight()));
        return k >= 1f ? b : Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
    }
    /** The Windows file behind a file: or media URI; null for other URIs. */
    private static java.io.File localFile(Uri u) {
        if (SCHEME_FILE.equals(u.getScheme())) return file(u);
        if (!SCHEME_CONTENT.equals(u.getScheme()) || !"media".equals(u.getAuthority())) return null;
        String last = u.getLastPathSegment();
        return last != null && last.matches("\\d+") ? dev.droine.rt.MediaProvider.file(Long.parseLong(last)) : null;
    }
}
