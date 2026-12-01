import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;
import jdk.internal.org.objectweb.asm.*;
import jdk.internal.org.objectweb.asm.tree.*;

/**
 * Completes the framework: {@code Complete <own classes dir> <android-all.jar> <out.jar>}.
 *
 * Droine's own classes always win. Pure-Java AOSP utilities are copied. Every other public class
 * or member becomes a stub that throws UnsupportedError. Protected members become public, because
 * ART does not apply the JVM's receiver check to them.
 */
public class Complete {
    static final int API = Opcodes.ASM8, PUB = Opcodes.ACC_PUBLIC, PROT = Opcodes.ACC_PROTECTED;
    /** Copied as they are, unless Droine has the class. */
    static final List<String> COPY = List.of(
        "org/json/", "android/content/pm/Signature", "android/content/MutableContextWrapper", "android/location/Location", "android/location/Address", "android/webkit/WebResourceResponse", "android/webkit/ConsoleMessage", "android/webkit/JsResult", "android/webkit/JsPromptResult", "android/webkit/URLUtil", "android/net/http/SslError", "android/media/Rating", "android/media/MediaMetadata", "android/view/inputmethod/InputConnectionWrapper", "android/view/FocusFinder", "android/text/method/ScrollingMovementMethod", "android/view/KeyEvent$DispatcherState", "android/widget/RatingBar",  "android/graphics/ColorSpace", "android/graphics/ColorMatrix", "android/graphics/text/LineBreakConfig", "android/view/autofill/AutofillId", "android/widget/GridLayout", "android/widget/ViewAnimator", "android/widget/ViewFlipper", "android/widget/ViewSwitcher", "android/widget/TextSwitcher", "android/widget/ImageSwitcher", "com/android/internal/util/StringPool", "com/android/internal/util/XmlUtils", "com/android/internal/util/function/LongObjPredicate", "com/android/net/module/util/Inet4AddressUtils", "com/google/android/collect/Sets", "libcore/internal/StringPool", "android/media/AudioFocusRequest", "android/media/PlaybackParams", "android/media/MediaDescription", "android/media/session/PlaybackState", "android/media/session/MediaSessionManager$RemoteUserInfo", "android/media/VolumeProvider", "android/audio/policy/configuration/V7_0/AudioUsage", "android/database/DatabaseUtils", "android/database/CursorJoiner", "android/database/CursorIndexOutOfBoundsException", "android/database/DefaultDatabaseErrorHandler", "android/database/DatabaseErrorHandler", "android/provider/ContactsContract", "android/provider/MediaStore", "android/provider/CalendarContract", "android/provider/CallLog", "android/provider/Telephony", "android/provider/BaseColumns", "android/provider/OpenableColumns", "android/provider/DocumentsContract", "android/provider/UserDictionary", "android/provider/Browser", "android/provider/AlarmClock", "android/provider/BlockedNumberContract", "android/provider/VoicemailContract", "android/provider/SyncStateContract", "android/os/VibrationEffect", "android/os/vibrator/", "android/view/InputEventConsistencyVerifier", "org/apache/http/", "android/system/StructStat", "android/system/StructUtsname", "android/system/ErrnoException", "android/system/StructTimespec", "android/os/ConditionVariable", "android/os/CountDownTimer", "android/util/Half", "android/util/Spline", "android/util/ExceptionUtils", "android/os/ParcelUuid", "android/os/TokenWatcher", "android/net/UrlQuerySanitizer", "android/net/MailTo", "android/net/ParseException", "android/view/GestureDetector", "android/view/ScaleGestureDetector", "android/widget/Filter", "android/widget/SimpleAdapter", "android/widget/HeaderViewListAdapter", "android/widget/CursorAdapter", "android/widget/ResourceCursorAdapter", "android/widget/SimpleCursorAdapter", "android/widget/CursorFilter", "android/media/MediaFormat", "android/media/AudioFormat", "android/media/AudioAttributes", "android/content/SyncResult", "android/content/SyncStats", "android/accounts/Account", "android/view/TouchDelegate", "android/view/Gravity", "android/graphics/Rect", "android/graphics/RectF", "android/widget/OverScroller", "android/widget/Scroller", "com/android/internal/R$styleable", "android/util/XmlPullAttributes", "org/xmlpull/", "com/android/org/kxml2/", "android/util/SparseArray", "android/util/SparseIntArray", "android/util/SparseBooleanArray", "android/util/SparseLongArray",
        "android/util/LongSparse", "android/util/ArrayMap", "android/util/ArraySet", "android/util/MapCollections", "android/util/ContainerHelpers", "android/util/Base64",
        "android/util/Json", "android/util/MalformedJson", "android/util/Pair", "android/util/Size", "android/util/Rational", "android/util/Range", "android/util/Patterns",
        "android/util/Property", "android/util/ReflectiveProperty", "android/util/IntProperty", "android/util/FloatProperty", "android/util/MathUtils", "android/util/AndroidRuntimeException", "android/util/AndroidException",
        "android/util/NoSuchPropertyException", "android/util/Printer", "android/util/StringBuilderPrinter", "android/util/LogPrinter", "android/util/PrintWriterPrinter", "android/util/TimeUtils", "android/util/Pools",
        "android/util/TimingLogger", "android/util/CloseGuard", "com/android/internal/util/ArrayUtils", "com/android/internal/util/GrowingArrayUtils", "com/android/internal/util/Preconditions", "com/android/internal/util/FastMath",
        "libcore/util/", "android/database/SQLException", "android/database/sqlite/SQLite", "android/database/ContentObserver", "android/database/DataSetObservable", "android/database/Observable", "android/database/ContentObservable",
        "android/database/Cursor", "android/database/CrossProcessCursor", "android/database/CharArrayBuffer", "android/database/StaleDataException", "android/database/AbstractCursor", "android/database/MatrixCursor", "android/database/MergeCursor",
        "android/content/ContentValues", "android/content/UriMatcher", "android/content/ContentUris", "android/text/Spannable", "android/text/Spanned", "android/text/SpanSet", "android/text/SpanWatcher", "android/text/Editable", "android/text/Selection", "android/text/InputFilter", "android/text/TextWatcher", "android/text/style/", "android/text/LoginFilter", "android/text/AlteredCharSequence", "android/text/util/Rfc822", "android/text/format/Formatter", "android/text/method/BaseKeyListener", "android/text/method/DigitsKeyListener", "android/text/method/NumberKeyListener", "android/text/method/PasswordTransformationMethod", "android/text/method/ReplacementTransformationMethod", "android/text/method/SingleLineTransformationMethod", "android/text/method/AllCapsTransformationMethod", "android/view/animation/", "android/animation/", "android/graphics/PathEffect", "android/graphics/Insets", "android/util/ArrayMap", "android/text/NoCopySpan", "android/text/GetChars", "android/text/ParcelableSpan", "android/os/CancellationSignal", "android/os/OperationCanceledException",
        "android/os/LocaleList", "android/os/PatternMatcher", "android/os/RemoteException", "android/os/DeadObjectException", "android/os/TransactionTooLargeException", "android/annotation/");
    /** Real classes in COPY prefixes that need native code and stay stubs. */
    static final List<String> NOT = List.of("android/location/LocationManager", "android/location/LocationProvider", "android/location/LocationRequest", "android/location/LocationResult", "android/location/LocationTimeZone", "android/location/LocationDevice", "android/media/MediaMetadataRetriever", "android/media/MediaMetadataEditor", "android/graphics/ColorMatrixColorFilter", "android/accounts/AccountManager", "android/accounts/AccountAuthenticator", "android/accounts/AccountsException", "android/animation/LayoutTransition", "android/animation/RevealAnimator", "android/animation/AnimatorInflater", "android/database/CursorWindow", "android/database/sqlite/SQLiteConnection", "android/database/sqlite/SQLiteSession", "android/database/sqlite/SQLiteGlobal", "android/database/sqlite/SQLiteDebug", "android/database/sqlite/SQLiteDirect", "android/database/sqlite/SQLiteRaw");
    static final List<String> SCOPE = List.of("android/", "org/json/", "android/os/VibrationEffect", "android/os/vibrator/", "android/view/TouchDelegate", "android/widget/OverScroller", "android/widget/Scroller", "org/xmlpull/", "dalvik/system/", "javax/microedition/");

    static ClassNode read(byte[] b, int flags) { ClassNode n = new ClassNode(API); new ClassReader(b).accept(n, flags); return n; }
    static boolean starts(List<String> l, String s) { for (String p : l) if (s.startsWith(p)) return true; return false; }
    static boolean vis(int a) { return (a & (PUB | PROT)) != 0; }
    static int widen(int a) { return (a & PROT) != 0 ? a & ~PROT | PUB : a; }

    static byte[] write(ClassNode n) {
        n.access = widen(n.access);
        // Apps override methods that are final here: hidden ones do not exist for them on Android.
        for (MethodNode m : n.methods) m.access = widen(m.access) & ~((m.access & Opcodes.ACC_STATIC) == 0 ? Opcodes.ACC_FINAL : 0);
        for (FieldNode f : n.fields) f.access = widen(f.access);
        // Frames are kept as read; stubs need none.
        ClassWriter w = new ClassWriter(0);
        n.accept(w);
        return w.toByteArray();
    }

    /** Superclasses with a usable no-argument constructor. */
    /** Answered as by a device without the hardware. */
    static final Set<String> NOTHING = Set.of("android/bluetooth/BluetoothAdapter.getDefaultAdapter", "android/nfc/NfcAdapter.getDefaultAdapter", "android/view/View.getDrawingCache", "android/view/View.getRootWindowInsets", "android/view/View.getKeyDispatcherState");
    /** Members that raise an error, listed in the file named by DROINE_STUBS. */
    static final Set<String> THROWING = new TreeSet<>();
    static final Set<String> OPEN = new HashSet<>(Set.of("java/lang/Object"));
    static final Set<String> LENIENT = Set.of("android/opengl/GLES31", "android/view/PointerIcon", "android/media/ExifInterface", "android/graphics/SurfaceTexture", "android/view/Surface", "android/app/job/JobInfo", "android/app/job/JobInfo$Builder", "android/os/Debug$MemoryInfo", "android/telephony/cdma/CdmaCellLocation", "android/webkit/WebSettings", "android/webkit/WebStorage", "android/webkit/WebViewDatabase", "android/webkit/GeolocationPermissions", "android/os/Trace", "android/net/TrafficStats", "android/os/Debug", "android/os/Vibrator", "android/os/VibratorManager", "android/view/Display", "android/util/EventLog", "android/app/job/JobScheduler");
    /** Logs once and answers with nothing: 0, false, null, or an empty list or array. */
    static void lenient(ClassNode c, MethodNode m, boolean manager) {
        InsnList l = m.instructions;
        if (c.name.equals("android/system/Os")) {
            // A system call that does not exist: ENOSYS.
            l.add(new TypeInsnNode(Opcodes.NEW, "android/system/ErrnoException"));
            l.add(new InsnNode(Opcodes.DUP));
            l.add(new LdcInsnNode(m.name));
            l.add(new IntInsnNode(Opcodes.BIPUSH, 38));
            l.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "android/system/ErrnoException", "<init>", "(Ljava/lang/String;I)V", false));
            l.add(new InsnNode(Opcodes.ATHROW));
            m.maxStack = 4;
            m.maxLocals = Math.max(m.maxLocals, Type.getArgumentsAndReturnSizes(m.desc) >> 2);
            return;
        }
        if ((m.access & Opcodes.ACC_STATIC) == 0 && (c.name.endsWith("Builder") && m.desc.endsWith(")L" + c.name + ";") || c.name.startsWith("android/transition/") && (m.desc.endsWith(")L" + c.name + ";") || m.desc.endsWith(")Landroid/transition/Transition;") && m.name.matches("(set|add|remove|exclude|clone).*")))) {
            // A setting without effect.
            l.add(new VarInsnNode(Opcodes.ALOAD, 0));
            l.add(new InsnNode(Opcodes.ARETURN));
            m.maxStack = 1;
            m.maxLocals = Math.max(m.maxLocals, Type.getArgumentsAndReturnSizes(m.desc) >> 2);
            return;
        }
        l.add(new LdcInsnNode(c.name.replace('/', '.') + "." + m.name));
        l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "dev/droine/rt/UnsupportedError", "note", "(Ljava/lang/String;)V", false));
        Type r = Type.getReturnType(m.desc);
        m.maxStack = 2;
        switch (r.getSort()) {
            case Type.VOID -> l.add(new InsnNode(Opcodes.RETURN));
            case Type.LONG -> { l.add(new InsnNode(Opcodes.LCONST_0)); l.add(new InsnNode(Opcodes.LRETURN)); }
            case Type.FLOAT -> { l.add(new InsnNode(Opcodes.FCONST_0)); l.add(new InsnNode(Opcodes.FRETURN)); }
            case Type.DOUBLE -> { l.add(new InsnNode(Opcodes.DCONST_0)); l.add(new InsnNode(Opcodes.DRETURN)); }
            case Type.OBJECT, Type.ARRAY -> {
                String n = r.getInternalName();
                if (manager && (n.equals(c.name) || c.name.endsWith("Builder") && m.name.equals("build"))) {
                    // Lookups of the manager itself.
                    l.add(new LdcInsnNode(r));
                    l.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "dev/droine/rt/UnsupportedError", "instance", "(Ljava/lang/Class;)Ljava/lang/Object;", false));
                    l.add(new TypeInsnNode(Opcodes.CHECKCAST, n));
                }
                else if (n.equals("java/util/List")) { l.add(new TypeInsnNode(Opcodes.NEW, "java/util/ArrayList")); l.add(new InsnNode(Opcodes.DUP)); l.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/util/ArrayList", "<init>", "()V", false)); }
                else if (n.startsWith("[L") && n.lastIndexOf('[') == 0) { l.add(new InsnNode(Opcodes.ICONST_0)); l.add(new TypeInsnNode(Opcodes.ANEWARRAY, n.substring(2, n.length() - 1))); }
                else if (n.equals("[I")) { l.add(new InsnNode(Opcodes.ICONST_0)); l.add(new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_INT)); }
                else l.add(new InsnNode(Opcodes.ACONST_NULL));
                l.add(new InsnNode(Opcodes.ARETURN));
            }
            default -> { l.add(new InsnNode(Opcodes.ICONST_0)); l.add(new InsnNode(Opcodes.IRETURN)); }
        }
    }

    /** Turns a method into a stub. Empty lifecycle callbacks do nothing, as their AOSP bases mostly do. */
    static void stub(ClassNode c, MethodNode m, boolean callback) {
        m.instructions = new InsnList();
        m.tryCatchBlocks = new ArrayList<>();
        m.localVariables = null;
        m.visibleLocalVariableAnnotations = m.invisibleLocalVariableAnnotations = null;
        m.parameters = null;
        m.access &= ~(Opcodes.ACC_NATIVE | Opcodes.ACC_SYNCHRONIZED);
        if ((m.access & Opcodes.ACC_ABSTRACT) != 0) return;
        int args = Type.getArgumentsAndReturnSizes(m.desc) >> 2;
        m.maxLocals = args;
        if (m.name.equals("<init>") && OPEN.contains(c.superName)) {
            // Constructing costs nothing; using the object reports what is missing.
            m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            m.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, c.superName, "<init>", "()V", false));
            m.instructions.add(new InsnNode(Opcodes.RETURN));
            m.maxStack = 1;
            return;
        }
        if (c.name.endsWith("Builder") && m.desc.endsWith(")L" + c.name + ";") && (m.access & Opcodes.ACC_STATIC) == 0) {
            // Builder options that nothing reads.
            m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            m.instructions.add(new InsnNode(Opcodes.ARETURN));
            m.maxStack = 1;
            return;
        }
        if (c.name.startsWith("android/transition/") && !m.name.equals("<init>")) { lenient(c, m, false); return; }
        if (!m.name.equals("<init>") && (LENIENT.contains(c.name) || c.name.matches("android/.*[A-Za-z]Manager"))) { lenient(c, m, true); return; }
        if (callback && m.desc.endsWith(")V")) {
            m.instructions.add(new InsnNode(Opcodes.RETURN));
            m.maxStack = 0;
            return;
        }
        String end = m.desc.substring(m.desc.indexOf(')') + 1);
        if (!m.name.equals("<init>") && end.length() == 1 && !c.name.startsWith("android/security/") && !c.name.startsWith("android/hardware/biometrics/")) { lenient(c, m, true); return; }
        if (NOTHING.contains(c.name + "." + m.name)) { m.instructions.add(new InsnNode(Opcodes.ACONST_NULL)); m.instructions.add(new InsnNode(Opcodes.ARETURN)); m.maxStack = 1; return; }
        THROWING.add(c.name + "." + m.name + m.desc);
        m.instructions.add(new LdcInsnNode(c.name.replace('/', '.') + "." + m.name + m.desc));
        m.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "dev/droine/rt/UnsupportedError", "stub", "(Ljava/lang/String;)Ldev/droine/rt/UnsupportedError;", false));
        m.instructions.add(new InsnNode(Opcodes.ATHROW));
        m.maxStack = 1;
    }
    /** Makes a native method throw NoSuchMethodError. */
    static void noMethod(MethodNode m) {
        m.access &= ~Opcodes.ACC_NATIVE;
        m.instructions.add(new TypeInsnNode(Opcodes.NEW, "java/lang/NoSuchMethodError"));
        m.instructions.add(new InsnNode(Opcodes.DUP));
        m.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/NoSuchMethodError", "<init>", "()V", false));
        m.instructions.add(new InsnNode(Opcodes.ATHROW));
        m.maxStack = 2;
        m.maxLocals = Type.getArgumentsAndReturnSizes(m.desc) >> 2;
    }
    static boolean isCallback(ClassNode c, MethodNode m) {
        return m.name.matches("on[A-Z].*|drawableHotspotChanged|dispatch(Restore|Save|Thaw|Freeze).*") && (m.access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) == 0 && (c.access & Opcodes.ACC_FINAL) == 0;
    }
    /** Stub fields whose AOSP value comes from native code. */
    static final Map<String, Object> FIXED = Map.of(
        "android/media/AudioSystem.SAMPLE_RATE_HZ_MIN", 4000,
        "android/media/AudioSystem.SAMPLE_RATE_HZ_MAX", 192000,
        "android/media/AudioSystem.OUT_CHANNEL_COUNT_MAX", 24,
        "android/media/AudioSystem.FCC_24", 24);
    /** A field that keeps its constant or becomes a plain default. */
    static FieldNode field(FieldNode f) { f.access &= ~Opcodes.ACC_FINAL | (f.value != null ? Opcodes.ACC_FINAL : 0); return f; }

    public static void main(String[] a) throws Exception {
        Path own = Path.of(a[0]);
        TreeMap<String, byte[]> out = new TreeMap<>();
        Map<String, ClassNode> mine = new HashMap<>();
        try (var s = Files.walk(own)) {
            for (Path p : (Iterable<Path>) s.filter(x -> x.toString().endsWith(".class"))::iterator) { ClassNode n = read(Files.readAllBytes(p), 0); mine.put(n.name, n); }
        }
        int copied = 0, stubs = 0, members = 0;
        Map<String, byte[]> aosp = new HashMap<>();
        try (ZipFile z = new ZipFile(a[1])) {
            for (ZipEntry e : Collections.list(z.entries())) if (e.getName().endsWith(".class")) aosp.put(e.getName().substring(0, e.getName().length() - 6), z.getInputStream(e).readAllBytes());
        }
        for (ClassNode c : mine.values()) for (MethodNode m : c.methods) if (m.name.equals("<init>") && m.desc.equals("()V") && vis(m.access)) OPEN.add(c.name);
        // Optional libraries that Android ships; AOSP's version of a class wins.
        for (int i = 3; i < a.length; i++) {
            try (ZipFile z = new ZipFile(a[i])) {
                for (ZipEntry e : Collections.list(z.entries())) {
                    String n = e.getName();
                    if (n.endsWith(".class") && !aosp.containsKey(n.substring(0, n.length() - 6))) out.put(n.substring(0, n.length() - 6), z.getInputStream(e).readAllBytes());
                }
            }
        }
        // Stub superclasses with a visible no-argument constructor qualify too, level by level.
        Map<String, String> supers = new HashMap<>();
        for (var e : aosp.entrySet()) {
            if (mine.containsKey(e.getKey()) || !starts(SCOPE, e.getKey())) continue;
            ClassNode c = read(e.getValue(), ClassReader.SKIP_CODE);
            for (MethodNode m : c.methods) if (m.name.equals("<init>") && m.desc.equals("()V") && vis(m.access)) supers.put(c.name, c.superName);
        }
        for (boolean more = true; more; ) { more = false; for (var s : supers.entrySet()) if (OPEN.contains(s.getValue()) && OPEN.add(s.getKey())) more = true; }
        for (var e : aosp.entrySet()) {
            String n = e.getKey();
            if (mine.containsKey(n)) continue;
            if (starts(COPY, n) && !starts(NOT, n) || starts(SCOPE, n) && isEnum(n, aosp)) {
                ClassNode k = read(e.getValue(), 0);
                // Its native lookups are a fast path with reflection as the fallback.
                if (n.equals("android/animation/PropertyValuesHolder")) for (MethodNode m : k.methods) if ((m.access & Opcodes.ACC_NATIVE) != 0) noMethod(m);
                // Its native twin is only for drawing.
                if (n.startsWith("android/graphics/ColorSpace")) for (MethodNode m : k.methods) if ((m.access & Opcodes.ACC_NATIVE) != 0) {
                    m.access &= ~Opcodes.ACC_NATIVE;
                    m.instructions.add(new InsnNode(Opcodes.LCONST_0));
                    m.instructions.add(new InsnNode(Opcodes.LRETURN));
                    m.maxStack = 2;
                    m.maxLocals = Type.getArgumentsAndReturnSizes(m.desc) >> 2;
                }
                out.put(n, write(k));
                copied++;
                continue;
            }
            if (!starts(SCOPE, n) || n.matches(".*/V[0-9].*") || n.startsWith("android/R$") || n.equals("android/R")) continue;
            // Nested classes of Droine's own classes follow their visibility too.
            ClassNode c = read(e.getValue(), ClassReader.SKIP_CODE);
            boolean anonymous = n.matches(".*\\$\\d.*");
            if (anonymous || !vis(c.access) && n.indexOf('$') < 0) { if ((c.access & PUB) == 0) continue; }
            c.fields.removeIf(f -> !vis(f.access));
            if ((c.access & Opcodes.ACC_INTERFACE) == 0) c.fields.forEach(Complete::field);
            // Values AOSP computes at run time that other classes check against.
            for (FieldNode f : c.fields) { Object v = FIXED.get(n + "." + f.name); if (v != null && (f.access & Opcodes.ACC_STATIC) != 0) { f.value = v; f.access |= Opcodes.ACC_FINAL; } }
            c.methods.removeIf(m -> m.name.equals("<clinit>") || !vis(m.access) && (m.access & Opcodes.ACC_ABSTRACT) == 0);
            boolean service = (LENIENT.contains(n) || n.matches("android/.*[A-Za-z]Manager|android/app/job/JobScheduler")) && (c.access & Opcodes.ACC_INTERFACE) == 0;
            if (service) { c.access &= ~Opcodes.ACC_ABSTRACT; for (MethodNode m : c.methods) m.access &= ~Opcodes.ACC_ABSTRACT; }
            for (MethodNode m : c.methods) { stub(c, m, isCallback(c, m)); m.access &= ~Opcodes.ACC_FINAL; }
            if (c.recordComponents != null) c.recordComponents = null;
            c.permittedSubclasses = null;
            c.nestMembers = null;
            c.nestHostClass = null;
            out.put(n, write(c));
            stubs++;
        }
        for (ClassNode c : mine.values()) {
            byte[] b = c.name.matches(".*[$][0-9].*") ? null : aosp.get(c.name);
            if (b != null) adopt(c, read(b, ClassReader.SKIP_CODE), out, mine);
            if (b != null && !c.name.startsWith("android/R")) {
                ClassNode r = read(b, ClassReader.SKIP_CODE);
                Set<String> have = new HashSet<>();
                inherited(c, mine, have);
                boolean iface = (c.access & Opcodes.ACC_INTERFACE) != 0;
                for (MethodNode m : r.methods) {
                    if (!vis(m.access) || m.name.equals("<clinit>") || have.contains(m.name + m.desc)) continue;
                    if (iface != ((r.access & Opcodes.ACC_INTERFACE) != 0)) continue;
                    if (iface && (m.access & Opcodes.ACC_ABSTRACT) != 0) { c.methods.add(m); members++; continue; }
                    m.access &= ~(Opcodes.ACC_FINAL | Opcodes.ACC_ABSTRACT);
                    r.superName = c.superName;
                    if (m.name.equals("<init>") || isCallback(r, m) && m.desc.endsWith(")V") || iface) stub(r, m, isCallback(r, m));
                    else {
                        // Gaps in implemented classes answer with nothing, so that optional calls do not end the app.
                        stub(r, m, true);
                        m.instructions = new InsnList();
                        lenient(r, m, false);
                    }
                    c.methods.add(m);
                    members++;
                }
                Set<String> fields = new HashSet<>();
                for (FieldNode f : c.fields) fields.add(f.name);
                for (FieldNode f : r.fields) if (vis(f.access) && !fields.contains(f.name) && (!iface || f.value != null)) { c.fields.add(field(f)); members++; }
            }
            out.put(c.name, write(c));
        }
        placeholders(out, aosp);
        try (JarOutputStream j = new JarOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(a[2]))))) {
            for (var e : out.entrySet()) {
                ZipEntry z = new ZipEntry(e.getKey() + ".class");
                z.setTime(1577836800000L);
                j.putNextEntry(z);
                j.write(e.getValue());
            }
        }
        if (System.getenv("DROINE_STUBS") != null) Files.write(Path.of(System.getenv("DROINE_STUBS")), THROWING);
        System.out.println(mine.size() + " own classes, " + copied + " copied, " + stubs + " stub classes, " + members + " stub members");
    }
    /** Reflection over a class fails if one of its members mentions a type that does not exist. */
    /** Enums, and constants of them with bodies, work as they are. */
    static boolean isEnum(String n, Map<String, byte[]> aosp) {
        ClassReader r = new ClassReader(aosp.get(n));
        if ("java/lang/Enum".equals(r.getSuperName())) return true;
        byte[] up = r.getSuperName() == null ? null : aosp.get(r.getSuperName());
        // Their anonymous helpers too.
        byte[] outer = n.matches(".*[$][0-9]+") ? aosp.get(n.substring(0, n.lastIndexOf('$'))) : null;
        if (outer != null && "java/lang/Enum".equals(new ClassReader(outer).getSuperName())) return true;
        return up != null && "java/lang/Enum".equals(new ClassReader(up).getSuperName());
    }
    static void placeholders(Map<String, byte[]> out, Map<String, byte[]> aosp) {
        Set<String> need = new TreeSet<>();
        for (byte[] b : out.values()) {
            ClassNode c = read(b, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
            for (MethodNode m : c.methods) {
                for (Type t : Type.getArgumentTypes(m.desc)) missing(t, out, need);
                missing(Type.getReturnType(m.desc), out, need);
            }
            for (FieldNode f : c.fields) missing(Type.getType(f.desc), out, need);
            if (c.superName != null) missing(Type.getObjectType(c.superName), out, need);
            for (String n : c.interfaces) missing(Type.getObjectType(n), out, need);
        }
        // Names only: the types are hidden from apps.
        for (String n : need) {
            byte[] b = aosp.get(n);
            boolean iface = b == null || (new ClassReader(b).getAccess() & Opcodes.ACC_INTERFACE) != 0;
            ClassNode c = new ClassNode(API);
            c.visit(Opcodes.V1_8, PUB | Opcodes.ACC_ABSTRACT | (iface ? Opcodes.ACC_INTERFACE : Opcodes.ACC_SUPER), n, null, "java/lang/Object", null);
            out.put(n, write(c));
        }
        System.out.println(need.size() + " placeholder types");
    }
    static void missing(Type t, Map<String, byte[]> out, Set<String> to) {
        if (t.getSort() == Type.ARRAY) t = t.getElementType();
        if (t.getSort() != Type.OBJECT) return;
        String n = t.getInternalName();
        // Optional libraries of apps must not be shadowed.
        if (!out.containsKey(n) && n.matches("(com/android|android|libcore|com/google/android/collect|vendor|dalvik)/.*")) to.add(n);
    }
    /** Gives a class the AOSP superclass and interfaces that apps cast to. */
    static void adopt(ClassNode c, ClassNode r, Map<String, byte[]> out, Map<String, ClassNode> mine) {
        // Numbered classes only share a name by chance.
        if (c.name.matches(".*[$][0-9]+")) return;
        boolean iface = (c.access & Opcodes.ACC_INTERFACE) != 0;
        String up = r.superName;
        if (!iface && c.superName.equals("java/lang/Object") && !up.equals("java/lang/Object") && OPEN.contains(up) && (out.containsKey(up) || mine.containsKey(up))) {
            for (MethodNode m : c.methods) if (m.name.equals("<init>")) for (AbstractInsnNode i : m.instructions)
                if (i instanceof MethodInsnNode x && x.getOpcode() == Opcodes.INVOKESPECIAL && x.name.equals("<init>") && x.owner.equals("java/lang/Object")) {
                    // new Object() inside a constructor is preceded by NEW and DUP.
                    if (i.getPrevious() instanceof InsnNode d && d.getOpcode() == Opcodes.DUP) continue;
                    x.owner = up;
                }
            c.superName = up;
        }
        if (!iface) for (String n : r.interfaces) if (!c.interfaces.contains(n) && (n.startsWith("java/") || out.containsKey(n) || mine.containsKey(n))) c.interfaces.add(n);
    }
    /** Methods of a class and its Droine superclasses, so that stubs never hide an implementation. */
    static void inherited(ClassNode c, Map<String, ClassNode> mine, Set<String> have) {
        for (MethodNode m : c.methods) have.add(m.name + m.desc);
        ClassNode s = mine.get(c.superName);
        if (s != null) { Set<String> up = new HashSet<>(); inherited(s, mine, up); up.removeIf(x -> x.startsWith("<init>")); have.addAll(up); }
        for (String i : c.interfaces) { ClassNode n = mine.get(i); if (n != null) for (MethodNode m : n.methods) if ((m.access & Opcodes.ACC_ABSTRACT) == 0) have.add(m.name + m.desc); }
        if (c.superName != null && c.superName.startsWith("java/")) have.addAll(List.of("toString()Ljava/lang/String;", "equals(Ljava/lang/Object;)Z", "hashCode()I", "clone()Ljava/lang/Object;", "finalize()V"));
    }
}
