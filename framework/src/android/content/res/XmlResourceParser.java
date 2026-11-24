package android.content.res;

import android.util.AttributeSet;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

/** Parser of compiled XML, without the checked exceptions of text parsers. */
public interface XmlResourceParser extends XmlPullParser, AttributeSet, AutoCloseable {
    int next();
    int nextTag();
    int getEventType();
    void close();
    String getAttributeNamespace(int i);
    int getAttributeCount();
    String getAttributeName(int i);
    String getAttributeValue(int i);
    String getAttributeValue(String ns, String n);
    String getPositionDescription();
    /** Host hook: the typed value of an attribute. */
    boolean valueOf(String n, android.util.TypedValue out);
    default int nextToken() { return next(); }
    default String nextText() throws XmlPullParserException {
        if (getEventType() != START_TAG) throw new XmlPullParserException(getPositionDescription() + ": not at a start tag");
        int t = next();
        if (t == END_TAG) return "";
        if (t != TEXT) throw new XmlPullParserException(getPositionDescription() + ": no text");
        String s = getText();
        if (next() != END_TAG) throw new XmlPullParserException(getPositionDescription() + ": text not followed by end tag");
        return s;
    }
    default void require(int t, String ns, String n) throws XmlPullParserException {
        if (t != getEventType() || ns != null && !ns.equals(getNamespace()) || n != null && !n.equals(getName())) throw new XmlPullParserException("expected " + TYPES[t] + getPositionDescription());
    }
    default void setFeature(String n, boolean b) throws XmlPullParserException { if (!b || !getFeature(n)) throw new XmlPullParserException("Unsupported feature: " + n); }
    default boolean getFeature(String n) { return FEATURE_PROCESS_NAMESPACES.equals(n) || FEATURE_REPORT_NAMESPACE_ATTRIBUTES.equals(n); }
    default void setProperty(String n, Object v) throws XmlPullParserException { throw new XmlPullParserException("setProperty() not supported"); }
    default Object getProperty(String n) { return null; }
    default void setInput(java.io.Reader r) throws XmlPullParserException { throw new XmlPullParserException("setInput() not supported"); }
    default void setInput(java.io.InputStream i, String e) throws XmlPullParserException { throw new XmlPullParserException("setInput() not supported"); }
    default void defineEntityReplacementText(String n, String t) throws XmlPullParserException { throw new XmlPullParserException("defineEntityReplacementText() not supported"); }
    default String getInputEncoding() { return null; }
    default int getNamespaceCount(int d) throws XmlPullParserException { throw new XmlPullParserException("getNamespaceCount() not supported"); }
    default String getNamespacePrefix(int p) throws XmlPullParserException { throw new XmlPullParserException("getNamespacePrefix() not supported"); }
    default String getNamespaceUri(int p) throws XmlPullParserException { throw new XmlPullParserException("getNamespaceUri() not supported"); }
    default String getNamespace(String p) { throw new RuntimeException("getNamespace() not supported"); }
    default String getNamespace() { return ""; }
    default String getPrefix() { throw new RuntimeException("getPrefix not supported"); }
    default int getColumnNumber() { return -1; }
    default boolean isWhitespace() { return false; }
    default boolean isEmptyElementTag() { return false; }
    default boolean isAttributeDefault(int i) { return false; }
    default String getAttributePrefix(int i) { throw new RuntimeException("getAttributePrefix not supported"); }
    default String getAttributeType(int i) { return "CDATA"; }
    default char[] getTextCharacters(int[] p) {
        String t = getText();
        if (t == null) return null;
        p[0] = 0;
        p[1] = t.length();
        return t.toCharArray();
    }
}
