package android.util;

/** Settings of the android.util collections, which are copied from AOSP. */
public class UtilConfig {
    /** As for apps that target Android 10 and later: out-of-range reads throw. */
    static boolean sThrowExceptionForUpperArrayOutOfBounds = true;
    public static void setThrowExceptionForUpperArrayOutOfBounds(boolean b) { sThrowExceptionForUpperArrayOutOfBounds = b; }
}
