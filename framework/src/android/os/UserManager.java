package android.os;

/** A single, unlocked user. */
public class UserManager {
    public boolean isUserUnlocked() { return true; }
    public boolean isUserUnlocked(UserHandle u) { return true; }
    public boolean isUserRunning(UserHandle u) { return true; }
    public boolean isSystemUser() { return true; }
    public boolean isManagedProfile() { return false; }
    public boolean isDemoUser() { return false; }
    public boolean isUserAGoat() { return false; }
    public boolean hasUserRestriction(String k) { return false; }
    public int getUserCount() { return 1; }
    public long getSerialNumberForUser(UserHandle u) { return 0; }
}
