package android.content.res;

import android.util.TypedValue;
import java.util.HashMap;
import java.util.Map;

/** The few framework resources Droine provides itself. Values are Droine's own design. */
final class FrameworkRes {
    private FrameworkRes() {}
    private static final Map<Integer, Integer> COLORS = new HashMap<>();
    static {
        COLORS.put(android.R.color.white, 0xffffffff);
        COLORS.put(android.R.color.black, 0xff000000);
        COLORS.put(android.R.color.transparent, 0);
        COLORS.put(android.R.color.darker_gray, 0xffaaaaaa);
        COLORS.put(android.R.color.holo_red_light, 0xffff4444);
        COLORS.put(android.R.color.holo_red_dark, 0xffcc0000);
        COLORS.put(android.R.color.holo_green_light, 0xff99cc00);
        COLORS.put(android.R.color.holo_green_dark, 0xff669900);
        COLORS.put(android.R.color.holo_blue_light, 0xff33b5e5);
        COLORS.put(android.R.color.holo_blue_dark, 0xff0099cc);
        COLORS.put(android.R.color.holo_orange_light, 0xffffbb33);
        COLORS.put(android.R.color.holo_orange_dark, 0xffff8800);
        COLORS.put(android.R.color.holo_purple, 0xffaa66cc);
    }
    private static final Map<Integer, String> ANIMS = new HashMap<>();
    static {
        String[] i = {"accelerateDecelerateInterpolator", "accelerateInterpolator", "decelerateInterpolator", "anticipateInterpolator", "overshootInterpolator", "anticipateOvershootInterpolator", "bounceInterpolator", "linearInterpolator", "cycleInterpolator"};
        for (int k = 0; k < i.length; k++) ANIMS.put(0x10a0004 + k, i[k]);
        // Material curves; the plain ones are close enough.
        int[] fast = {android.R.interpolator.fast_out_slow_in, android.R.interpolator.fast_out_linear_in, android.R.interpolator.linear_out_slow_in, android.R.interpolator.accelerate_quad, android.R.interpolator.decelerate_quad, android.R.interpolator.accelerate_cubic, android.R.interpolator.decelerate_cubic, android.R.interpolator.accelerate_decelerate, android.R.interpolator.linear, android.R.interpolator.decelerate_quint, android.R.interpolator.accelerate_quint};
        String[] as = {i[0], i[1], i[2], i[1], i[2], i[1], i[2], i[0], i[7], i[2], i[1]};
        for (int k = 0; k < fast.length; k++) ANIMS.put(fast[k], as[k]);
        ANIMS.put(android.R.anim.fade_in, "fade 0 1");
        ANIMS.put(android.R.anim.fade_out, "fade 1 0");
        ANIMS.put(android.R.anim.slide_in_left, "slide -0.5 0 0 1");
        ANIMS.put(android.R.anim.slide_out_right, "slide 0 0.5 1 0");
    }
    private static void str(java.nio.ByteBuffer b, String s) { byte[] u = s.getBytes(java.nio.charset.StandardCharsets.UTF_8); b.putInt(u.length).put(u); }
    private static void attr(java.nio.ByteBuffer b, int id, int type, int data) {
        str(b, "http://schemas.android.com/apk/res/android");
        str(b, "");
        b.putInt(id).put((byte) type).putInt(data);
        str(b, "");
    }
    private static void alpha(java.nio.ByteBuffer b, String from, String to) {
        b.put((byte) 1);
        str(b, "alpha");
        b.putInt(3);
        attr(b, android.R.attr.fromAlpha, TypedValue.TYPE_FLOAT, Float.floatToIntBits(Float.parseFloat(from)));
        attr(b, android.R.attr.toAlpha, TypedValue.TYPE_FLOAT, Float.floatToIntBits(Float.parseFloat(to)));
        attr(b, android.R.attr.duration, TypedValue.TYPE_INT_DEC, 220);
        b.put((byte) 2);
        str(b, "alpha");
    }
    /** Events of a built-in animation or interpolator, as the host writes compiled XML. */
    static byte[] xml(String what) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(2048).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        String[] p = what.split(" ");
        if (p[0].equals("fade")) alpha(b, p[1], p[2]);
        else if (p[0].equals("slide")) {
            b.put((byte) 1);
            str(b, "set");
            b.putInt(0).put((byte) 1);
            str(b, "translate");
            b.putInt(3);
            // Fractions of the parent's width.
            for (int k = 0; k < 2; k++) attr(b, k == 0 ? android.R.attr.fromXDelta : android.R.attr.toXDelta, TypedValue.TYPE_FRACTION, (int) (Float.parseFloat(p[1 + k]) * (1 << 23)) << 8 | 3 << 4 | 1);
            attr(b, android.R.attr.duration, TypedValue.TYPE_INT_DEC, 220);
            b.put((byte) 2);
            str(b, "translate");
            alpha(b, p[3], p[4]);
            b.put((byte) 2);
            str(b, "set");
        } else {
            b.put((byte) 1);
            str(b, what);
            b.putInt(0).put((byte) 2);
            str(b, what);
        }
        return java.util.Arrays.copyOf(b.array(), b.position());
    }
    static Object value(int id) {
        // The gap between cells of a GridLayout.
        if (id == 0x1050120) return new TypedValue(TypedValue.TYPE_DIMENSION, 8 << 8 | 1, null);
        if (id == android.R.integer.config_shortAnimTime) return new TypedValue(TypedValue.TYPE_INT_DEC, 200, null);
        if (id == android.R.integer.config_mediumAnimTime) return new TypedValue(TypedValue.TYPE_INT_DEC, 400, null);
        if (id == android.R.integer.config_longAnimTime) return new TypedValue(TypedValue.TYPE_INT_DEC, 500, null);
        String anim = ANIMS.get(id);
        if (anim != null) return new TypedValue(TypedValue.TYPE_STRING, 0, "droine:" + anim);
        Integer c = COLORS.get(id);
        if (c != null) return color(c);
        if (id == android.R.string.ok) return new TypedValue(3, 0, "OK");
        if (id == android.R.string.cancel) return new TypedValue(3, 0, "Cancel");
        return null;
    }
    private static final Map<Integer, String> STYLES = new HashMap<>();
    static {
        for (java.lang.reflect.Field f : android.R.style.class.getFields()) {
            try { STYLES.put(f.getInt(null), f.getName()); } catch (IllegalAccessException e) { throw new AssertionError(e); }
        }
    }
    private static String style(int id) { return STYLES.getOrDefault(id, ""); }
    static boolean isDark(int id) { return style(id).startsWith("Theme") && !style(id).contains("Light") && !style(id).contains("DayNight"); }
    static boolean hasBar(int id) { String s = style(id); return !s.contains("NoActionBar") && !s.contains("NoTitleBar") && !s.contains("Dialog") && !s.contains("Panel"); }
    private static TypedValue color(int c) { return new TypedValue(TypedValue.TYPE_INT_COLOR_ARGB8, c, null); }
    private static TypedValue dp(int n) { return new TypedValue(TypedValue.TYPE_DIMENSION, n << 8 | TypedValue.COMPLEX_UNIT_DIP, null); }
    private static final int[][] WIDGET_STYLES = {
        {android.R.attr.radioButtonStyle, android.R.style.Widget_CompoundButton_RadioButton},
        {android.R.attr.checkboxStyle, android.R.style.Widget_CompoundButton_CheckBox},
        {android.R.attr.buttonStyle, android.R.style.Widget_Button},
        {android.R.attr.buttonStyleToggle, android.R.style.Widget_Button_Toggle},
        {android.R.attr.editTextStyle, android.R.style.Widget_EditText},
        {android.R.attr.textViewStyle, android.R.style.Widget_TextView},
        {android.R.attr.seekBarStyle, android.R.style.Widget_SeekBar},
        {android.R.attr.ratingBarStyle, android.R.style.Widget_RatingBar},
        {android.R.attr.spinnerStyle, android.R.style.Widget_Spinner},
        {android.R.attr.autoCompleteTextViewStyle, android.R.style.Widget_AutoCompleteTextView},
        {android.R.attr.imageButtonStyle, android.R.style.Widget_ImageButton},
        {android.R.attr.progressBarStyle, android.R.style.Widget_ProgressBar},
    };
    static TypedValue themeAttr(int a, boolean dark) {
        if (a == android.R.attr.colorPrimary) return color(0xff2b5f75);
        if (a == android.R.attr.colorPrimaryDark) return color(0xff1d4352);
        if (a == android.R.attr.colorAccent) return color(0xff1f7a8c);
        if (a == android.R.attr.colorControlNormal) return color(dark ? 0xffb8c0c4 : 0xff5b656a);
        if (a == android.R.attr.textColorPrimary) return color(dark ? 0xfff2f4f5 : 0xff1b2124);
        if (a == android.R.attr.textColorSecondary) return color(dark ? 0xffb8c0c4 : 0xff5b656a);
        if (a == android.R.attr.textColorHint) return color(0xff8a9499);
        if (a == android.R.attr.windowBackground || a == android.R.attr.colorBackground) return color(dark ? 0xff15191b : 0xfffafbfb);
        if (a == android.R.attr.listPreferredItemHeight) return dp(64);
        if (a == android.R.attr.listPreferredItemHeightSmall) return dp(48);
        if (a == android.R.attr.listPreferredItemHeightLarge) return dp(80);
        if (a == android.R.attr.listPreferredItemPaddingLeft || a == android.R.attr.listPreferredItemPaddingRight || a == android.R.attr.listPreferredItemPaddingStart || a == android.R.attr.listPreferredItemPaddingEnd) return dp(16);
        if (a == android.R.attr.actionBarSize) return dp(56);
        if (a == android.R.attr.disabledAlpha) return new TypedValue(TypedValue.TYPE_FLOAT, Float.floatToIntBits(.3f), null);
        // Widget styles of the platform theme. AppCompat points its own at them
        // (radioButtonStyle = ?android:attr/radioButtonStyle); left unresolved, components fall back
        // to their default styles: Material's demand a Material theme and throw.
        for (int[] w : WIDGET_STYLES) if (a == w[0]) return new TypedValue(TypedValue.TYPE_REFERENCE, w[1], null);
        return null;
    }
}
