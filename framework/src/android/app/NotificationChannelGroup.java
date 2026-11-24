package android.app;

public final class NotificationChannelGroup {
    private final String id;
    private final CharSequence name;
    public NotificationChannelGroup(String id, CharSequence n) { this.id = id; name = n; }
    public String getId() { return id; }
    public CharSequence getName() { return name; }
    public void setDescription(String d) {}
    public java.util.List<NotificationChannel> getChannels() { return new java.util.ArrayList<>(); }
}
