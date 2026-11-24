package android.content;

public class ClipData {
    public static class Item {
        private final CharSequence t;
        public Item(CharSequence t) { this.t = t; }
        public CharSequence getText() { return t; }
        public CharSequence coerceToText(Context c) { return t; }
    }
    private final Item item;
    private ClipData(CharSequence t) { item = new Item(t); }
    public static ClipData newPlainText(CharSequence label, CharSequence text) { return new ClipData(text); }
    public int getItemCount() { return 1; }
    public Item getItemAt(int i) { return item; }
}
