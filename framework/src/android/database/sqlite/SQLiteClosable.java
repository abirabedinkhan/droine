package android.database.sqlite;

import java.io.Closeable;

public abstract class SQLiteClosable implements Closeable {
    private int refs = 1;
    protected abstract void onAllReferencesReleased();
    protected void onAllReferencesReleasedFromContainer() { onAllReferencesReleased(); }
    public void acquireReference() { synchronized (this) { if (refs <= 0) throw new IllegalStateException("attempt to re-open an already-closed object: " + this); refs++; } }
    public void releaseReference() { boolean z; synchronized (this) { z = --refs == 0; } if (z) onAllReferencesReleased(); }
    public void close() { releaseReference(); }
}
