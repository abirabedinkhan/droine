package android.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;
import java.util.ArrayList;
import java.util.List;

/** Content of a notification. Notifications are kept and logged, not yet shown by Windows. */
public class Notification implements Parcelable {
    public static final String EXTRA_TITLE = "android.title", EXTRA_TEXT = "android.text", EXTRA_SUB_TEXT = "android.subText", EXTRA_BIG_TEXT = "android.bigText";
    public long when = System.currentTimeMillis();
    public int icon, iconLevel, number, defaults, flags, priority, color, visibility, ledARGB, ledOnMS, ledOffMS, audioStreamType = -1;
    public PendingIntent contentIntent, deleteIntent, fullScreenIntent;
    public CharSequence tickerText;
    public android.widget.RemoteViews contentView, bigContentView, headsUpContentView, tickerView;
    public Bitmap largeIcon;
    public Uri sound;
    public android.media.AudioAttributes audioAttributes;
    public long[] vibrate;
    public String category;
    public Bundle extras = new Bundle();
    public Action[] actions;
    public Notification publicVersion;
    String channel, group, sort, shortcut;
    int alert, badge;
    long timeout;
    private Icon small, large;

    public Notification() {}
    public Notification(int icon, CharSequence ticker, long when) { this.icon = icon; tickerText = ticker; this.when = when; }
    public Notification(Parcel p) {}
    public String getChannelId() { return channel; }
    public String getGroup() { return group; }
    public String getSortKey() { return sort; }
    public String getShortcutId() { return shortcut; }
    public int getGroupAlertBehavior() { return alert; }
    public int getBadgeIconType() { return badge; }
    public long getTimeoutAfter() { return timeout; }
    public Icon getSmallIcon() { return small; }
    public Icon getLargeIcon() { return large; }
    public int describeContents() { return 0; }
    public void writeToParcel(Parcel p, int f) {}
    @Override public Notification clone() {
        Notification n = new Notification();
        n.when = when; n.icon = icon; n.number = number; n.defaults = defaults; n.flags = flags; n.priority = priority; n.color = color;
        n.contentIntent = contentIntent; n.deleteIntent = deleteIntent; n.tickerText = tickerText; n.extras = new Bundle(extras);
        n.actions = actions; n.channel = channel; n.group = group; n.sort = sort; n.category = category; n.small = small; n.large = large;
        return n;
    }

    public interface Extender { Builder extend(Builder b); }

    public static class Action implements Parcelable {
        public int icon;
        public CharSequence title;
        public PendingIntent actionIntent;
        Bundle extras = new Bundle();
        RemoteInput[] inputs;
        Icon image;
        public Action(int i, CharSequence t, PendingIntent p) { icon = i; title = t; actionIntent = p; }
        public Icon getIcon() { return image; }
        public Bundle getExtras() { return extras; }
        public RemoteInput[] getRemoteInputs() { return inputs; }
        public int describeContents() { return 0; }
        public void writeToParcel(Parcel p, int f) {}
        public static final class Builder {
            private final Action a;
            private final List<RemoteInput> in = new ArrayList<>();
            public Builder(int i, CharSequence t, PendingIntent p) { a = new Action(i, t, p); }
            public Builder(Icon i, CharSequence t, PendingIntent p) { a = new Action(0, t, p); a.image = i; }
            public Builder(Action x) { a = new Action(x.icon, x.title, x.actionIntent); a.image = x.image; }
            public Builder addExtras(Bundle b) { if (b != null) a.extras.putAll(b); return this; }
            public Bundle getExtras() { return a.extras; }
            public Builder addRemoteInput(RemoteInput r) { in.add(r); return this; }
            public Builder setAllowGeneratedReplies(boolean b) { return this; }
            public Builder setAuthenticationRequired(boolean b) { return this; }
            public Builder setContextual(boolean b) { return this; }
            public Builder setSemanticAction(int a) { return this; }
            public Builder extend(Extender e) { return this; }
            public interface Extender { Builder extend(Builder b); }
            public Action build() { a.inputs = in.isEmpty() ? null : in.toArray(new RemoteInput[0]); return a; }
        }
    }

    public abstract static class Style {
        protected Builder mBuilder;
        Bundle data = new Bundle();
        public void setBuilder(Builder b) { if (mBuilder != b) { mBuilder = b; if (b != null) b.setStyle(this); } }
        public Notification build() { return mBuilder.build(); }
        void title(CharSequence c) { data.putCharSequence("android.title.big", c); }
        void summary(CharSequence c) { data.putCharSequence("android.summaryText", c); }
    }
    public static class BigTextStyle extends Style {
        public BigTextStyle() {}
        public BigTextStyle(Builder b) { setBuilder(b); }
        public BigTextStyle setBigContentTitle(CharSequence c) { title(c); return this; }
        public BigTextStyle setSummaryText(CharSequence c) { summary(c); return this; }
        public BigTextStyle bigText(CharSequence c) { data.putCharSequence(EXTRA_BIG_TEXT, c); return this; }
    }
    public static class BigPictureStyle extends Style {
        public BigPictureStyle() {}
        public BigPictureStyle(Builder b) { setBuilder(b); }
        public BigPictureStyle setBigContentTitle(CharSequence c) { title(c); return this; }
        public BigPictureStyle setSummaryText(CharSequence c) { summary(c); return this; }
        public BigPictureStyle bigPicture(Bitmap b) { return this; }
        public BigPictureStyle bigLargeIcon(Bitmap b) { return this; }
    }
    public static class MediaStyle extends Style {
        private android.media.session.MediaSession.Token token;
        private int[] compact;
        public MediaStyle() {}
        public MediaStyle(Builder b) { setBuilder(b); }
        public MediaStyle setMediaSession(android.media.session.MediaSession.Token t) { token = t; if (t != null) data.putParcelable(EXTRA_MEDIA_SESSION, t); return this; }
        public MediaStyle setShowActionsInCompactView(int... a) { compact = a; data.putIntArray(EXTRA_COMPACT_ACTIONS, a); return this; }
        public MediaStyle setRemotePlaybackInfo(CharSequence name, int icon, PendingIntent intent) { return this; }
    }
    public static class DecoratedMediaCustomViewStyle extends MediaStyle {
        public DecoratedMediaCustomViewStyle() {}
    }
    public static class DecoratedCustomViewStyle extends Style {
        public DecoratedCustomViewStyle() {}
    }
    public static final String EXTRA_MEDIA_SESSION = "android.mediaSession", EXTRA_COMPACT_ACTIONS = "android.compactActions";
    public static class InboxStyle extends Style {
        public InboxStyle() {}
        public InboxStyle(Builder b) { setBuilder(b); }
        public InboxStyle setBigContentTitle(CharSequence c) { title(c); return this; }
        public InboxStyle setSummaryText(CharSequence c) { summary(c); return this; }
        public InboxStyle addLine(CharSequence c) { return this; }
    }

    public static class Builder {
        private final Notification n = new Notification();
        private final List<Action> actions = new ArrayList<>();
        private Style style;
        public Builder(Context c) {}
        public Builder(Context c, String channel) { n.channel = channel; }
        private Builder text(String k, CharSequence v) { n.extras.putCharSequence(k, v); return this; }
        private Builder flag(int f, boolean on) { if (on) n.flags |= f; else n.flags &= ~f; return this; }
        public Builder setContentTitle(CharSequence c) { return text(EXTRA_TITLE, c); }
        public Builder setContentText(CharSequence c) { return text(EXTRA_TEXT, c); }
        public Builder setSubText(CharSequence c) { return text(EXTRA_SUB_TEXT, c); }
        public Builder setContentInfo(CharSequence c) { return text("android.infoText", c); }
        public Builder setSmallIcon(int i) { n.icon = i; return this; }
        public Builder setSmallIcon(int i, int l) { n.icon = i; n.iconLevel = l; return this; }
        public Builder setSmallIcon(Icon i) { n.small = i; return this; }
        public Builder setLargeIcon(Bitmap b) { n.largeIcon = b; return this; }
        public Builder setLargeIcon(Icon i) { n.large = i; return this; }
        public Builder setTicker(CharSequence c) { n.tickerText = c; return this; }
        public Builder setTicker(CharSequence c, android.widget.RemoteViews v) { n.tickerText = c; return this; }
        public Builder setShowWhen(boolean b) { n.extras.putBoolean("android.showWhen", b); return this; }
        public Builder setUsesChronometer(boolean b) { n.extras.putBoolean("android.showChronometer", b); return this; }
        public Builder setChronometerCountDown(boolean b) { n.extras.putBoolean("android.chronometerCountDown", b); return this; }
        public Builder setProgress(int max, int progress, boolean indeterminate) { n.extras.putInt("android.progressMax", max); n.extras.putInt("android.progress", progress); n.extras.putBoolean("android.progressIndeterminate", indeterminate); return this; }
        public Builder setSound(Uri u, android.media.AudioAttributes a) { n.sound = u; return this; }
        public Builder setSound(Uri u, int stream) { n.sound = u; return this; }
        public Builder setSettingsText(CharSequence c) { return this; }
        public Builder setForegroundServiceBehavior(int b) { return this; }
        public Builder setAllowSystemGeneratedContextualActions(boolean b) { return this; }
        public Builder addPerson(String p) { return this; }
        public Builder addPerson(Person p) { return this; }
        public Builder setRemoteInputHistory(CharSequence[] h) { return this; }
        public Builder setShortCriticalText(String t) { return this; }
        public Builder setColorized(boolean b) { return this; }
        public Builder setLocusId(android.content.LocusId l) { return this; }
        public Builder setWhen(long w) { n.when = w; return this; }
        public Builder setNumber(int i) { n.number = i; return this; }
        public Builder setContentIntent(PendingIntent p) { n.contentIntent = p; return this; }
        public Builder setDeleteIntent(PendingIntent p) { n.deleteIntent = p; return this; }
        public Builder setFullScreenIntent(PendingIntent p, boolean high) { n.fullScreenIntent = p; return this; }
        public Builder setDefaults(int d) { n.defaults = d; return this; }
        public Builder setPriority(int p) { n.priority = p; return this; }
        public Builder setCategory(String c) { n.category = c; return this; }
        public Builder setColor(int c) { n.color = c; return this; }
        public Builder setVisibility(int v) { n.visibility = v; return this; }
        public Builder setPublicVersion(Notification p) { n.publicVersion = p; return this; }
        public Builder setSound(Uri u) { n.sound = u; return this; }
        public Builder setVibrate(long[] v) { n.vibrate = v; return this; }
        public Builder setLights(int c, int on, int off) { n.ledARGB = c; n.ledOnMS = on; n.ledOffMS = off; return this; }
        public Builder setOngoing(boolean b) { return flag(2, b); }
        public Builder setOnlyAlertOnce(boolean b) { return flag(8, b); }
        public Builder setAutoCancel(boolean b) { return flag(16, b); }
        public Builder setLocalOnly(boolean b) { return flag(256, b); }
        public Builder setGroupSummary(boolean b) { return flag(512, b); }
        public Builder setGroup(String g) { n.group = g; return this; }
        public Builder setSortKey(String k) { n.sort = k; return this; }
        public Builder setShortcutId(String s) { n.shortcut = s; return this; }
        public Builder setChannelId(String c) { n.channel = c; return this; }
        public Builder setGroupAlertBehavior(int b) { n.alert = b; return this; }
        public Builder setBadgeIconType(int b) { n.badge = b; return this; }
        public Builder setTimeoutAfter(long t) { n.timeout = t; return this; }
        public Builder setCustomContentView(android.widget.RemoteViews v) { n.contentView = v; return this; }
        public Builder setContent(android.widget.RemoteViews v) { n.contentView = v; return this; }
        public Builder setCustomBigContentView(android.widget.RemoteViews v) { n.bigContentView = v; return this; }
        public Builder setCustomHeadsUpContentView(android.widget.RemoteViews v) { n.headsUpContentView = v; return this; }
        public Builder setExtras(Bundle b) { if (b != null) n.extras.putAll(b); return this; }
        public Builder addExtras(Bundle b) { if (b != null) n.extras.putAll(b); return this; }
        public Bundle getExtras() { return n.extras; }
        public Builder addAction(int i, CharSequence t, PendingIntent p) { return addAction(new Action(i, t, p)); }
        public Builder addAction(Action a) { if (a != null) actions.add(a); return this; }
        public Builder setActions(Action... a) { actions.clear(); actions.addAll(List.of(a)); return this; }
        public Builder setStyle(Style s) { if (style != s) { style = s; if (s != null) s.setBuilder(this); } return this; }
        public Builder extend(Extender e) { e.extend(this); return this; }
        public Notification getNotification() { return build(); }
        public Notification build() {
            n.actions = actions.isEmpty() ? null : actions.toArray(new Action[0]);
            if (style != null) n.extras.putAll(style.data);
            return n;
        }
    }
}
