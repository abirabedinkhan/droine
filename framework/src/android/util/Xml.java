package android.util;

import com.android.org.kxml2.io.KXmlParser;
import com.android.org.kxml2.io.KXmlSerializer;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlSerializer;

/** Text XML parsing and writing. */
public class Xml {
    public static String FEATURE_RELAXED = "http://xmlpull.org/v1/doc/features.html#relaxed";
    public enum Encoding { US_ASCII, UTF_8, UTF_16, ISO_8859_1 }
    public static XmlPullParser newPullParser() {
        try {
            KXmlParser p = new KXmlParser();
            p.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, true);
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
            return p;
        } catch (XmlPullParserException e) {
            throw new AssertionError(e);
        }
    }
    public static XmlSerializer newSerializer() { return new KXmlSerializer(); }
    public static AttributeSet asAttributeSet(XmlPullParser p) { return p instanceof AttributeSet a ? a : new XmlPullAttributes(p); }
}
