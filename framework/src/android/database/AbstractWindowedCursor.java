package android.database;

public abstract class AbstractWindowedCursor extends AbstractCursor {
    protected CursorWindow mWindow;
    @Deprecated public boolean isBlob(int i) { return getType(i) == FIELD_TYPE_BLOB; }
    @Deprecated public boolean isString(int i) { return getType(i) == FIELD_TYPE_STRING; }
    @Deprecated public boolean isLong(int i) { return getType(i) == FIELD_TYPE_INTEGER; }
    @Deprecated public boolean isFloat(int i) { return getType(i) == FIELD_TYPE_FLOAT; }
    @Override public CursorWindow getWindow() { return mWindow; }
    public void setWindow(CursorWindow w) { mWindow = w; }
    public boolean hasWindow() { return mWindow != null; }
    protected void closeWindow() { mWindow = null; }
    protected void clearOrCreateWindow(String n) {}
    @Override protected void onDeactivateOrClose() { super.onDeactivateOrClose(); closeWindow(); }
}
