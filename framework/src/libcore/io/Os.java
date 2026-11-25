package libcore.io;

/** The part that AOSP's error messages need. */
public interface Os { String strerror(int errno); }
