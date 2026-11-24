package android.app;

public final class NotificationChannel {
    private final String id;
    private CharSequence name;
    private String desc, group;
    private int importance, color, vis = -1000;
    private boolean lights, vibrate, badge = true;
    private long[] pattern;
    private android.net.Uri sound;
    private android.media.AudioAttributes attrs;
    public NotificationChannel(String id, CharSequence n, int i) { this.id = id; name = n; importance = i; }
    public String getId() { return id; }
    public CharSequence getName() { return name; }
    public void setName(CharSequence n) { name = n; }
    public String getDescription() { return desc; }
    public void setDescription(String d) { desc = d; }
    public int getImportance() { return importance; }
    public void setImportance(int i) { importance = i; }
    public String getGroup() { return group; }
    public void setGroup(String g) { group = g; }
    public void enableLights(boolean b) { lights = b; }
    public boolean shouldShowLights() { return lights; }
    public void enableVibration(boolean b) { vibrate = b; }
    public boolean shouldVibrate() { return vibrate; }
    public void setVibrationPattern(long[] p) { pattern = p; vibrate = p != null && p.length > 0; }
    public long[] getVibrationPattern() { return pattern; }
    public void setLightColor(int c) { color = c; }
    public int getLightColor() { return color; }
    public void setSound(android.net.Uri u, android.media.AudioAttributes a) { sound = u; attrs = a; }
    public android.net.Uri getSound() { return sound; }
    public android.media.AudioAttributes getAudioAttributes() { return attrs; }
    public void setShowBadge(boolean b) { badge = b; }
    public boolean canShowBadge() { return badge; }
    public void setLockscreenVisibility(int v) { vis = v; }
    public int getLockscreenVisibility() { return vis; }
    public void setBypassDnd(boolean b) {}
    public boolean canBypassDnd() { return false; }
    public void setAllowBubbles(boolean b) {}
}
