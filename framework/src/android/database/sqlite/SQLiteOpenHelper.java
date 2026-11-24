package android.database.sqlite;

import android.content.Context;
import android.database.DatabaseErrorHandler;
import java.io.File;

public abstract class SQLiteOpenHelper implements AutoCloseable {
    private final Context ctx;
    private final String name;
    private final int version, minVersion;
    private final SQLiteDatabase.CursorFactory factory;
    private final DatabaseErrorHandler handler;
    private SQLiteDatabase db;
    private boolean init, wal;
    public SQLiteOpenHelper(Context c, String n, SQLiteDatabase.CursorFactory f, int v) { this(c, n, f, v, null); }
    public SQLiteOpenHelper(Context c, String n, SQLiteDatabase.CursorFactory f, int v, DatabaseErrorHandler h) { this(c, n, f, v, 0, h); }
    public SQLiteOpenHelper(Context c, String n, int v, SQLiteDatabase.OpenParams p) { this(c, n, p.factory, v, 0, p.handler); wal = (p.flags & SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING) != 0; }
    public SQLiteOpenHelper(Context c, String n, SQLiteDatabase.CursorFactory f, int v, int min, DatabaseErrorHandler h) {
        if (v < 1) throw new IllegalArgumentException("Version must be >= 1, was " + v);
        ctx = c; name = n; factory = f; version = v; minVersion = min; handler = h;
    }
    public String getDatabaseName() { return name; }
    public void setWriteAheadLoggingEnabled(boolean b) { synchronized (this) { wal = b; if (db != null && db.isOpen()) { if (b) db.enableWriteAheadLogging(); else db.disableWriteAheadLogging(); } } }
    public void setOpenParams(SQLiteDatabase.OpenParams p) {}
    public void setLookasideConfig(int a, int b) {}
    public void setIdleConnectionTimeout(long t) {}
    public SQLiteDatabase getWritableDatabase() { synchronized (this) { return open(); } }
    public SQLiteDatabase getReadableDatabase() { synchronized (this) { return open(); } }
    private SQLiteDatabase open() {
        if (db != null) { if (db.isOpen()) return db; db = null; }
        if (init) throw new IllegalStateException("getDatabase called recursively");
        SQLiteDatabase d = null;
        boolean ok = false;
        try {
            init = true;
            if (name == null) d = SQLiteDatabase.create(factory);
            else {
                // Room and others pass absolute paths.
                File f = new File(name).isAbsolute() ? new File(name) : ctx.getDatabasePath(name);
                if (f.getParentFile() != null) f.getParentFile().mkdirs();
                d = SQLiteDatabase.openDatabase(f.getPath(), factory, SQLiteDatabase.CREATE_IF_NECESSARY | (wal ? SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING : 0), handler);
            }
            onConfigure(d);
            int v = d.getVersion();
            if (v != version) {
                if (v > 0 && v < minVersion) onBeforeDelete(d);
                d.beginTransaction();
                try {
                    if (v == 0) onCreate(d); else if (v > version) onDowngrade(d, v, version); else onUpgrade(d, v, version);
                    d.setVersion(version);
                    d.setTransactionSuccessful();
                } finally {
                    d.endTransaction();
                }
            }
            onOpen(d);
            ok = true;
            return db = d;
        } finally {
            init = false;
            if (d != null && !ok) d.close();
        }
    }
    public synchronized void close() { if (init) throw new IllegalStateException("Closed during initialization"); if (db != null && db.isOpen()) { db.close(); db = null; } }
    public void onConfigure(SQLiteDatabase d) {}
    public void onBeforeDelete(SQLiteDatabase d) {}
    public abstract void onCreate(SQLiteDatabase d);
    public abstract void onUpgrade(SQLiteDatabase d, int a, int b);
    public void onDowngrade(SQLiteDatabase d, int a, int b) { throw new SQLiteException("Can't downgrade database from version " + a + " to " + b); }
    public void onOpen(SQLiteDatabase d) {}
}
