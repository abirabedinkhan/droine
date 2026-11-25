package android.media;

import java.util.concurrent.Executor;

/** There is no spatial audio. */
public class Spatializer {
    public static final int SPATIALIZER_IMMERSIVE_LEVEL_OTHER = -1, SPATIALIZER_IMMERSIVE_LEVEL_NONE = 0, SPATIALIZER_IMMERSIVE_LEVEL_MULTICHANNEL = 1;
    public interface OnSpatializerStateChangedListener {
        void onSpatializerEnabledChanged(Spatializer s, boolean on);
        void onSpatializerAvailableChanged(Spatializer s, boolean on);
    }
    Spatializer() {}
    public int getImmersiveAudioLevel() { return SPATIALIZER_IMMERSIVE_LEVEL_NONE; }
    public boolean isAvailable() { return false; }
    public boolean isEnabled() { return false; }
    public boolean isHeadTrackerAvailable() { return false; }
    public boolean canBeSpatialized(AudioAttributes a, AudioFormat f) { return false; }
    public void addOnSpatializerStateChangedListener(Executor e, OnSpatializerStateChangedListener l) {}
    public void removeOnSpatializerStateChangedListener(OnSpatializerStateChangedListener l) {}
}
