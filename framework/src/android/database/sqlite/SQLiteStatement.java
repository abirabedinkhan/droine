package android.database.sqlite;

public final class SQLiteStatement extends SQLiteProgram {
    SQLiteStatement(SQLiteDatabase db, String sql, Object[] a) { super(db, sql, a); }
    public void execute() { db.run(sql, args); }
    public int executeUpdateDelete() { return (int) db.run(sql, args).changes(); }
    public long executeInsert() { Sql.Done d = db.run(sql, args); return d.changes() > 0 ? d.rowId() : -1; }
    private Object one() {
        Sql.Rows r = db.rows(sql, args);
        if (r.rows().isEmpty()) throw new SQLiteDoneException("query returned no row: " + sql);
        return r.rows().get(0)[0];
    }
    public long simpleQueryForLong() { Object o = one(); return o instanceof Number n ? n.longValue() : o == null ? 0 : Long.parseLong(o.toString()); }
    public String simpleQueryForString() { Object o = one(); return o == null ? null : o.toString(); }
    public android.os.ParcelFileDescriptor simpleQueryForBlobFileDescriptor() { throw new dev.droine.rt.UnsupportedError("simpleQueryForBlobFileDescriptor", "not implemented"); }
}
