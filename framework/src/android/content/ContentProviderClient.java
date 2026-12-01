package android.content;

import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import java.io.FileNotFoundException;

/** A provider of the app's own, called in process as Android does for local providers. */
public class ContentProviderClient implements AutoCloseable {
    private final ContentResolver resolver;
    private final ContentProvider provider;
    private boolean released;

    ContentProviderClient(ContentResolver r, ContentProvider p) { resolver = r; provider = p; }

    public void setDetectNotResponding(long ms) {}
    public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return provider.query(u, p, s, a, o); }
    public Cursor query(Uri u, String[] p, String s, String[] a, String o, CancellationSignal c) { return provider.query(u, p, s, a, o, c); }
    public Cursor query(Uri u, String[] p, Bundle b, CancellationSignal c) { return provider.query(u, p, b, c); }
    public String getType(Uri u) { return provider.getType(u); }
    public String[] getStreamTypes(Uri u, String f) { return provider.getStreamTypes(u, f); }
    public Uri canonicalize(Uri u) { return u; }
    public Uri uncanonicalize(Uri u) { return u; }
    public boolean refresh(Uri u, Bundle b, CancellationSignal c) { return false; }
    public Uri insert(Uri u, ContentValues v) { return provider.insert(u, v); }
    public Uri insert(Uri u, ContentValues v, Bundle e) { return provider.insert(u, v); }
    public int bulkInsert(Uri u, ContentValues[] v) { return provider.bulkInsert(u, v); }
    public int delete(Uri u, String w, String[] a) { return provider.delete(u, w, a); }
    public int delete(Uri u, Bundle e) { return resolver.delete(u, e); }
    public int update(Uri u, ContentValues v, String w, String[] a) { return provider.update(u, v, w, a); }
    public int update(Uri u, ContentValues v, Bundle e) { return resolver.update(u, v, e); }
    public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException { return resolver.openFileDescriptor(u, mode); }
    public ParcelFileDescriptor openFile(Uri u, String mode, CancellationSignal c) throws FileNotFoundException { return resolver.openFileDescriptor(u, mode, c); }
    public AssetFileDescriptor openAssetFile(Uri u, String mode) throws FileNotFoundException { return resolver.openAssetFileDescriptor(u, mode); }
    public AssetFileDescriptor openAssetFile(Uri u, String mode, CancellationSignal c) throws FileNotFoundException { return resolver.openAssetFileDescriptor(u, mode, c); }
    public AssetFileDescriptor openTypedAssetFileDescriptor(Uri u, String mime, Bundle o) throws FileNotFoundException { return provider.openTypedAssetFile(u, mime, o); }
    public AssetFileDescriptor openTypedAssetFileDescriptor(Uri u, String mime, Bundle o, CancellationSignal c) throws FileNotFoundException { return provider.openTypedAssetFile(u, mime, o, c); }
    public AssetFileDescriptor openTypedAssetFile(Uri u, String mime, Bundle o, CancellationSignal c) throws FileNotFoundException { return provider.openTypedAssetFile(u, mime, o, c); }
    public Bundle call(String m, String a, Bundle e) { return provider.call(m, a, e); }
    public Bundle call(String authority, String m, String a, Bundle e) { return provider.call(authority, m, a, e); }
    public ContentProvider getLocalContentProvider() { return provider; }
    public void close() { released = true; }
    public boolean release() { boolean was = !released; released = true; return was; }
    public static void closeQuietly(ContentProviderClient c) { if (c != null) c.close(); }
    public static void releaseQuietly(ContentProviderClient c) { if (c != null) c.release(); }
}
