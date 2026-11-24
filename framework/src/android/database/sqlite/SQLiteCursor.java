package android.database.sqlite;

import android.database.AbstractWindowedCursor;
import android.database.CharArrayBuffer;
import android.database.Cursor;
import android.database.CursorWindow;
import java.util.List;

/** A cursor over rows read in full when first needed. */
public class SQLiteCursor extends AbstractWindowedCursor {
    private final SQLiteQuery query;
    private final SQLiteCursorDriver driver;
    private Sql.Rows rows;
    public SQLiteCursor(SQLiteCursorDriver d, String table, SQLiteQuery q) { driver = d; query = q; }
    public SQLiteCursor(SQLiteDatabase db, SQLiteCursorDriver d, String table, SQLiteQuery q) { this(d, table, q); }
    public SQLiteDatabase getDatabase() { return query.db; }
    private Sql.Rows rows() { if (rows == null) { if (isClosed()) throw new IllegalStateException("attempt to re-open an already-closed object: " + query); rows = query.db.rows(query.sql, query.args); } return rows; }
    private Object at(int i) {
        int p = getPosition();
        if (p < 0 || p >= getCount()) throw new android.database.CursorIndexOutOfBoundsException(p, getCount());
        Object[] r = rows().rows().get(p);
        if (i < 0 || i >= r.length) throw new IllegalStateException("Couldn't read row " + p + ", col " + i + " from CursorWindow.  Make sure the Cursor is initialized correctly before accessing data from it.");
        return r[i];
    }
    @Override public int getCount() { return rows().rows().size(); }
    @Override public String[] getColumnNames() { return rows().columns(); }
    @Override public int getColumnIndex(String n) {
        int dot = n.lastIndexOf('.');
        if (dot >= 0) n = n.substring(dot + 1);
        String[] c = getColumnNames();
        for (int i = 0; i < c.length; i++) if (c[i].equalsIgnoreCase(n)) return i;
        return -1;
    }
    @Override public boolean onMove(int a, int b) { return true; }
    @Override protected void checkPosition() {}
    @Override public String getString(int i) { Object o = at(i); return o == null ? null : o instanceof byte[] b ? new String(b, java.nio.charset.StandardCharsets.UTF_8) : o.toString(); }
    @Override public long getLong(int i) {
        Object o = at(i);
        if (o instanceof Number n) return n.longValue();
        if (o == null) return 0;
        try { return (long) Double.parseDouble(o.toString()); } catch (NumberFormatException e) { return 0; }
    }
    @Override public int getInt(int i) { return (int) getLong(i); }
    @Override public short getShort(int i) { return (short) getLong(i); }
    @Override public double getDouble(int i) {
        Object o = at(i);
        if (o instanceof Number n) return n.doubleValue();
        if (o == null) return 0;
        try { return Double.parseDouble(o.toString()); } catch (NumberFormatException e) { return 0; }
    }
    @Override public float getFloat(int i) { return (float) getDouble(i); }
    @Override public byte[] getBlob(int i) { Object o = at(i); return o == null ? null : o instanceof byte[] b ? b : o.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8); }
    @Override public boolean isNull(int i) { return at(i) == null; }
    @Override public boolean isBlob(int i) { return at(i) instanceof byte[]; }
    @Override public boolean isString(int i) { return at(i) instanceof String; }
    @Override public boolean isLong(int i) { return at(i) instanceof Long; }
    @Override public boolean isFloat(int i) { return at(i) instanceof Double; }
    @Override public int getType(int i) { Object o = at(i); return o == null ? Cursor.FIELD_TYPE_NULL : o instanceof Long ? Cursor.FIELD_TYPE_INTEGER : o instanceof Double ? Cursor.FIELD_TYPE_FLOAT : o instanceof byte[] ? Cursor.FIELD_TYPE_BLOB : Cursor.FIELD_TYPE_STRING; }
    @Override public void copyStringToBuffer(int i, CharArrayBuffer b) { String s = String.valueOf(getString(i)); b.data = s.toCharArray(); b.sizeCopied = b.data.length; }
    @Override public boolean requery() { if (isClosed()) return false; rows = null; moveToPosition(-1); if (driver != null) driver.cursorRequeried(this); return super.requery(); }
    @Override public void close() { super.close(); rows = null; query.close(); if (driver != null) driver.cursorClosed(); }
    @Override public void deactivate() { super.deactivate(); rows = null; }
    @Override public CursorWindow getWindow() { return null; }
    @Override public void setWindow(CursorWindow w) {}
    @Override public boolean hasWindow() { return false; }
    public void setFillWindowForwardOnly(boolean b) {}
    @Override protected void finalize() {}
}
