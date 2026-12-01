package javax.microedition.khronos.egl;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The GL object of EGL contexts (GL10 and its companions). Every call that OpenGL ES 2 and 3
 * share with ES 1 (strings, state, clears, textures, draws) goes to {@link android.opengl.GLES20}
 * or {@link android.opengl.GLES30}; ES 1's fixed-function pipeline (matrices, client arrays,
 * lights) is not implemented and throws.
 */
final class Gl10 {
    private Gl10() {}

    private static final Map<Method, Method> TARGETS = new ConcurrentHashMap<>();
    private static final Method NONE;
    static {
        try {
            NONE = Object.class.getMethod("hashCode");
        } catch (NoSuchMethodException e) {
            throw new AssertionError(e);
        }
    }
    private static volatile Object instance;

    /** The shared GL object. */
    static Object get() {
        Object o = instance;
        if (o != null) return o;
        java.util.List<Class<?>> faces = new java.util.ArrayList<>();
        for (String n : new String[] {"GL10", "GL10Ext", "GL11", "GL11Ext", "GL11ExtensionPack"}) {
            try {
                faces.add(Class.forName("javax.microedition.khronos.opengles." + n));
            } catch (ClassNotFoundException e) {
                // Not in this framework build.
            }
        }
        o = Proxy.newProxyInstance(Gl10.class.getClassLoader(), faces.toArray(new Class<?>[0]), (p, m, args) -> {
            switch (m.getName()) {
                case "hashCode": if (m.getParameterCount() == 0) return System.identityHashCode(p); break;
                case "equals": if (m.getParameterCount() == 1) return p == args[0]; break;
                case "toString": if (m.getParameterCount() == 0) return "GL10"; break;
                default: break;
            }
            Method t = TARGETS.computeIfAbsent(m, Gl10::target);
            if (t == NONE) {
                throw new dev.droine.rt.UnsupportedError("GL10." + m.getName(), "OpenGL ES 1 fixed-function calls are not implemented");
            }
            try {
                return t.invoke(null, args);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause();
            }
        });
        instance = o;
        return o;
    }

    private static Method target(Method m) {
        for (Class<?> c : new Class<?>[] {android.opengl.GLES20.class, android.opengl.GLES30.class}) {
            try {
                Method t = c.getMethod(m.getName(), m.getParameterTypes());
                if (t.getReturnType() == m.getReturnType() && java.lang.reflect.Modifier.isStatic(t.getModifiers())) return t;
            } catch (NoSuchMethodException e) {
                // Try the next version.
            }
        }
        return NONE;
    }
}
