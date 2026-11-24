package android.webkit;

/** No cookies are kept. */
public class CookieManager {
    private static final CookieManager I = new CookieManager();
    protected CookieManager() {}
    public static CookieManager getInstance() { return I; }
    public void setAcceptCookie(boolean b) {}
    public boolean acceptCookie() { return false; }
    public void setAcceptThirdPartyCookies(WebView v, boolean b) {}
    public boolean acceptThirdPartyCookies(WebView v) { return false; }
    public void setCookie(String u, String c) {}
    public void setCookie(String u, String c, ValueCallback<Boolean> r) { if (r != null) r.onReceiveValue(false); }
    public String getCookie(String u) { return null; }
    public void removeSessionCookies(ValueCallback<Boolean> r) { if (r != null) r.onReceiveValue(false); }
    public void removeAllCookies(ValueCallback<Boolean> r) { if (r != null) r.onReceiveValue(false); }
    public void removeSessionCookie() {}
    public void removeAllCookie() {}
    public void removeExpiredCookie() {}
    public boolean hasCookies() { return false; }
    public void flush() {}
    public static boolean allowFileSchemeCookies() { return false; }
}
