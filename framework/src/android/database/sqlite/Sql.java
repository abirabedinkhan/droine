package android.database.sqlite;

import android.database.SQLException;
import dev.droine.host.Native;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Protocol with the host; see crates/droine-platform/src/sql.rs. */
final class Sql {
    record Rows(String[] columns, List<Object[]> rows) {}
    record Done(long changes, long rowId) {}
    private Sql() {}
    static byte[] encode(Object[] args) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ByteBuffer b = ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN);
        if (args != null) for (Object v : args) {
            b.clear();
            if (v == null) { o.write(0); continue; }
            if (v instanceof Double || v instanceof Float) b.put((byte) 2).putDouble(((Number) v).doubleValue());
            else if (v instanceof Number n) b.put((byte) 1).putLong(n.longValue());
            else if (v instanceof Boolean z) b.put((byte) 1).putLong(z ? 1 : 0);
            else {
                byte[] d = v instanceof byte[] x ? x : v.toString().getBytes(StandardCharsets.UTF_8);
                b.put((byte) (v instanceof byte[] ? 4 : 3)).putInt(d.length);
                o.write(b.array(), 0, 5);
                o.writeBytes(d);
                continue;
            }
            o.write(b.array(), 0, 9);
        }
        return o.toByteArray();
    }
    private static byte[] blob(ByteBuffer b) { byte[] d = new byte[b.getInt()]; b.get(d); return d; }
    private static String str(ByteBuffer b) { return new String(blob(b), StandardCharsets.UTF_8); }
    static ByteBuffer check(byte[] r, String sql) {
        ByteBuffer b = ByteBuffer.wrap(r).order(ByteOrder.LITTLE_ENDIAN);
        if (b.get() == 0) return b;
        int code = b.getInt();
        String m = str(b) + " (code " + code + ")" + (sql == null ? "" : ", while executing: " + sql);
        throw switch (code & 255) {
            case 5 -> new SQLiteDatabaseLockedException(m);
            case 6 -> new SQLiteTableLockedException(m);
            case 8 -> new SQLiteReadOnlyDatabaseException(m);
            case 10 -> new SQLiteDiskIOException(m);
            case 11, 26 -> new SQLiteDatabaseCorruptException(m);
            case 13 -> new SQLiteFullException(m);
            case 14 -> new SQLiteCantOpenDatabaseException(m);
            case 19 -> new SQLiteConstraintException(m);
            case 20 -> new SQLiteDatatypeMismatchException(m);
            case 21 -> new SQLiteMisuseException(m);
            default -> new SQLiteException(m);
        };
    }
    static Rows query(long db, String sql, Object[] args) {
        ByteBuffer b = check(Native.sqlRun(db, sql, encode(args), 0), sql);
        String[] c = new String[b.getInt()];
        for (int i = 0; i < c.length; i++) c[i] = str(b);
        List<Object[]> rows = new ArrayList<>();
        while (b.get() != 0) {
            Object[] r = new Object[c.length];
            for (int i = 0; i < c.length; i++) r[i] = switch (b.get()) { case 0 -> null; case 1 -> b.getLong(); case 2 -> b.getDouble(); case 3 -> str(b); default -> blob(b); };
            rows.add(r);
        }
        return new Rows(c, rows);
    }
    static Done run(long db, String sql, Object[] args) { ByteBuffer b = check(Native.sqlRun(db, sql, encode(args), 1), sql); return new Done(b.getLong(), b.getLong()); }
    /** Number of parameters; throws if the statement does not compile. */
    static int compile(long db, String sql) { return check(Native.sqlRun(db, sql, new byte[0], 2), sql).getInt(); }
}
