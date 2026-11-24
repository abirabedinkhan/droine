package android.content;

import android.content.pm.ProviderInfo;
import android.content.res.Configuration;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/** In-process provider. Declared providers are created before Application.onCreate. */
public abstract class ContentProvider implements ComponentCallbacks2 {
    private Context ctx;
    private String authority;
    public void attachInfo(Context c, ProviderInfo i) { if (ctx != null) return; ctx = c; authority = i.authority; onCreate(); }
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
