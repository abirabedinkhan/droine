package dev.droine.rt;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Array;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;

/** Runs methods that exceed the JVM's size limit. Integers, floats and longs live in one array, references in another. */
public final class Interp {
    private Interp() {}

    private static final class Insn {
        int op, a, b, c, target;
        long lit;
        String s, name, desc;
        int[] regs, keys, targets;
        int width;
        byte[] data;
        /** Resolved operand: class, string or call. */
        volatile Object res;
    }
    private static final class Try { int start, end; String[] types; int[] at; }
    private static final class Code { int registers; boolean isStatic; Insn[] insns; Try[] tries; Class<?> owner; MethodHandles.Lookup lookup; }
    /** A method handle taking and returning objects, with the kinds of its parameters and result. */
    private record Call(MethodHandle h, char[] params, char ret) {}
    /** An object that was allocated but not yet constructed. */
    private record Raw(Class<?> c) {}

    private static final ConcurrentHashMap<String, Code> CODE = new ConcurrentHashMap<>();

    public static long callJ(String cls, String name, String sig, Object self, long[] p, Object[] r) {
        Object o = enter(cls, name, sig, self, p, r);
        return o == null ? 0 : (Long) o;
    }
    public static Object callL(String cls, String name, String sig, Object self, long[] p, Object[] r) { return enter(cls, name, sig, self, p, r); }

    private static Object enter(String cls, String name, String sig, Object self, long[] p, Object[] r) {
        Code c = CODE.computeIfAbsent(cls + "." + name + sig, k -> load(k, cls));
        long[] v = new long[c.registers];
        Object[] o = new Object[c.registers];
        char[] kinds = kinds(sig);
        int n = c.isStatic ? 0 : 1;
        for (char k : kinds) n += k == 'J' || k == 'D' ? 2 : 1;
        int at = c.registers - n, pi = 0, ri = 0;
        if (!c.isStatic) o[at++] = self;
        for (char k : kinds) {
            if (k == 'L') o[at] = r[ri++]; else v[at] = p[pi++];
            at += k == 'J' || k == 'D' ? 2 : 1;
        }
        try {
            return run(c, v, o, sig.charAt(sig.indexOf(')') + 1));
        } catch (Throwable t) {
            throw Interp.<RuntimeException>sneaky(t);
        }
    }
    @SuppressWarnings("unchecked") private static <T extends Throwable> T sneaky(Throwable t) throws T { throw (T) t; }

    private static String str(DataInputStream d) throws IOException {
        byte[] b = new byte[d.readInt()];
        d.readFully(b);
        return new String(b, StandardCharsets.UTF_8);
    }
    private static Code load(String key, String cls) {
        long h = 0xcbf29ce484222325L;
        for (byte b : key.getBytes(StandardCharsets.UTF_8)) h = (h ^ (b & 255)) * 0x100000001b3L;
        String path = String.format("droine-interp/%016x.class", h);
        try (InputStream in = Interp.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) throw new IOException("missing " + path);
            DataInputStream d = new DataInputStream(new java.io.BufferedInputStream(in));
            Code c = new Code();
            c.owner = Class.forName(cls.replace('/', '.'), false, Interp.class.getClassLoader());
            c.lookup = MethodHandles.privateLookupIn(c.owner, MethodHandles.lookup());
            c.registers = d.readInt();
            c.isStatic = d.readByte() != 0;
            c.insns = new Insn[d.readInt()];
            for (int k = 0; k < c.insns.length; k++) {
                Insn i = c.insns[k] = new Insn();
                int op = i.op = d.readUnsignedByte();
                i.a = d.readInt();
                i.b = d.readInt();
                i.c = d.readInt();
                i.lit = d.readLong();
                if (op >= 0x28 && op <= 0x2a || op >= 0x32 && op <= 0x3d) i.target = d.readInt();
                else if (op == 0x1a || op == 0x1b || op == 0x1c || op == 0x1f || op == 0x20 || op >= 0x22 && op <= 0x25) i.s = str(d);
                else if (op >= 0x52 && op <= 0x6d || invoke(op)) { i.s = str(d); i.name = str(d); i.desc = str(d); }
                if (op == 0x24 || op == 0x25 || invoke(op)) { i.regs = new int[d.readInt()]; for (int x = 0; x < i.regs.length; x++) i.regs[x] = d.readInt(); }
                if (op == 0x2b || op == 0x2c) {
                    int n = d.readInt();
                    i.keys = new int[n];
                    i.targets = new int[n];
                    for (int x = 0; x < n; x++) { i.keys[x] = d.readInt(); i.targets[x] = d.readInt(); }
                } else if (op == 0x26) { i.width = d.readInt(); i.data = new byte[d.readInt()]; d.readFully(i.data); }
                if (i.op == 0x1a || i.op == 0x1b) i.s = i.s.intern();
            }
            c.tries = new Try[d.readInt()];
            for (int k = 0; k < c.tries.length; k++) {
                Try t = c.tries[k] = new Try();
                t.start = d.readInt();
                t.end = d.readInt();
                int n = d.readInt();
                t.types = new String[n];
                t.at = new int[n];
                for (int x = 0; x < n; x++) { t.types[x] = str(d); t.at[x] = d.readInt(); }
            }
            return c;
        } catch (IOException | ReflectiveOperationException e) {
            throw new UnsupportedError("method " + key, "cannot be interpreted: " + e);
        }
    }
    private static boolean invoke(int op) { return op >= 0x6e && op <= 0x72 || op >= 0x74 && op <= 0x78; }

    /** Kinds of the parameters of a descriptor: L for references, otherwise the type's letter. */
    private static char[] kinds(String sig) {
        StringBuilder b = new StringBuilder();
        for (int i = 1; sig.charAt(i) != ')'; i++) {
            char k = sig.charAt(i);
            if (k == '[') { while (sig.charAt(i) == '[') i++; if (sig.charAt(i) == 'L') i = sig.indexOf(';', i); k = 'L'; }
            else if (k == 'L') i = sig.indexOf(';', i);
            b.append(k);
        }
        return b.toString().toCharArray();
    }
    private static Class<?> type(String d) throws ClassNotFoundException {
        return switch (d.charAt(0)) {
            case 'Z' -> boolean.class;
            case 'B' -> byte.class;
            case 'C' -> char.class;
            case 'S' -> short.class;
            case 'I' -> int.class;
            case 'J' -> long.class;
            case 'F' -> float.class;
            case 'D' -> double.class;
            case 'V' -> void.class;
            default -> Class.forName((d.charAt(0) == 'L' ? d.substring(1, d.length() - 1) : d).replace('/', '.'), false, Interp.class.getClassLoader());
        };
    }
    private static Class<?> cls(Insn i) {
        Object r = i.res;
        if (r == null) {
            try {
                i.res = r = type(i.s);
            } catch (ClassNotFoundException e) {
                throw (NoClassDefFoundError) new NoClassDefFoundError(i.s).initCause(e);
            }
        }
        return (Class<?>) r;
    }
    private static MethodHandles.Lookup lookup(Code c, Class<?> t) {
        if (t == c.owner) return c.lookup;
        if (t.isArray() || t.isPrimitive()) return c.lookup;
        try {
            return MethodHandles.privateLookupIn(t, MethodHandles.lookup());
        } catch (IllegalAccessException e) {
            // Classes of the Java platform: public members only.
            return MethodHandles.publicLookup();
        }
    }
    private static char kind(Class<?> t) { return t.isPrimitive() ? MethodType.methodType(t).descriptorString().charAt(2) : 'L'; }
    private static Call generic(MethodHandle h) {
        MethodType t = h.type();
        char[] k = new char[t.parameterCount()];
        for (int i = 0; i < k.length; i++) k[i] = kind(t.parameterType(i));
        return new Call(h.asFixedArity().asType(t.generic()).asSpreader(Object[].class, k.length), k, kind(t.returnType()));
    }
    private static Object box(char k, long v, Object o) {
        return switch (k) {
            case 'Z' -> v != 0;
            case 'B' -> (byte) v;
            case 'C' -> (char) v;
            case 'S' -> (short) v;
            case 'I' -> (int) v;
            case 'J' -> v;
            case 'F' -> Float.intBitsToFloat((int) v);
            case 'D' -> Double.longBitsToDouble(v);
            default -> o;
        };
    }
    private static long bits(char k, Object o) {
        return switch (k) {
            case 'Z' -> (Boolean) o ? 1 : 0;
            case 'C' -> (Character) o;
            case 'F' -> Float.floatToRawIntBits((Float) o);
            case 'D' -> Double.doubleToRawLongBits((Double) o);
            case 'V', 'L' -> 0;
            default -> ((Number) o).longValue();
        };
    }
    private static MethodType methodType(String d) { return MethodType.fromMethodDescriptorString(d, Interp.class.getClassLoader()); }

    private static Call method(Code c, Insn i) throws ReflectiveOperationException {
        Object r = i.res;
        if (r != null) return (Call) r;
        Class<?> t = type(i.s);
        MethodType mt = methodType(i.desc);
        int op = i.op >= 0x74 ? i.op - 6 : i.op;
        MethodHandles.Lookup l = lookup(c, t);
        MethodHandle h;
        // The same calls that the translator redirects.
        boolean lib = (t == System.class || t == Runtime.class) && (i.name.equals("loadLibrary") || i.name.equals("load") || i.name.equals("mapLibraryName"));
        boolean file = t == java.io.File.class && i.name.matches("renameTo|setWritable|setReadable|setExecutable|canWrite|setReadOnly");
        if (lib || file) {
            Class<?> to = lib ? NativeBridge.class : FileCompat.class;
            MethodType st = op == 0x71 ? mt : mt.insertParameterTypes(0, t);
            h = MethodHandles.lookup().findStatic(to, i.name, st);
        } else if (i.name.equals("<init>")) h = l.findConstructor(t, mt);
        else if (op == 0x71) h = l.findStatic(t, i.name, mt);
        else if (op == 0x6f) h = c.lookup.findSpecial(t, i.name, mt, c.owner);
        else h = l.findVirtual(t, i.name, mt);
        Call k = generic(h);
        i.res = k;
        return k;
    }
    private static Call field(Code c, Insn i) throws ReflectiveOperationException {
        Object r = i.res;
        if (r != null) return (Call) r;
        Class<?> t = type(i.s), ft = type(i.desc);
        MethodHandles.Lookup l = lookup(c, t);
        MethodHandle h;
        if (i.op < 0x59) h = l.findGetter(t, i.name, ft);
        else if (i.op < 0x60) h = l.findSetter(t, i.name, ft);
        else if (i.op < 0x67) h = l.findStaticGetter(t, i.name, ft);
        else h = l.findStaticSetter(t, i.name, ft);
        Call k = generic(h);
        i.res = k;
        return k;
    }

    private static void set(long[] v, Object[] o, int r, char k, Object x) {
        if (k == 'L') { o[r] = x; v[r] = 0; } else { v[r] = bits(k, x); o[r] = null; }
    }
    private static int f(float x) { return Float.floatToRawIntBits(x); }
    private static float f(long x) { return Float.intBitsToFloat((int) x); }
    private static double d(long x) { return Double.longBitsToDouble(x); }
    private static long d(double x) { return Double.doubleToRawLongBits(x); }

    private static Object run(Code c, long[] v, Object[] o, char ret) throws Throwable {
        int pc = 0;
        Object result = null;
        char rk = 'V';
        Throwable caught = null;
        while (true) {
            try {
                while (true) {
                    Insn i = c.insns[pc];
                    int op = i.op, a = i.a, b = i.b, n = pc + 1;
                    switch (op) {
                        case 0x00 -> {}
                        case 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09 -> { v[a] = v[b]; o[a] = o[b]; }
                        case 0x0a, 0x0b, 0x0c -> set(v, o, a, rk, result);
                        case 0x0d -> { o[a] = caught; v[a] = 0; }
                        case 0x0e -> { return null; }
                        case 0x0f, 0x10 -> { return ret == 'J' || ret == 'D' ? (Object) v[a] : (Object) (long) (int) v[a]; }
                        case 0x11 -> { return o[a]; }
                        case 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19 -> { v[a] = i.lit; o[a] = null; }
                        case 0x1a, 0x1b -> { o[a] = i.s; v[a] = 0; }
                        case 0x1c -> { o[a] = cls(i); v[a] = 0; }
                        case 0x1d, 0x1e -> throw new UnsupportedError("synchronized block", "in a method above the JVM's size limit");
                        case 0x1f -> { if (o[a] != null && !cls(i).isInstance(o[a])) throw new ClassCastException(o[a].getClass().getName() + " cannot be cast to " + cls(i).getName()); }
                        case 0x20 -> { v[a] = cls(i).isInstance(o[b]) ? 1 : 0; o[a] = null; }
                        case 0x21 -> { v[a] = Array.getLength(java.util.Objects.requireNonNull(o[b], "array")); o[a] = null; }
                        case 0x22 -> { o[a] = new Raw(cls(i)); v[a] = 0; }
                        case 0x23 -> { o[a] = Array.newInstance(cls(i).getComponentType(), (int) v[b]); v[a] = 0; }
                        case 0x24, 0x25 -> {
                            Class<?> t = cls(i).getComponentType();
                            Object x = Array.newInstance(t, i.regs.length);
                            char k = kind(t);
                            for (int q = 0; q < i.regs.length; q++) Array.set(x, q, box(k, v[i.regs[q]], o[i.regs[q]]));
                            result = x;
                            rk = 'L';
                        }
                        case 0x26 -> fill(o[a], i);
                        case 0x27 -> throw (Throwable) java.util.Objects.requireNonNull(o[a], "throw");
                        case 0x28, 0x29, 0x2a -> n = i.target;
                        case 0x2b, 0x2c -> { int q = java.util.Arrays.binarySearch(i.keys, (int) v[a]); if (q >= 0) n = i.targets[q]; }
                        case 0x2d -> { float x = f(v[b]), y = f(v[i.c]); v[a] = x > y ? 1 : x == y ? 0 : -1; }
                        case 0x2e -> { float x = f(v[b]), y = f(v[i.c]); v[a] = x < y ? -1 : x == y ? 0 : 1; }
                        case 0x2f -> { double x = d(v[b]), y = d(v[i.c]); v[a] = x > y ? 1 : x == y ? 0 : -1; }
                        case 0x30 -> { double x = d(v[b]), y = d(v[i.c]); v[a] = x < y ? -1 : x == y ? 0 : 1; }
                        case 0x31 -> v[a] = Long.compare(v[b], v[i.c]);
                        case 0x32 -> { if (o[a] == o[b] && (int) v[a] == (int) v[b]) n = i.target; }
                        case 0x33 -> { if (o[a] != o[b] || (int) v[a] != (int) v[b]) n = i.target; }
                        case 0x34 -> { if ((int) v[a] < (int) v[b]) n = i.target; }
                        case 0x35 -> { if ((int) v[a] >= (int) v[b]) n = i.target; }
                        case 0x36 -> { if ((int) v[a] > (int) v[b]) n = i.target; }
                        case 0x37 -> { if ((int) v[a] <= (int) v[b]) n = i.target; }
                        case 0x38 -> { if (o[a] == null && (int) v[a] == 0) n = i.target; }
                        case 0x39 -> { if (o[a] != null || (int) v[a] != 0) n = i.target; }
                        case 0x3a -> { if ((int) v[a] < 0) n = i.target; }
                        case 0x3b -> { if ((int) v[a] >= 0) n = i.target; }
                        case 0x3c -> { if ((int) v[a] > 0) n = i.target; }
                        case 0x3d -> { if ((int) v[a] <= 0) n = i.target; }
                        case 0x44, 0x45, 0x46, 0x47, 0x48, 0x49, 0x4a -> get(v, o, a, o[b], (int) v[i.c]);
                        case 0x4b, 0x4c, 0x4d, 0x4e, 0x4f, 0x50, 0x51 -> put(v, o, a, o[b], (int) v[i.c]);
                        case 0x52, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58 -> { Call k = field(c, i); set(v, o, a, k.ret, k.h.invoke(new Object[] {java.util.Objects.requireNonNull(o[b], i.name)})); }
                        case 0x59, 0x5a, 0x5b, 0x5c, 0x5d, 0x5e, 0x5f -> { Call k = field(c, i); Object x = k.h.invoke(new Object[] {java.util.Objects.requireNonNull(o[b], i.name), box(k.params[1], v[a], o[a])}); }
                        case 0x60, 0x61, 0x62, 0x63, 0x64, 0x65, 0x66 -> { Call k = field(c, i); set(v, o, a, k.ret, k.h.invoke(new Object[0])); }
                        case 0x67, 0x68, 0x69, 0x6a, 0x6b, 0x6c, 0x6d -> { Call k = field(c, i); Object x = k.h.invoke(new Object[] {box(k.params[0], v[a], o[a])}); }
                        case 0x6e, 0x6f, 0x70, 0x71, 0x72, 0x74, 0x75, 0x76, 0x77, 0x78 -> {
                            Call k = method(c, i);
                            boolean init = i.name.equals("<init>");
                            int at = init ? 1 : 0;
                            Object[] args = new Object[k.params.length];
                            for (int q = 0; q < args.length; q++) {
                                int reg = i.regs[at];
                                args[q] = box(k.params[q], v[reg], o[reg]);
                                at += k.params[q] == 'J' || k.params[q] == 'D' ? 2 : 1;
                            }
                            if (init) {
                                Object raw = o[i.regs[0]];
                                if (!(raw instanceof Raw w) || w.c != type(i.s)) throw new UnsupportedError("constructor call of " + i.s, "in a method above the JVM's size limit");
                                Object x = k.h.invoke(args);
                                for (int q = 0; q < o.length; q++) if (o[q] == raw) o[q] = x;
                            } else {
                                if (args.length > 0 && args[0] == null && op != 0x71 && op != 0x77) throw new NullPointerException("Attempt to invoke " + i.name + " on a null object reference");
                                result = k.h.invoke(args);
                                rk = k.ret;
                            }
                        }
                        default -> { o[a] = null; math(i, op, a, b, v); }
                    }
                    pc = n;
                }
            } catch (Throwable t) {
                int h = handler(c, pc, t);
                if (h < 0) throw t;
                caught = t;
                pc = h;
            }
        }
    }
    private static int handler(Code c, int pc, Throwable t) {
        for (Try y : c.tries) {
            if (pc < y.start || pc >= y.end) continue;
            for (int k = 0; k < y.types.length; k++) {
                if (y.types[k].isEmpty()) return y.at[k];
                try {
                    if (type(y.types[k]).isInstance(t)) return y.at[k];
                } catch (ClassNotFoundException e) {
                    // A type that does not exist catches nothing.
                }
            }
            return -1;
        }
        return -1;
    }
    private static void fill(Object x, Insn i) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(i.data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int n = i.data.length / i.width;
        if (x instanceof byte[] y) b.get(y, 0, n);
        else if (x instanceof boolean[] y) for (int k = 0; k < n; k++) y[k] = b.get() != 0;
        else if (x instanceof short[] y) b.asShortBuffer().get(y, 0, n);
        else if (x instanceof char[] y) b.asCharBuffer().get(y, 0, n);
        else if (x instanceof int[] y) b.asIntBuffer().get(y, 0, n);
        else if (x instanceof float[] y) b.asFloatBuffer().get(y, 0, n);
        else if (x instanceof long[] y) b.asLongBuffer().get(y, 0, n);
        else if (x instanceof double[] y) b.asDoubleBuffer().get(y, 0, n);
        else throw new NullPointerException("fill-array-data");
    }
    private static void get(long[] v, Object[] o, int a, Object x, int k) {
        if (x instanceof Object[] y) { o[a] = y[k]; v[a] = 0; return; }
        long r;
        if (x instanceof int[] y) r = y[k];
        else if (x instanceof byte[] y) r = y[k];
        else if (x instanceof char[] y) r = y[k];
        else if (x instanceof short[] y) r = y[k];
        else if (x instanceof boolean[] y) r = y[k] ? 1 : 0;
        else if (x instanceof long[] y) r = y[k];
        else if (x instanceof float[] y) r = f(y[k]);
        else if (x instanceof double[] y) r = d(y[k]);
        else throw new NullPointerException("Attempt to read from null array");
        v[a] = r;
        o[a] = null;
    }
    private static void put(long[] v, Object[] o, int a, Object x, int k) {
        if (x instanceof Object[] y) y[k] = o[a];
        else if (x instanceof int[] y) y[k] = (int) v[a];
        else if (x instanceof byte[] y) y[k] = (byte) v[a];
        else if (x instanceof char[] y) y[k] = (char) v[a];
        else if (x instanceof short[] y) y[k] = (short) v[a];
        else if (x instanceof boolean[] y) y[k] = v[a] != 0;
        else if (x instanceof long[] y) y[k] = v[a];
        else if (x instanceof float[] y) y[k] = f(v[a]);
        else if (x instanceof double[] y) y[k] = d(v[a]);
        else throw new NullPointerException("Attempt to write to null array");
    }
    private static void math(Insn i, int op, int a, int b, long[] v) {
        // Forms: 0x90.. three registers, 0xb0.. two registers, 0xd0.. and 0xd8.. a literal.
        if (op >= 0xb0 && op <= 0xcf) { v[a] = binary(op - 0x20, v[a], v[b]); return; }
        if (op >= 0x90 && op <= 0xaf) { v[a] = binary(op, v[b], v[i.c]); return; }
        if (op >= 0xd0 && op <= 0xe2) {
            int k = op >= 0xd8 ? op - 0xd8 : op - 0xd0;
            // Reverse subtraction is the second form.
            v[a] = k == 1 ? (int) i.lit - (int) v[b] : binary(0x90 + k, v[b], i.lit);
            return;
        }
        long x = v[b];
        v[a] = switch (op) {
            case 0x7b -> -(int) x;
            case 0x7c -> ~(int) x;
            case 0x7d -> -x;
            case 0x7e -> ~x;
            case 0x7f -> f(-f(x));
            case 0x80 -> d(-d(x));
            case 0x81 -> (int) x;
            case 0x82 -> f((float) (int) x);
            case 0x83 -> d((double) (int) x);
            case 0x84 -> (int) x;
            case 0x85 -> f((float) x);
            case 0x86 -> d((double) x);
            case 0x87 -> (int) f(x);
            case 0x88 -> (long) f(x);
            case 0x89 -> d((double) f(x));
            case 0x8a -> (int) d(x);
            case 0x8b -> (long) d(x);
            case 0x8c -> f((float) d(x));
            case 0x8d -> (byte) x;
            case 0x8e -> (char) x;
            case 0x8f -> (short) x;
            default -> throw new UnsupportedError("instruction " + Integer.toHexString(op), "in a method above the JVM's size limit");
        };
    }
    private static long binary(int op, long x, long y) {
        int p = (int) x, q = (int) y;
        return switch (op) {
            case 0x90 -> p + q;
            case 0x91 -> p - q;
            case 0x92 -> p * q;
            case 0x93 -> p / q;
            case 0x94 -> p % q;
            case 0x95 -> p & q;
            case 0x96 -> p | q;
            case 0x97 -> p ^ q;
            case 0x98 -> p << q;
            case 0x99 -> p >> q;
            case 0x9a -> p >>> q;
            case 0x9b -> x + y;
            case 0x9c -> x - y;
            case 0x9d -> x * y;
            case 0x9e -> x / y;
            case 0x9f -> x % y;
            case 0xa0 -> x & y;
            case 0xa1 -> x | y;
            case 0xa2 -> x ^ y;
            case 0xa3 -> x << q;
            case 0xa4 -> x >> q;
            case 0xa5 -> x >>> q;
            case 0xa6 -> f(f(x) + f(y));
            case 0xa7 -> f(f(x) - f(y));
            case 0xa8 -> f(f(x) * f(y));
            case 0xa9 -> f(f(x) / f(y));
            case 0xaa -> f(f(x) % f(y));
            case 0xab -> d(d(x) + d(y));
            case 0xac -> d(d(x) - d(y));
            case 0xad -> d(d(x) * d(y));
            case 0xae -> d(d(x) / d(y));
            case 0xaf -> d(d(x) % d(y));
            default -> throw new UnsupportedError("instruction " + Integer.toHexString(op), "in a method above the JVM's size limit");
        };
    }
}
