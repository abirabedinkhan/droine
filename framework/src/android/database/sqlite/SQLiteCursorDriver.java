package android.database.sqlite;

public interface SQLiteCursorDriver {
    android.database.Cursor query(SQLiteDatabase.CursorFactory f, String[] a);
    void cursorDeactivated();
    void cursorRequeried(android.database.Cursor c);
    void cursorClosed();
    void setBindArguments(String[] a);
}
