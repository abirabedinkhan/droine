package android.accounts;

import android.content.Context;

/** There are no accounts on this device. */
public class AccountManager {
    private static final AccountManager I = new AccountManager();
    public static AccountManager get(Context c) { return I; }
    public Account[] getAccounts() { return new Account[0]; }
    public Account[] getAccountsByType(String t) { return new Account[0]; }
    public boolean addAccountExplicitly(Account a, String p, android.os.Bundle b) { return false; }
    public String getUserData(Account a, String k) { return null; }
    public String peekAuthToken(Account a, String t) { return null; }
}
