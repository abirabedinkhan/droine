package android.animation;

import java.lang.reflect.Method;

/** Animates a float setter found by name. */
public final class ObjectAnimator extends ValueAnimator {
    private Object target;
    private Method setter;
    private boolean isInt;
    private static ObjectAnimator of(Object t, String p, Class<?> k) {
        ObjectAnimator a = new ObjectAnimator();
        a.target = t;
        a.isInt = k == int.class;
        try {
            a.setter = t.getClass().getMethod("set" + Character.toUpperCase(p.charAt(0)) + p.substring(1), k);
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException("no setter for " + p + " on " + t.getClass().getName());
        }
        return a;
    }
    public static ObjectAnimator ofFloat(Object t, String p, float... v) { ObjectAnimator a = of(t, p, float.class); a.setFloatValues(v); return a; }
    public static ObjectAnimator ofInt(Object t, String p, int... v) { ObjectAnimator a = of(t, p, int.class); a.setIntValues(v); return a; }
    @Override public ObjectAnimator setDuration(long d) { super.setDuration(d); return this; }
    @Override protected void apply() {
        try { setter.invoke(target, getAnimatedValue()); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }
}
