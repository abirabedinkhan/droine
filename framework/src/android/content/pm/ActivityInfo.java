package android.content.pm;

public class ActivityInfo extends ComponentInfo {
    public static final int SCREEN_ORIENTATION_UNSPECIFIED = -1, SCREEN_ORIENTATION_LANDSCAPE = 0, SCREEN_ORIENTATION_PORTRAIT = 1, SCREEN_ORIENTATION_BEHIND = 3, LAUNCH_SINGLE_TOP = 1, LAUNCH_SINGLE_TASK = 2, LAUNCH_SINGLE_INSTANCE = 3;
    public int theme, launchMode, flags, screenOrientation = -1, configChanges, softInputMode, uiOptions;
    public String permission, taskAffinity, targetActivity, parentActivityName;
    public ActivityInfo() {}
    public int getThemeResource() { return theme; }
}
