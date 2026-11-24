package android.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Remembers channels; notifications themselves are logged and not shown yet. */
public class NotificationManager {
    public static final int IMPORTANCE_NONE = 0, IMPORTANCE_MIN = 1, IMPORTANCE_LOW = 2, IMPORTANCE_DEFAULT = 3, IMPORTANCE_HIGH = 4, IMPORTANCE_MAX = 5, INTERRUPTION_FILTER_ALL = 1;
    private static final Map<String, NotificationChannel> CHANNELS = new LinkedHashMap<>();
    private static final Map<String, NotificationChannelGroup> GROUPS = new LinkedHashMap<>();
    public void createNotificationChannel(NotificationChannel c) { synchronized (CHANNELS) { CHANNELS.putIfAbsent(c.getId(), c); } }
    public void createNotificationChannels(List<NotificationChannel> l) { l.forEach(this::createNotificationChannel); }
    public NotificationChannel getNotificationChannel(String id) { synchronized (CHANNELS) { return CHANNELS.get(id); } }
    public List<NotificationChannel> getNotificationChannels() { synchronized (CHANNELS) { return new ArrayList<>(CHANNELS.values()); } }
    public void deleteNotificationChannel(String id) { synchronized (CHANNELS) { CHANNELS.remove(id); } }
    public void createNotificationChannelGroup(NotificationChannelGroup g) { synchronized (GROUPS) { GROUPS.put(g.getId(), g); } }
    public void createNotificationChannelGroups(List<NotificationChannelGroup> l) { l.forEach(this::createNotificationChannelGroup); }
    public List<NotificationChannelGroup> getNotificationChannelGroups() { synchronized (GROUPS) { return new ArrayList<>(GROUPS.values()); } }
    public void deleteNotificationChannelGroup(String id) { synchronized (GROUPS) { GROUPS.remove(id); } }
    public void notify(int id, Notification n) { notify(null, id, n); }
    public void notify(String tag, int id, Notification n) { android.util.Log.w("droine", "notification " + id + " not shown: not implemented"); }
    public void cancel(int id) {}
    public void cancel(String t, int id) {}
    public void cancelAll() {}
    public boolean areNotificationsEnabled() { return false; }
    public int getImportance() { return IMPORTANCE_DEFAULT; }
    public int getCurrentInterruptionFilter() { return INTERRUPTION_FILTER_ALL; }
    public boolean isNotificationPolicyAccessGranted() { return false; }
    public boolean canUseFullScreenIntent() { return false; }
    public android.service.notification.StatusBarNotification[] getActiveNotifications() { return new android.service.notification.StatusBarNotification[0]; }
}
