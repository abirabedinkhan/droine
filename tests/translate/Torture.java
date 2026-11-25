import java.lang.annotation.*;
import java.lang.invoke.*;
import java.util.*;
import java.util.function.*;

/** Exercises every Dalvik instruction family; output is compared with the original on the JVM. */
public class Torture {
    @Retention(RetentionPolicy.RUNTIME) @interface Tag { String value() default "dflt"; int[] n() default {1, 2}; Class<?> c() default String.class; }
    enum Color { RED, GREEN { @Override int v() { return 7; } }; int v() { return ordinal(); } }
    interface Shape { double area(); default String name() { return "shape" + area(); } static Shape unit() { return () -> 1.0; } }
    static class Pt { final int x; final String y; Pt(int x, String y) { this.x = x; this.y = y; } public boolean equals(Object o) { return o instanceof Pt && ((Pt) o).x == x && y.equals(((Pt) o).y); } public String toString() { return "Pt" + x + y; } }
    static abstract class Base { final int k; Base(int k) { this.k = k; init(); } abstract void init(); protected int get() { return k; } }
    static class Derived extends Base { int z = 5; Derived(boolean b) { super(b ? 3 : 4); } void init() { z = 9; } @Override protected int get() { return super.get() + z; } }
    @Tag(n = {4}) class Inner<T extends Comparable<T>> { T t; Inner(T t) { this.t = t; } int hash() { return t.hashCode() + base; } }
    interface Api { void call(long a, @Tag("second") String b, Object c); }
    int base = 100;
    static long counter; static final long BIG = 0x123456789abcdefL; static volatile double dd = 1e300;

    static int tries(int n) {
        int r = 0;
        for (int i = 0; i < n; i++) {
            try { r += 10 / (i - 2); if (i == 4) throw new IllegalStateException("x" + i); if (i == 5) continue; }
            catch (ArithmeticException e) { r += 1000; }
            catch (IllegalStateException | NullPointerException e) { r += e.getMessage().length(); }
            finally { r ^= i; }
        }
        return r;
    }
    static Object pick(int i) { Object o; if (i == 0) o = "s"; else if (i == 1) o = 5; else if (i == 2) o = null; else o = new int[]{i}; return o; }
    static float fz(boolean b) { float f = 0; if (b) f = 2.5f; return f; }
    static double dz(int i) { double d = 0; long l = 0; while (i-- > 0) { d += 0.5; l += 3; } return d + l; }
    static String sw(String s, int i) {
        switch (s) { case "a": return "A"; case "bb": return "BB"; }
        switch (i) { case 1: case 2: return "lo"; case 1000: return "k"; case -5: return "neg"; case Integer.MAX_VALUE: return "max"; default: return "d"; }
    }
    static synchronized int sync(Object o) { synchronized (o) { counter++; return (int) counter; } }
    static int nested() { try { try { throw new RuntimeException("in"); } finally { counter += 10; } } catch (RuntimeException e) { try { return Integer.parseInt("zz"); } catch (NumberFormatException q) { return 77; } } }
    static <T> T id(T t) { return t; }
    static int many(int a, long b, float c, double d, byte e, char f, short g, boolean h, String s, int[] v) { return (int) (a + b + c + d + e + f + g + (h ? 1 : 0) + s.length() + v[0]); }
    static String arrays() {
        int[] big = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, -11, 1 << 30}; byte[] bs = {1, -2, 3, 127, -128, 0, 9, 9, 9}; float[] fs = {1f, 2f, 3.5f, 0f, 5f, 6f}; long[] ls = {1, -1L, BIG, 4, 5}; double[] ds = {1.5, 2, 3, 4, 5, 6};
        boolean[] z = {true, false, true, true, false, true}; char[] cs = {'a', 'é', '漢', 'd', 'e'}; short[] ss = {1, 2, -3, 4, 5, 6}; String[][] sa = {{"x"}, {"y", "z"}}; int[][][] m = new int[2][3][];
        m[1][2] = big; big[0] += 5; fs[1] *= 2; ls[0]--; ds[0] /= 3; z[1] |= true; cs[0]++; ss[2] >>= 1; bs[1] ^= 5;
        int csum = 0; for (char c : cs) csum += c;
        return Arrays.toString(big) + Arrays.toString(bs) + Arrays.toString(fs) + Arrays.toString(ls) + Arrays.toString(ds) + Arrays.toString(z) + csum + Arrays.toString(ss) + sa[1][1] + m[1][2].length + sa.clone().length;
    }
    static String math(int a, int b, long x, long y, float f, double d) {
        return (a + b) + "," + (a - b) + "," + a * b + "," + a / b + "," + a % b + "," + (a & b) + "," + (a | b) + "," + (a ^ b) + "," + (a << b) + "," + (a >> b) + "," + (a >>> b) + "," + ~a + "," + -a + ","
            + (x + y) + "," + x * y + "," + x / y + "," + x % y + "," + (x << a) + "," + (x >> 3) + "," + (x >>> 5) + "," + ~x + "," + -x + "," + (f * 3 - 1 / f) + "," + f % 2 + "," + -f + "," + d % 3 + "," + -d + "," + (x > y) + (f > 2) + (f < 2) + (d >= Double.NaN) + (d < 1)
            + (int) d + (long) f + (byte) a + (int) (char) (a + 70) + (short) x + (int) x + (float) d + (double) x + (float) x + (long) d + (a / 7) + (a * 100000) + (5 - a) + (a ^ -1);
    }
    static int loopNull(List<String> l) { String last = null; int n = 0; for (String s : l) { if (last != null && last.equals(s)) n++; last = s; } return n; }
    static CharSequence join(boolean b) { CharSequence c = b ? "str" : new StringBuilder("sb"); return c; }

    public static void main(String[] args) throws Throwable {
        System.out.println(tries(8) + " " + nested() + " " + sync("q"));
        for (int i = 0; i < 4; i++) { Object o = pick(i); System.out.println(o instanceof int[] ? "arr" + ((int[]) o)[0] : String.valueOf(o)); }
        System.out.println(fz(true) + " " + fz(false) + " " + dz(7) + " " + sw("bb", 0) + sw("", 2) + sw("", 1000) + sw("", -5) + sw("", 9) + sw("", Integer.MAX_VALUE));
        System.out.println(arrays()); System.out.println(math(-17, 5, BIG, -99L, 3.75f, 1234.5678));
        System.out.println(many(1, 2, 3, 4, (byte) 5, 'a', (short) 6, true, "seven", new int[]{8}));
        System.out.println(new Derived(true).get() + " " + Shape.unit().name() + " " + new Pt(3, "q") + new Pt(3, "q").equals(new Pt(3, "q")) + Color.GREEN.v() + Color.valueOf("RED").v());
        Torture t = new Torture(); System.out.println(t.new Inner<>("abc").hash());
        int cap = 5; Function<Integer, Function<Integer, Integer>> add = a -> b -> a + b + cap; System.out.println(add.apply(1).apply(2));
        List<String> l = new ArrayList<>(List.of("z", "a", "a", "m")); l.sort(Comparator.reverseOrder()); l.removeIf(String::isEmpty); Supplier<List<String>> mk = ArrayList::new; System.out.println(l + " " + loopNull(l) + mk.get() + join(true) + join(false));
        System.out.println(l.stream().map(s -> s + "!").filter(s -> s.compareTo("b") > 0).reduce("", String::concat));
        Annotation[][] pa = Api.class.getDeclaredMethods()[0].getParameterAnnotations(); System.out.println(pa.length + ((Tag) pa[1][0]).value() + pa[0].length + pa[2].length);
        Tag tag = Inner.class.getAnnotation(Tag.class); System.out.println(tag.value() + tag.n()[0] + tag.c().getSimpleName() + Inner.class.getTypeParameters()[0].getBounds()[0] + Inner.class.getSimpleName() + new Object() {}.getClass().getEnclosingMethod().getName());
        MethodHandle mh = MethodHandles.lookup().findStatic(Torture.class, "sw", MethodType.methodType(String.class, String.class, int.class)); System.out.println((String) mh.invokeExact("a", 1));
        try { Object o = "s"; Integer i = (Integer) o; System.out.println(i); } catch (ClassCastException e) { System.out.println("cce"); }
        try { int[] n = null; System.out.println(n[0]); } catch (NullPointerException e) { System.out.println("npe " + (e.getStackTrace()[0].getLineNumber() > 0)); }
        System.out.println(String.class + " " + int.class + int[].class + void.class + "\u0000é漢😀".length() + id(dd) + Float.MIN_VALUE + Long.MIN_VALUE + (float) 1e10 + 'c' + (byte) 200);
        outer: for (int i = 0; ; i++) for (int j = 0; j < 5; j++) { if (i * j == 6) { System.out.println(i + ":" + j); break outer; } }
        Iterator<Integer> it = new Iterator<>() { int n; public boolean hasNext() { return n < 3; } public Integer next() { return n++; } }; while (it.hasNext()) System.out.print(it.next()); System.out.println();
    }
}
