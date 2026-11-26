package android.webkit;

/** What a WebView tells the app about loading. Droine calls the page start and finish, and navigations to other apps. */
public class WebViewClient {
    public static final int ERROR_UNKNOWN = -1, ERROR_HOST_LOOKUP = -2, ERROR_CONNECT = -6, ERROR_TIMEOUT = -8;
    public boolean shouldOverrideUrlLoading(WebView v, String u) { return false; }
    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return shouldOverrideUrlLoading(v, r.getUrl().toString()); }
    public void onPageStarted(WebView v, String u, android.graphics.Bitmap icon) {}
    public void onPageFinished(WebView v, String u) {}
    public void onLoadResource(WebView v, String u) {}
    public void onPageCommitVisible(WebView v, String u) {}
    public void doUpdateVisitedHistory(WebView v, String u, boolean reload) {}
    public void onReceivedError(WebView v, int code, String d, String u) {}
    public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {}
    public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse e) {}
    public WebResourceResponse shouldInterceptRequest(WebView v, String u) { return null; }
    public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return null; }
    public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { return false; }
}
