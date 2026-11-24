package android.content;

import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.List;

/** No content providers are reachable: queries find nothing and opens fail. */
public class ContentResolver {
    public static final String SCHEME_CONTENT = "content", SCHEME_FILE = "file", SCHEME_ANDROID_RESOURCE = "android.resource";
    private final Context ctx;
    public ContentResolver(Context c) { ctx = c; }
    public final Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    public final Cursor query(Uri u, String[] p, String s, String[] a, String o, android.os.CancellationSignal c) { return null; }
    public final Cursor query(Uri u, String[] p, android.os.Bundle b, android.os.CancellationSignal c) { return null; }
    public final Uri insert(Uri u, ContentValues v) { return null; }
    public final int delete(Uri u, String w, String[] a) { return 0; }
    public final int update(Uri u, ContentValues v, String w, String[] a) { return 0; }
    public final String getType(Uri u) { return null; }
    public final android.os.Bundle call(Uri u, String m, String a, android.os.Bundle e) { return null; }
    public final void registerContentObserver(Uri u, boolean d, ContentObserver o) {}
    public final void unregisterContentObserver(ContentObserver o) {}
    public void notifyChange(Uri u, ContentObserver o) {}
    public List<UriPermission> getPersistedUriPermissions() { return List.of(); }
    public final InputStream openInputStream(Uri u) throws FileNotFoundException {
        if (SCHEME_FILE.equals(u.getScheme())) return new java.io.FileInputStream(u.getPath().replaceFirst("^/([A-Za-z]:)", "$1"));
        throw new FileNotFoundException("no content provider for " + u);
    }
}
