package android.os;

/** Vibrators of the device: a PC has none, and its default vibrator does nothing. */
public class VibratorManager {
    private static final Vibrator NONE = new Vibrator();
    public VibratorManager() {}
    public int[] getVibratorIds() { return new int[0]; }
    public Vibrator getVibrator(int id) { return NONE; }
    public Vibrator getDefaultVibrator() { return NONE; }
    public void vibrate(CombinedVibration v) {}
    public void vibrate(CombinedVibration v, VibrationAttributes a) {}
    public void cancel() {}
    static Vibrator none() { return NONE; }
}
