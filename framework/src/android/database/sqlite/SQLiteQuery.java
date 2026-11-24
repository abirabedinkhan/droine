package android.database.sqlite;

public final class SQLiteQuery extends SQLiteProgram {
    SQLiteQuery(SQLiteDatabase db, String sql, Object[] a) { super(db, sql, a); }
}
