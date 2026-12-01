package android.media.session;

import android.app.PendingIntent;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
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

/** Controls a session of this app; calls reach the session's callback directly. */
public final class MediaController {
    private final Context context;
    private final MediaSession.Token token;
    private final MediaSession session;
    private final TransportControls controls = new TransportControls();

    record Registration(Callback callback, Handler handler) {}

    public MediaController(Context c, MediaSession.Token t) {
        if (c == null) throw new IllegalArgumentException("context shouldn't be null");
        if (t == null) throw new IllegalArgumentException("token shouldn't be null");
        if (t.session == null) throw new IllegalArgumentException("session token " + t.id + " is not of a session in this app");
        context = c;
        token = t;
        session = t.session;
    }

    public TransportControls getTransportControls() { return controls; }
    public boolean dispatchMediaButtonEvent(KeyEvent e) {
        if (e == null) throw new IllegalArgumentException("KeyEvent may not be null");
        return session.dispatchMediaButton(e);
    }
    public PlaybackState getPlaybackState() { return session.state; }
    public MediaMetadata getMetadata() { return session.metadata; }
    public List<MediaSession.QueueItem> getQueue() { return session.queue; }
    public CharSequence getQueueTitle() { return session.queueTitle; }
    public Bundle getExtras() { return session.extras; }
    public int getRatingType() { return session.ratingType; }
    public long getFlags() { return session.flags; }
    public PlaybackInfo getPlaybackInfo() {
        VolumeProvider v = session.volumeProvider;
        if (v != null) return new PlaybackInfo(PlaybackInfo.PLAYBACK_TYPE_REMOTE, v.getVolumeControl(), v.getMaxVolume(), v.getCurrentVolume(), session.attributes, v.getVolumeControlId());
        AudioManager m = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        int max = m == null ? 15 : m.getStreamMaxVolume(AudioManager.STREAM_MUSIC), cur = m == null ? 15 : m.getStreamVolume(AudioManager.STREAM_MUSIC);
        return new PlaybackInfo(PlaybackInfo.PLAYBACK_TYPE_LOCAL, VolumeProvider.VOLUME_CONTROL_ABSOLUTE, max, cur, session.attributes, null);
    }
    public PendingIntent getSessionActivity() { return session.sessionActivity; }
    public MediaSession.Token getSessionToken() { return token; }
    public void setVolumeTo(int value, int flags) {
        VolumeProvider v = session.volumeProvider;
        if (v != null) { session.dispatch(cb -> v.onSetVolumeTo(value)); return; }
        AudioManager m = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (m != null) m.setStreamVolume(AudioManager.STREAM_MUSIC, value, flags);
    }
    public void adjustVolume(int direction, int flags) {
        VolumeProvider v = session.volumeProvider;
        if (v != null) { session.dispatch(cb -> v.onAdjustVolume(direction)); return; }
        AudioManager m = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (m != null) m.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, flags);
    }
    public void registerCallback(Callback cb) { registerCallback(cb, null); }
    public void registerCallback(Callback cb, Handler h) {
        if (cb == null) throw new IllegalArgumentException("callback must not be null");
        if (getHandlerForCallback(cb) != null) return;
        session.listeners.add(new Registration(cb, h != null ? h : new Handler(Looper.myLooper() != null ? Looper.myLooper() : Looper.getMainLooper())));
    }
    public void unregisterCallback(Callback cb) {
        if (cb == null) throw new IllegalArgumentException("callback must not be null");
        session.listeners.removeIf(r -> r.callback() == cb);
    }
    public Handler getHandlerForCallback(Callback cb) {
        for (Registration r : session.listeners) if (r.callback() == cb) return r.handler();
        return null;
    }
    public void sendCommand(String command, Bundle args, ResultReceiver cb) {
        if (command == null || command.isEmpty()) throw new IllegalArgumentException("command cannot be null or empty");
        session.dispatch(c -> c.onCommand(command, args, cb));
    }
    public String getPackageName() { return session.context.getPackageName(); }
    public Bundle getSessionInfo() { return new Bundle(session.sessionInfo); }
    public String getTag() { return session.tag; }
    public boolean controlsSameSession(MediaController c) { return c != null && c.token.equals(token); }

    public final class TransportControls {
        TransportControls() {}
        public void prepare() { session.dispatch(MediaSession.Callback::onPrepare); }
        public void prepareFromMediaId(String id, Bundle e) { session.dispatch(c -> c.onPrepareFromMediaId(id, e)); }
        public void prepareFromSearch(String q, Bundle e) { session.dispatch(c -> c.onPrepareFromSearch(q == null ? "" : q, e)); }
        public void prepareFromUri(Uri u, Bundle e) { session.dispatch(c -> c.onPrepareFromUri(u, e)); }
        public void play() { session.dispatch(MediaSession.Callback::onPlay); }
        public void playFromMediaId(String id, Bundle e) { session.dispatch(c -> c.onPlayFromMediaId(id, e)); }
        public void playFromSearch(String q, Bundle e) { session.dispatch(c -> c.onPlayFromSearch(q == null ? "" : q, e)); }
        public void playFromUri(Uri u, Bundle e) { session.dispatch(c -> c.onPlayFromUri(u, e)); }
        public void skipToQueueItem(long id) { session.dispatch(c -> c.onSkipToQueueItem(id)); }
        public void pause() { session.dispatch(MediaSession.Callback::onPause); }
        public void stop() { session.dispatch(MediaSession.Callback::onStop); }
        public void seekTo(long pos) { session.dispatch(c -> c.onSeekTo(pos)); }
        public void fastForward() { session.dispatch(MediaSession.Callback::onFastForward); }
        public void skipToNext() { session.dispatch(MediaSession.Callback::onSkipToNext); }
        public void rewind() { session.dispatch(MediaSession.Callback::onRewind); }
        public void skipToPrevious() { session.dispatch(MediaSession.Callback::onSkipToPrevious); }
        public void setRating(Rating r) { session.dispatch(c -> c.onSetRating(r)); }
        public void setPlaybackSpeed(float s) {
            if (s == 0) throw new IllegalArgumentException("speed must not be zero");
            session.dispatch(c -> c.onSetPlaybackSpeed(s));
        }
        public void sendCustomAction(PlaybackState.CustomAction a, Bundle e) {
            if (a == null) throw new IllegalArgumentException("CustomAction cannot be null.");
            sendCustomAction(a.getAction(), e);
        }
        public void sendCustomAction(String a, Bundle e) {
            if (a == null || a.isEmpty()) throw new IllegalArgumentException("CustomAction cannot be null.");
            session.dispatch(c -> c.onCustomAction(a, e));
        }
    }

    public abstract static class Callback {
        public Callback() {}
        public void onSessionDestroyed() {}
        public void onSessionEvent(String event, Bundle extras) {}
        public void onPlaybackStateChanged(PlaybackState state) {}
        public void onMetadataChanged(MediaMetadata metadata) {}
        public void onQueueChanged(List<MediaSession.QueueItem> queue) {}
        public void onQueueTitleChanged(CharSequence title) {}
        public void onExtrasChanged(Bundle extras) {}
        public void onAudioInfoChanged(PlaybackInfo info) {}
    }

    public static final class PlaybackInfo implements Parcelable {
        public static final int PLAYBACK_TYPE_LOCAL = 1, PLAYBACK_TYPE_REMOTE = 2;
        private final int type, control, max, current;
        private final AudioAttributes attributes;
        private final String controlId;
        public PlaybackInfo(int type, int control, int max, int current, AudioAttributes a, String id) {
            this.type = type; this.control = control; this.max = max; this.current = current; attributes = a; controlId = id;
        }
        public int getPlaybackType() { return type; }
        public int getVolumeControl() { return control; }
        public int getMaxVolume() { return max; }
        public int getCurrentVolume() { return current; }
        public AudioAttributes getAudioAttributes() { return attributes; }
        public String getVolumeControlId() { return controlId; }
        @Override public String toString() { return "playbackType=" + type + ", volumeControlType=" + control + ", maxVolume=" + max + ", currentVolume=" + current + ", audioAttrs=" + attributes; }
        public int describeContents() { return 0; }
        public void writeToParcel(Parcel p, int f) { p.writeInt(type); p.writeInt(control); p.writeInt(max); p.writeInt(current); p.writeParcelable(attributes, f); p.writeString(controlId); }
        public static final Parcelable.Creator<PlaybackInfo> CREATOR = new Parcelable.Creator<>() {
            public PlaybackInfo createFromParcel(Parcel in) { return new PlaybackInfo(in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readParcelable(null), in.readString()); }
            public PlaybackInfo[] newArray(int n) { return new PlaybackInfo[n]; }
        };
    }
}
