package android.util;

public interface AttributeSet {
    int getAttributeCount();
    String getAttributeName(int i);
    String getAttributeValue(int i);
    String getAttributeValue(String ns, String name);
    int getAttributeNameResource(int i);
    int getAttributeResourceValue(int i, int d);
    int getAttributeResourceValue(String ns, String name, int d);
    int getAttributeIntValue(String ns, String name, int d);
    boolean getAttributeBooleanValue(String ns, String name, boolean d);
    float getAttributeFloatValue(String ns, String name, float d);
    int getStyleAttribute();
    String getIdAttribute();
    String getClassAttribute();
}
