package android.text;

public interface Editable extends CharSequence, Appendable {
    Editable replace(int s, int e, CharSequence t);
    Editable insert(int at, CharSequence t);
    Editable delete(int s, int e);
    Editable append(CharSequence t);
    Editable append(CharSequence t, int s, int e);
    Editable append(char c);
    void clear();
    class Factory {
        public static Factory getInstance() { return new Factory(); }
        public Editable newEditable(CharSequence s) { return new SpannableStringBuilder(s); }
    }
}
