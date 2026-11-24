package android.content;

import dev.droine.host.Native;

public class ClipboardManager {
    public void setPrimaryClip(ClipData d) { Native.setClipboard(String.valueOf(d.getItemAt(0).getText())); }
    public ClipData getPrimaryClip() { String s = Native.getClipboard(); return s == null ? null : ClipData.newPlainText("", s); }
    public boolean hasPrimaryClip() { return Native.getClipboard() != null; }
    public void setText(CharSequence t) { Native.setClipboard(t.toString()); }
    public CharSequence getText() { return Native.getClipboard(); }
}
