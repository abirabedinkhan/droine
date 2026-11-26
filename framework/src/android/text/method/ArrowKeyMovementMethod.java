package android.text.method;

/** The movement of editable text: arrow keys move the cursor; selection is arbitrary. */
public class ArrowKeyMovementMethod implements MovementMethod {
    private static final ArrowKeyMovementMethod I = new ArrowKeyMovementMethod();
    public static MovementMethod getInstance() { return I; }
    @Override public boolean canSelectArbitrarily() { return true; }
}
