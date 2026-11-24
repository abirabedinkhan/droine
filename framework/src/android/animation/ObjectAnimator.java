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
        if (target == null) return;
        if (prop != null) { prop.set(target, getAnimatedValue()); return; }
        if (setter == null) return;
        try { setter.invoke(target, getAnimatedValue()); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }
    private android.util.Property<Object, Object> prop;
    @SuppressWarnings({"unchecked", "rawtypes"}) public static <T> ObjectAnimator ofFloat(T t, android.util.Property<T, Float> p, float... v) { ObjectAnimator a = new ObjectAnimator(); a.target = t; a.prop = (android.util.Property) p; a.setFloatValues(v.length == 1 ? new float[] {t == null ? 0 : p.get(t), v[0]} : v); return a; }
    @SuppressWarnings({"unchecked", "rawtypes"}) public static <T> ObjectAnimator ofInt(T t, android.util.Property<T, Integer> p, int... v) { ObjectAnimator a = new ObjectAnimator(); a.target = t; a.prop = (android.util.Property) p; a.setIntValues(v); return a; }
    public static ObjectAnimator ofObject(Object t, String p, TypeEvaluator e, Object... v) { ObjectAnimator a = new ObjectAnimator(); a.target = t; a.setFloatValues(0, 1); a.setEvaluator(e); a.setObjectValues(v); return a; }
    @Override public void setTarget(Object o) { target = o; }
    public Object getTarget() { return target; }
    public void setAutoCancel(boolean b) {}
}
