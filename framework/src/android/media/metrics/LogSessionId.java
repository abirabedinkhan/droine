package android.media.metrics;

public final class LogSessionId {
    public static final LogSessionId LOG_SESSION_ID_NONE = new LogSessionId("");
    private final String id;
    public LogSessionId(String s) { id = java.util.Objects.requireNonNull(s); }
    public String getStringId() { return id; }
    @Override public String toString() { return id; }
    @Override public boolean equals(Object o) { return o instanceof LogSessionId l && l.id.equals(id); }
    @Override public int hashCode() { return id.hashCode(); }
}
