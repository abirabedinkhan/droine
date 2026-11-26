package android.content.res;

/** Android's hidden wrapper of compiled XML. Apps that bundle compiled layouts in their code create it by reflection. */
final class XmlBlock implements AutoCloseable {
    private final byte[] data;
    public XmlBlock(byte[] data) { this.data = data; }
    public XmlBlock(byte[] data, int offset, int size) { this(java.util.Arrays.copyOfRange(data, offset, offset + size)); }
    public XmlResourceParser newParser() {
        byte[] flat = dev.droine.host.Native.xmlOf(data);
        if (flat == null) throw new IllegalArgumentException("not compiled XML");
        return new XmlBlockParser(flat, Resources.getSystem());
    }
    public XmlResourceParser newParser(int resId) { return newParser(); }
    @Override public void close() {}
}
