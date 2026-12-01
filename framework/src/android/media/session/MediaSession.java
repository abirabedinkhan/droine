package android.media.session;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.Rating;
import android.media.VolumeProvider;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.ResultReceiver;
import android.view.KeyEvent;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * A media session. There is no system media service to publish it to: controllers made from its
 * token talk to it directly, inside the app.
 */
public final class MediaSession {
    public static final int FLAG_HANDLES_MEDIA_BUTTONS = 1, FLAG_HANDLES_TRANSPORT_CONTROLS = 2, FLAG_EXCLUSIVE_GLOBAL_PRIORITY = 1 << 16;
    public static final int INVALID_UID = -1, INVALID_PID = -1;
    private static final String ACTION_MEDIA_BUTTON = "android.intent.action.MEDIA_BUTTON", EXTRA_KEY_EVENT = "android.intent.extra.KEY_EVENT";

    final Context context;
    final String tag;
    final Bundle sessionInfo;
    private final Token token;
    private final MediaController controller;
    private volatile Callback callback;
    private volatile Handler callbackHandler;
    volatile PendingIntent sessionActivity, mediaButtonReceiver;
    volatile int flags, ratingType;
    volatile boolean active, released;
    volatile PlaybackState state;
    volatile MediaMetadata metadata;
    volatile List<QueueItem> queue;
    volatile CharSequence queueTitle;
    volatile Bundle extras;
    volatile AudioAttributes attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build();
    volatile VolumeProvider volumeProvider;
    final CopyOnWriteArrayList<MediaController.Registration> listeners = new CopyOnWriteArrayList<>();

    public MediaSession(Context c, String tag) { this(c, tag, null); }
    public MediaSession(Context c, String tag, Bundle info) {
        if (c == null) throw new IllegalArgumentException("context cannot be null.");
        if (tag == null || tag.isEmpty()) throw new IllegalArgumentException("tag cannot be null or empty");
        context = c;
        this.tag = tag;
        sessionInfo = info == null ? new Bundle() : new Bundle(info);
        token = new Token(this);
        controller = new MediaController(c, token);
    }

    public void setCallback(Callback cb) { setCallback(cb, null); }
    public void setCallback(Callback cb, Handler h) {
        if (cb != null) cb.session = this;
        callbackHandler = cb == null ? null : h != null ? h : new Handler(Looper.myLooper() != null ? Looper.myLooper() : Looper.getMainLooper());
        callback = cb;
    }
    public void setSessionActivity(PendingIntent pi) { sessionActivity = pi; }
    public void setMediaButtonReceiver(PendingIntent pi) { mediaButtonReceiver = pi; }
    public void setMediaButtonBroadcastReceiver(ComponentName c) {}
    public void setFlags(int f) { flags = f; }
    public void setPlaybackToLocal(AudioAttributes a) { if (a != null) attributes = a; volumeProvider = null; audioChanged(); }
    public void setPlaybackToRemote(VolumeProvider v) { volumeProvider = v; audioChanged(); }
    public void setActive(boolean a) { active = a; }
    public boolean isActive() { return active; }
    public void sendSessionEvent(String event, Bundle extras) {
        if (event == null || event.isEmpty()) throw new IllegalArgumentException("event cannot be null or empty");
        tell(r -> r.callback().onSessionEvent(event, extras));
    }
    public void release() {
        if (released) return;
        released = true;
        active = false;
        tell(r -> r.callback().onSessionDestroyed());
        listeners.clear();
        callback = null;
    }
    public Token getSessionToken() { return token; }
    public MediaController getController() { return controller; }
    public void setPlaybackState(PlaybackState s) { state = s; tell(r -> r.callback().onPlaybackStateChanged(s)); }
    public void setMetadata(MediaMetadata m) { metadata = m; tell(r -> r.callback().onMetadataChanged(m)); }
    public void setQueue(List<QueueItem> q) { List<QueueItem> v = q == null ? null : List.copyOf(q); queue = v; tell(r -> r.callback().onQueueChanged(v)); }
    public void setQueueTitle(CharSequence t) { queueTitle = t; tell(r -> r.callback().onQueueTitleChanged(t)); }
    public void setRatingType(int t) { ratingType = t; }
    public void setExtras(Bundle b) { extras = b; tell(r -> r.callback().onExtrasChanged(b)); }
    public final MediaSessionManager.RemoteUserInfo getCurrentControllerInfo() {
        return new MediaSessionManager.RemoteUserInfo(context.getPackageName(), android.os.Process.myPid(), android.os.Process.myUid());
    }
    public void notifyRemoteVolumeChanged(VolumeProvider v) { if (v != null && v == volumeProvider) audioChanged(); }
    public String getCallingPackage() { return context.getPackageName(); }

    private void audioChanged() { MediaController.PlaybackInfo i = controller.getPlaybackInfo(); tell(r -> r.callback().onAudioInfoChanged(i)); }

    private void tell(Consumer<MediaController.Registration> f) {
        for (MediaController.Registration r : listeners) r.handler().post(() -> f.accept(r));
    }

    /** Runs a command on the session's callback, on its handler. */
    void dispatch(Consumer<Callback> f) {
        Callback cb = callback;
        Handler h = callbackHandler;
        if (cb == null || h == null || released) return;
        h.post(() -> { if (callback == cb) f.accept(cb); });
    }

    boolean dispatchMediaButton(KeyEvent e) {
        if (callback == null || released) return false;
        Intent i = new Intent(ACTION_MEDIA_BUTTON);
        i.putExtra(EXTRA_KEY_EVENT, e);
        dispatch(cb -> cb.onMediaButtonEvent(i));
        return true;
    }

    public abstract static class Callback {
        MediaSession session;
        public Callback() {}
        public void onCommand(String command, Bundle args, ResultReceiver cb) {}
        /** As on Android: play, pause and skip keys become the matching transport calls. */
        public boolean onMediaButtonEvent(Intent i) {
            if (session == null || i == null || !ACTION_MEDIA_BUTTON.equals(i.getAction())) return false;
            KeyEvent e = i.getParcelableExtra(EXTRA_KEY_EVENT);
            if (e == null || e.getAction() != KeyEvent.ACTION_DOWN) return false;
            PlaybackState s = session.state;
            boolean playing = s != null && s.getState() == PlaybackState.STATE_PLAYING;
            switch (e.getKeyCode()) {
                case 126: /* KEYCODE_MEDIA_PLAY */ onPlay(); return true;
                case 127: /* KEYCODE_MEDIA_PAUSE */ onPause(); return true;
                case 87: /* KEYCODE_MEDIA_NEXT */ onSkipToNext(); return true;
                case 88: /* KEYCODE_MEDIA_PREVIOUS */ onSkipToPrevious(); return true;
                case 86: /* KEYCODE_MEDIA_STOP */ onStop(); return true;
                case 90: /* KEYCODE_MEDIA_FAST_FORWARD */ onFastForward(); return true;
                case 89: /* KEYCODE_MEDIA_REWIND */ onRewind(); return true;
                case 85: /* KEYCODE_MEDIA_PLAY_PAUSE */ case 79: /* KEYCODE_HEADSETHOOK */
                    if (playing) onPause(); else onPlay();
                    return true;
                default: return false;
            }
        }
        public void onPrepare() {}
        public void onPrepareFromMediaId(String id, Bundle extras) {}
        public void onPrepareFromSearch(String query, Bundle extras) {}
        public void onPrepareFromUri(Uri uri, Bundle extras) {}
        public void onPlay() {}
        public void onPlayFromSearch(String query, Bundle extras) {}
        public void onPlayFromMediaId(String id, Bundle extras) {}
        public void onPlayFromUri(Uri uri, Bundle extras) {}
        public void onSkipToQueueItem(long id) {}
        public void onPause() {}
        public void onSkipToNext() {}
        public void onSkipToPrevious() {}
        public void onFastForward() {}
        public void onRewind() {}
        public void onStop() {}
        public void onSeekTo(long pos) {}
        public void onSetRating(Rating r) {}
        public void onSetPlaybackSpeed(float speed) {}
        public void onCustomAction(String action, Bundle extras) {}
    }

    /** Names a session. It can only be used inside this app, because there is no other process. */
    public static final class Token implements Parcelable {
        private static final java.util.Map<Integer, MediaSession> LIVE = new java.util.concurrent.ConcurrentHashMap<>();
        private static final java.util.concurrent.atomic.AtomicInteger IDS = new java.util.concurrent.atomic.AtomicInteger(1);
        final MediaSession session;
        final int id;
        Token(MediaSession s) { session = s; id = IDS.getAndIncrement(); LIVE.put(id, s); }
        private Token(int id) { this.id = id; session = LIVE.get(id); }
        public int getUid() { return android.os.Process.myUid(); }
        public int describeContents() { return 0; }
        public void writeToParcel(Parcel p, int f) { p.writeInt(id); }
        @Override public int hashCode() { return id; }
        @Override public boolean equals(Object o) { return o instanceof Token t && t.id == id; }
        @Override public String toString() { return "MediaSession.Token{" + id + "}"; }
        public static final Parcelable.Creator<Token> CREATOR = new Parcelable.Creator<>() {
            public Token createFromParcel(Parcel in) { return new Token(in.readInt()); }
            public Token[] newArray(int n) { return new Token[n]; }
        };
    }

    public static final class QueueItem implements Parcelable {
        public static final int UNKNOWN_ID = -1;
        private final MediaDescription description;
        private final long id;
        public QueueItem(MediaDescription d, long id) {
            if (d == null) throw new IllegalArgumentException("Description cannot be null.");
            if (id == UNKNOWN_ID) throw new IllegalArgumentException("Id cannot be QueueItem.UNKNOWN_ID");
            description = d;
            this.id = id;
        }
        private QueueItem(Parcel in) { description = MediaDescription.CREATOR.createFromParcel(in); id = in.readLong(); }
        public MediaDescription getDescription() { return description; }
        public long getQueueId() { return id; }
        public void writeToParcel(Parcel p, int f) { description.writeToParcel(p, f); p.writeLong(id); }
        public int describeContents() { return 0; }
        @Override public String toString() { return "MediaSession.QueueItem {Description=" + description + ", Id=" + id + " }"; }
        @Override public boolean equals(Object o) { return o instanceof QueueItem q && q.id == id && java.util.Objects.equals(q.description, description); }
        @Override public int hashCode() { return Long.hashCode(id); }
        public static final Parcelable.Creator<QueueItem> CREATOR = new Parcelable.Creator<>() {
            public QueueItem createFromParcel(Parcel in) { return new QueueItem(in); }
            public QueueItem[] newArray(int n) { return new QueueItem[n]; }
        };
    }
}
