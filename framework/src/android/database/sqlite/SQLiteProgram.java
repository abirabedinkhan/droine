package android.database.sqlite;

public abstract class SQLiteProgram extends SQLiteClosable {
    final SQLiteDatabase db;
    final String sql;
    final Object[] args;
    SQLiteProgram(SQLiteDatabase db, String sql, Object[] a) {
        this.db = db;
        this.sql = sql.trim();
        int n = Sql.compile(db.handle(), this.sql);
        if (a != null && a.length > n) throw new IllegalArgumentException("Too many bind arguments.  " + a.length + " arguments were provided but the statement needs " + n + " arguments.");
        args = new Object[n];
        if (a != null) System.arraycopy(a, 0, args, 0, a.length);
    }
    private void bind(int i, Object v) {
        if (i < 1 || i > args.length) throw new IllegalArgumentException("Cannot bind argument at index " + i + " because the index is out of range.  The statement has " + args.length + " parameters.");
        args[i - 1] = v;
    }
    public void bindNull(int i) { bind(i, null); }
    public void bindLong(int i, long v) { bind(i, v); }
    public void bindDouble(int i, double v) { bind(i, v); }
    public void bindString(int i, String v) { if (v == null) throw new IllegalArgumentException("the bind value at index " + i + " is null"); bind(i, v); }
    public void bindBlob(int i, byte[] v) { if (v == null) throw new IllegalArgumentException("the bind value at index " + i + " is null"); bind(i, v); }
    public void bindAllArgsAsStrings(String[] a) { if (a != null) for (int i = a.length; i > 0; i--) bindString(i, a[i - 1]); }
    public void clearBindings() { java.util.Arrays.fill(args, null); }
    @Override protected void onAllReferencesReleased() {}
    @Override public String toString() { return "SQLiteProgram: " + sql; }
}
