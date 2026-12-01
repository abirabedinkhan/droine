package android.content;

import android.content.pm.ProviderInfo;
import android.content.res.Configuration;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;

/** In-process provider. Declared providers are created before Application.onCreate. */
public abstract class ContentProvider implements ComponentCallbacks2 {
    private Context ctx;
    private String authority;
    /** Providers by authority, for ContentResolver. */
    private static final java.util.Map<String, ContentProvider> AUTHORITIES = new java.util.concurrent.ConcurrentHashMap<>();
    /** The provider of an authority: an app's own, or Droine's MediaStore for "media". */
    public static ContentProvider forAuthority(String a) {
        if (a == null) return null;
        ContentProvider p = AUTHORITIES.get(a);
        if (p == null && "media".equals(a)) {
            p = new dev.droine.rt.MediaProvider();
            p.ctx = android.app.ActivityStack.appContext();
            p.authority = a;
            p.onCreate();
            ContentProvider was = AUTHORITIES.putIfAbsent(a, p);
            if (was != null) p = was;
        }
        return p;
    }
    public void attachInfo(Context c, ProviderInfo i) {
        if (ctx != null) return;
        ctx = c;
        authority = i.authority;
        if (authority != null) for (String x : authority.split(";")) AUTHORITIES.put(x.trim(), this);
        onCreate();
    }
    public ParcelFileDescriptor openFile(Uri u, String mode) throws java.io.FileNotFoundException { throw new java.io.FileNotFoundException("No files supported by provider at " + u); }
    public ParcelFileDescriptor openFile(Uri u, String mode, android.os.CancellationSignal s) throws java.io.FileNotFoundException { return openFile(u, mode); }
    public android.content.res.AssetFileDescriptor openAssetFile(Uri u, String mode) throws java.io.FileNotFoundException {
        ParcelFileDescriptor f = openFile(u, mode);
        return f == null ? null : new android.content.res.AssetFileDescriptor(f, 0, -1);
    }
    public android.content.res.AssetFileDescriptor openAssetFile(Uri u, String mode, android.os.CancellationSignal s) throws java.io.FileNotFoundException { return openAssetFile(u, mode); }
    public android.content.res.AssetFileDescriptor openTypedAssetFile(Uri u, String mimeFilter, Bundle o) throws java.io.FileNotFoundException { return openAssetFile(u, "r"); }
    public android.content.res.AssetFileDescriptor openTypedAssetFile(Uri u, String mimeFilter, Bundle o, android.os.CancellationSignal s) throws java.io.FileNotFoundException { return openTypedAssetFile(u, mimeFilter, o); }
    public String[] getStreamTypes(Uri u, String mimeFilter) { return null; }
    /** Android turns the arguments of a Bundle query into SQL ones. */
    public Cursor query(Uri u, String[] p, Bundle b, android.os.CancellationSignal c) {
        if (b == null) return query(u, p, null, null, null, c);
        return query(u, p, b.getString("android:query-arg-sql-selection"), b.getStringArray("android:query-arg-sql-selection-args"), b.getString("android:query-arg-sql-sort-order"), c);
    }
    public final String getAuthority() { return authority; }
    public abstract boolean onCreate();
    public abstract Cursor query(Uri u, String[] p, String s, String[] a, String o);
    public Cursor query(Uri u, String[] p, String s, String[] a, String o, android.os.CancellationSignal c) { return query(u, p, s, a, o); }
    public abstract String getType(Uri u);
    public abstract Uri insert(Uri u, ContentValues v);
    public abstract int delete(Uri u, String s, String[] a);
    public abstract int update(Uri u, ContentValues v, String s, String[] a);
    public Bundle call(String m, String a, Bundle e) { return null; }
    public Bundle call(String auth, String m, String a, Bundle e) { return call(m, a, e); }
    public int bulkInsert(Uri u, ContentValues[] v) { for (ContentValues x : v) insert(u, x); return v.length; }
    public final Context getContext() { return ctx; }
    public final Context requireContext() { if (ctx == null) throw new IllegalStateException("Cannot find context from the provider."); return ctx; }
    public final String getCallingPackage() { return ctx.getPackageName(); }
    public void shutdown() {}
    public void onConfigurationChanged(Configuration c) {}
    public void onLowMemory() {}
    public void onTrimMemory(int l) {}
}
