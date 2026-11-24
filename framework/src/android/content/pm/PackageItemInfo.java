package android.content.pm;

import android.os.Bundle;

public class PackageItemInfo {
    public String name, packageName;
    public int labelRes, icon, banner, logo;
    public CharSequence nonLocalizedLabel;
    /** Never null here, though Android omits it without GET_META_DATA. */
    public Bundle metaData = new Bundle();
    public PackageItemInfo() {}
    public PackageItemInfo(PackageItemInfo o) { name = o.name; packageName = o.packageName; labelRes = o.labelRes; icon = o.icon; metaData = o.metaData; nonLocalizedLabel = o.nonLocalizedLabel; }
    public CharSequence loadLabel(PackageManager pm) { return System.getProperty("droine.label"); }
    public android.graphics.drawable.Drawable loadIcon(PackageManager pm) { return icon == 0 ? null : android.content.res.Resources.getSystem().getDrawable(icon); }
    public android.content.res.XmlResourceParser loadXmlMetaData(PackageManager pm, String n) { int id = metaData.getInt(n); return id == 0 ? null : android.content.res.Resources.getSystem().getXml(id); }
}
