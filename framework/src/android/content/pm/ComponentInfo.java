package android.content.pm;

public class ComponentInfo extends PackageItemInfo {
    public ApplicationInfo applicationInfo;
    public String processName, splitName;
    public int descriptionRes;
    public boolean enabled = true, exported, directBootAware;
    public ComponentInfo() {}
    public boolean isEnabled() { return enabled; }
}
