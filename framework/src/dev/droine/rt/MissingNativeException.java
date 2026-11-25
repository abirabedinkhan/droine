package dev.droine.rt;

/** Native code called a function that Droine does not provide. */
public class MissingNativeException extends UnsupportedOperationException {
    public MissingNativeException(String m) { super(m); }
}
