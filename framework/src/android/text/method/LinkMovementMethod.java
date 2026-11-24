package android.text.method;

public class LinkMovementMethod implements MovementMethod {
    private static final LinkMovementMethod I = new LinkMovementMethod();
    public static MovementMethod getInstance() { return I; }
}
