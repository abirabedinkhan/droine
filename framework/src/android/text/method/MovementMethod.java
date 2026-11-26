package android.text.method;

import android.text.Spannable;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.TextView;

/** How a TextView moves its cursor and scrolls; Droine's text views do this themselves. */
public interface MovementMethod {
    default void initialize(TextView w, Spannable t) {}
    default boolean onKeyDown(TextView w, Spannable t, int code, KeyEvent e) { return false; }
    default boolean onKeyUp(TextView w, Spannable t, int code, KeyEvent e) { return false; }
    default boolean onKeyOther(TextView w, Spannable t, KeyEvent e) { return false; }
    default void onTakeFocus(TextView w, Spannable t, int direction) {}
    default boolean onTrackballEvent(TextView w, Spannable t, MotionEvent e) { return false; }
    default boolean onTouchEvent(TextView w, Spannable t, MotionEvent e) { return false; }
    default boolean onGenericMotionEvent(TextView w, Spannable t, MotionEvent e) { return false; }
    default boolean canSelectArbitrarily() { return false; }
}
