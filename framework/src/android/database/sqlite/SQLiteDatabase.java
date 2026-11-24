package android.database.sqlite;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.DatabaseErrorHandler;
import android.database.SQLException;
import android.os.CancellationSignal;
import android.util.Log;
import android.util.Pair;
import dev.droine.host.Native;
import java.io.File;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/** One connection per database; transactions hold a lock that other threads wait for. */
public final class SQLiteDatabase extends SQLiteClosable {
    public static final int CONFLICT_NONE = 0, CONFLICT_ROLLBACK = 1, CONFLICT_ABORT = 2, CONFLICT_FAIL = 3, CONFLICT_IGNORE = 4, CONFLICT_REPLACE = 5, OPEN_READWRITE = 0, OPEN_READONLY = 1, NO_LOCALIZED_COLLATORS = 16, CREATE_IF_NECESSARY = 0x10000000,
        ENABLE_WRITE_AHEAD_LOGGING = 0x20000000, MAX_SQL_CACHE_SIZE = 100, SQLITE_MAX_LIKE_PATTERN_LENGTH = 50000;
    private static final String[] CONFLICT = {"", " OR ROLLBACK ", " OR ABORT ", " OR FAIL ", " OR IGNORE ", " OR REPLACE "};
    public interface CursorFactory { Cursor newCursor(SQLiteDatabase db, SQLiteCursorDriver d, String table, SQLiteQuery q); }
    public interface CustomFunction { void callback(String[] a); }
    public static final class OpenParams {
        final int flags; final CursorFactory factory; final DatabaseErrorHandler handler;
        OpenParams(int f, CursorFactory c, DatabaseErrorHandler h) { flags = f; factory = c; handler = h; }
        public int getOpenFlags() { return flags; }
        public static final class Builder {
            private int flags; private CursorFactory factory; private DatabaseErrorHandler handler;
            public Builder() {}
            public Builder(OpenParams p) { flags = p.flags; factory = p.factory; handler = p.handler; }
            public Builder setOpenFlags(int f) { flags = f; return this; }
            public Builder addOpenFlags(int f) { flags |= f; return this; }
            public Builder removeOpenFlags(int f) { flags &= ~f; return this; }
            public Builder setCursorFactory(CursorFactory f) { factory = f; return this; }
            public Builder setErrorHandler(DatabaseErrorHandler h) { handler = h; return this; }
            public Builder setIdleConnectionTimeout(long t) { return this; }
            public Builder setLookasideConfig(int a, int b) { return this; }
            public Builder setJournalMode(String m) { return this; }
            public Builder setSynchronousMode(String m) { return this; }
            public OpenParams build() { return new OpenParams(flags, factory, handler); }
        }
    }
    private record Tx(boolean[] ok, SQLiteTransactionListener l, String savepoint) {}
    private final ReentrantLock lock = new ReentrantLock(true);
    private final ArrayDeque<Tx> tx = new ArrayDeque<>();
    private final String path;
    private final int flags;
    private final CursorFactory factory;
    private volatile long handle;
    private boolean wal, failed;

    private SQLiteDatabase(String p, int f, CursorFactory c) {
        path = p;
        flags = f;
        factory = c;
        handle = Sql.check(Native.sqlOpen(p, f), null).getLong();
        if ((f & ENABLE_WRITE_AHEAD_LOGGING) != 0) enableWriteAheadLogging();
    }
    public static SQLiteDatabase openDatabase(String p, CursorFactory f, int flags) { return openDatabase(p, f, flags, null); }
    public static SQLiteDatabase openDatabase(String p, CursorFactory f, int flags, DatabaseErrorHandler h) {
        try {
            return new SQLiteDatabase(p, flags, f);
        } catch (SQLiteDatabaseCorruptException e) {
            // Android's default handler deletes a corrupt file; keep it under another name instead.
            Log.e("SQLiteDatabase", "corrupt database " + p, e);
            File c = new File(p);
            if (p.equals(":memory:") || !c.renameTo(new File(p + ".corrupt"))) throw e;
            return new SQLiteDatabase(p, flags, f);
        }
    }
    public static SQLiteDatabase openDatabase(File p, OpenParams o) { return openDatabase(p.getPath(), o.factory, o.flags, o.handler); }
    public static SQLiteDatabase openOrCreateDatabase(String p, CursorFactory f) { return openDatabase(p, f, CREATE_IF_NECESSARY); }
    public static SQLiteDatabase openOrCreateDatabase(File p, CursorFactory f) { return openOrCreateDatabase(p.getPath(), f); }
    public static SQLiteDatabase openOrCreateDatabase(String p, CursorFactory f, DatabaseErrorHandler h) { return openDatabase(p, f, CREATE_IF_NECESSARY, h); }
    public static SQLiteDatabase create(CursorFactory f) { return openDatabase(":memory:", f, CREATE_IF_NECESSARY); }
    public static SQLiteDatabase createInMemory(OpenParams o) { return create(o.factory); }
    public static boolean deleteDatabase(File f) { boolean d = f.delete(); for (String s : new String[] {"-journal", "-shm", "-wal"}) d |= new File(f.getPath() + s).delete(); return d; }
    public static int releaseMemory() { return 0; }
    long handle() { long h = handle; if (h == 0) throw new IllegalStateException("attempt to re-open an already-closed object: SQLiteDatabase: " + path); return h; }
    Sql.Rows rows(String sql, Object[] a) { lock.lock(); try { return Sql.query(handle(), sql, a); } finally { lock.unlock(); } }
    Sql.Done run(String sql, Object[] a) { lock.lock(); try { return Sql.run(handle(), sql, a); } finally { lock.unlock(); } }
    @Override protected void onAllReferencesReleased() { lock.lock(); try { long h = handle; handle = 0; if (h != 0) Native.sqlClose(h); } finally { lock.unlock(); } }
    public boolean isOpen() { return handle != 0; }
    public boolean isReadOnly() { return (flags & OPEN_READONLY) != 0; }
    public boolean isInMemoryDatabase() { return path.equals(":memory:"); }
    public final String getPath() { return path; }

    // Transactions.
    public void beginTransaction() { begin("EXCLUSIVE", null); }
    public void beginTransactionNonExclusive() { begin("IMMEDIATE", null); }
    public void beginTransactionReadOnly() { begin("DEFERRED", null); }
    public void beginTransactionWithListener(SQLiteTransactionListener l) { begin("EXCLUSIVE", l); }
    public void beginTransactionWithListenerNonExclusive(SQLiteTransactionListener l) { begin("IMMEDIATE", l); }
    private void begin(String mode, SQLiteTransactionListener l) {
        lock.lock();
        boolean ok = false;
        try {
            if (tx.isEmpty()) { failed = false; Sql.run(handle(), "BEGIN " + mode, null); }
            tx.push(new Tx(new boolean[1], l, null));
            ok = true;
            if (l != null) l.onBegin();
        } finally {
            if (!ok) lock.unlock();
        }
    }
    private Tx top() { if (!lock.isHeldByCurrentThread() || tx.isEmpty()) throw new IllegalStateException("Cannot perform this operation because there is no current transaction."); return tx.peek(); }
    public void setTransactionSuccessful() { Tx t = top(); if (t.ok[0]) throw new IllegalStateException("Cannot perform this operation because the transaction has already been marked successful.  The only thing you can do now is call endTransaction()."); t.ok[0] = true; }
    public void endTransaction() {
        Tx t = top();
        try {
            tx.pop();
            if (!t.ok[0]) failed = true;
            if (t.l != null) { if (t.ok[0]) t.l.onCommit(); else t.l.onRollback(); }
            // An inner failure undoes the whole transaction, as on Android.
            if (tx.isEmpty()) Sql.run(handle(), failed ? "ROLLBACK" : "COMMIT", null);
        } finally {
            lock.unlock();
        }
    }
    public boolean inTransaction() { return lock.isHeldByCurrentThread() && !tx.isEmpty(); }
    public boolean isDbLockedByCurrentThread() { return lock.isHeldByCurrentThread(); }
    public boolean isDbLockedByOtherThreads() { return false; }
    public boolean yieldIfContendedSafely() { return false; }
    public boolean yieldIfContendedSafely(long ms) { return false; }
    public boolean yieldIfContended() { return false; }

    // Statements.
    public void execSQL(String sql) throws SQLException { run(sql, null); }
    public void execSQL(String sql, Object[] a) throws SQLException { if (a == null) throw new IllegalArgumentException("Empty bindArgs"); run(sql, a); }
    public void execPerConnectionSQL(String sql, Object[] a) { run(sql, a); }
    public SQLiteStatement compileStatement(String sql) throws SQLException { return new SQLiteStatement(this, sql, null); }
    public void validateSql(String sql, CancellationSignal c) { Sql.compile(handle(), sql); }
    public Cursor rawQuery(String sql, String[] a) { return rawQueryWithFactory(null, sql, a, null, null); }
    public Cursor rawQuery(String sql, String[] a, CancellationSignal c) { return rawQuery(sql, a); }
    public Cursor rawQueryWithFactory(CursorFactory f, String sql, String[] a, String table) { return rawQueryWithFactory(f, sql, a, table, null); }
    public Cursor rawQueryWithFactory(CursorFactory f, String sql, String[] a, String table, CancellationSignal c) {
        SQLiteQuery q = new SQLiteQuery(this, sql, a);
        CursorFactory use = f != null ? f : factory;
        return use == null ? new SQLiteCursor(null, table, q) : use.newCursor(this, new Driver(q), table, q);
    }
    private record Driver(SQLiteQuery q) implements SQLiteCursorDriver {
        public Cursor query(CursorFactory f, String[] a) { return new SQLiteCursor(this, null, q); }
        public void cursorDeactivated() {}
        public void cursorRequeried(Cursor c) {}
        public void cursorClosed() {}
        public void setBindArguments(String[] a) { q.bindAllArgsAsStrings(a); }
    }
    private static String build(boolean distinct, String t, String[] c, String w, String g, String h, String o, String l) {
        if ((g == null || g.isEmpty()) && h != null && !h.isEmpty()) throw new IllegalArgumentException("HAVING clauses are only permitted when using a groupBy clause");
        StringBuilder s = new StringBuilder("SELECT ").append(distinct ? "DISTINCT " : "").append(c == null || c.length == 0 ? "*" : String.join(", ", c)).append(" FROM ").append(t);
        for (String[] k : new String[][] {{" WHERE ", w}, {" GROUP BY ", g}, {" HAVING ", h}, {" ORDER BY ", o}, {" LIMIT ", l}}) if (k[1] != null && !k[1].isEmpty()) s.append(k[0]).append(k[1]);
        return s.toString();
    }
    public Cursor query(String t, String[] c, String w, String[] a, String g, String h, String o) { return query(false, t, c, w, a, g, h, o, null); }
    public Cursor query(String t, String[] c, String w, String[] a, String g, String h, String o, String l) { return query(false, t, c, w, a, g, h, o, l); }
    public Cursor query(boolean d, String t, String[] c, String w, String[] a, String g, String h, String o, String l) { return rawQuery(build(d, t, c, w, g, h, o, l), a); }
    public Cursor query(boolean d, String t, String[] c, String w, String[] a, String g, String h, String o, String l, CancellationSignal s) { return query(d, t, c, w, a, g, h, o, l); }
    public Cursor queryWithFactory(CursorFactory f, boolean d, String t, String[] c, String w, String[] a, String g, String h, String o, String l) { return rawQueryWithFactory(f, build(d, t, c, w, g, h, o, l), a, t); }
    public Cursor queryWithFactory(CursorFactory f, boolean d, String t, String[] c, String w, String[] a, String g, String h, String o, String l, CancellationSignal s) { return queryWithFactory(f, d, t, c, w, a, g, h, o, l); }
    public long insert(String t, String hack, ContentValues v) { try { return insertWithOnConflict(t, hack, v, CONFLICT_NONE); } catch (SQLException e) { Log.e("SQLiteDatabase", "Error inserting", e); return -1; } }
    public long insertOrThrow(String t, String hack, ContentValues v) throws SQLException { return insertWithOnConflict(t, hack, v, CONFLICT_NONE); }
    public long replace(String t, String hack, ContentValues v) { try { return insertWithOnConflict(t, hack, v, CONFLICT_REPLACE); } catch (SQLException e) { Log.e("SQLiteDatabase", "Error inserting", e); return -1; } }
    public long replaceOrThrow(String t, String hack, ContentValues v) throws SQLException { return insertWithOnConflict(t, hack, v, CONFLICT_REPLACE); }
    public long insertWithOnConflict(String t, String hack, ContentValues v, int mode) {
        StringBuilder s = new StringBuilder("INSERT").append(CONFLICT[mode]).append(" INTO ").append(t).append('(');
        Object[] a = null;
        if (v != null && !v.isEmpty()) {
            a = new Object[v.size()];
            StringBuilder q = new StringBuilder();
            int i = 0;
            for (Map.Entry<String, Object> e : v.valueSet()) { if (i > 0) { s.append(','); q.append(','); } s.append(e.getKey()); q.append('?'); a[i++] = e.getValue(); }
            s.append(") VALUES (").append(q).append(')');
        } else s.append(hack).append(") VALUES (NULL)");
        Sql.Done d = run(s.toString(), a);
        return d.changes() > 0 ? d.rowId() : -1;
    }
    public int update(String t, ContentValues v, String w, String[] a) { return updateWithOnConflict(t, v, w, a, CONFLICT_NONE); }
    public int updateWithOnConflict(String t, ContentValues v, String w, String[] a, int mode) {
        if (v == null || v.isEmpty()) throw new IllegalArgumentException("Empty values");
        StringBuilder s = new StringBuilder("UPDATE ").append(CONFLICT[mode]).append(t).append(" SET ");
        Object[] all = new Object[v.size() + (a == null ? 0 : a.length)];
        int i = 0;
        for (Map.Entry<String, Object> e : v.valueSet()) { s.append(i > 0 ? "," : "").append(e.getKey()).append("=?"); all[i++] = e.getValue(); }
        if (a != null) System.arraycopy(a, 0, all, i, a.length);
        if (w != null && !w.isEmpty()) s.append(" WHERE ").append(w);
        return (int) run(s.toString(), all).changes();
    }
    public int delete(String t, String w, String[] a) { return (int) run("DELETE FROM " + t + (w == null || w.isEmpty() ? "" : " WHERE " + w), a).changes(); }

    // Properties.
    private Object scalar(String sql) { List<Object[]> r = rows(sql, null).rows(); return r.isEmpty() ? null : r.get(0)[0]; }
    private long number(String sql) { return scalar(sql) instanceof Number n ? n.longValue() : 0; }
    public int getVersion() { return (int) number("PRAGMA user_version"); }
    public void setVersion(int v) { execSQL("PRAGMA user_version = " + v); }
    public boolean needUpgrade(int v) { return v > getVersion(); }
    public long getPageSize() { return number("PRAGMA page_size"); }
    public void setPageSize(long n) { execSQL("PRAGMA page_size = " + n); }
    public long getMaximumSize() { return number("PRAGMA max_page_count") * getPageSize(); }
    public long setMaximumSize(long n) { return number("PRAGMA max_page_count = " + n / getPageSize()) * getPageSize(); }
    public void setForeignKeyConstraintsEnabled(boolean b) { execSQL("PRAGMA foreign_keys = " + (b ? 1 : 0)); }
    public boolean enableWriteAheadLogging() { if (isReadOnly() || isInMemoryDatabase()) return false; wal = "wal".equalsIgnoreCase(String.valueOf(scalar("PRAGMA journal_mode = WAL"))); return wal; }
    public void disableWriteAheadLogging() { if (wal) { scalar("PRAGMA journal_mode = DELETE"); wal = false; } }
    public boolean isWriteAheadLoggingEnabled() { return wal; }
    public boolean isDatabaseIntegrityOk() { return "ok".equals(scalar("PRAGMA integrity_check(1)")); }
    public List<Pair<String, String>> getAttachedDbs() { return isOpen() ? List.of(new Pair<>("main", path)) : null; }
    public void setMaxSqlCacheSize(int n) {}
    public void setLocale(Locale l) {}
    public void setLockingEnabled(boolean b) {}
    @Override public String toString() { return "SQLiteDatabase: " + path; }
}
