package android.media;

import android.content.Context;
import android.net.Uri;

/** A sound the user hears as a ringtone. */
public class Ringtone {
    private final Context c;
    private final Uri uri;
    private MediaPlayer p;
    private boolean loop;
    private float volume = 1;
    Ringtone(Context c, Uri u) { this.c = c; uri = u; }
    public String getTitle(Context c) { return uri == null ? "" : String.valueOf(uri.getLastPathSegment()); }
    public void play() {
        stop();
        try {
            p = new MediaPlayer();
            p.setDataSource(c, uri);
            p.setLooping(loop);
            p.setVolume(volume, volume);
            p.prepare();
            p.start();
        } catch (Exception e) {
            android.util.Log.w("Ringtone", "cannot play: " + e);
        }
    }
    public void stop() { if (p != null) p.release(); p = null; }
    public boolean isPlaying() { return p != null && p.isPlaying(); }
    public void setLooping(boolean b) { loop = b; }
    public boolean isLooping() { return loop; }
    public void setVolume(float v) { volume = v; }
    public float getVolume() { return volume; }
    public void setStreamType(int t) {}
    public int getStreamType() { return AudioManager.STREAM_RING; }
    public void setAudioAttributes(AudioAttributes a) {}
    public AudioAttributes getAudioAttributes() { return new AudioAttributes.Builder().build(); }
}
