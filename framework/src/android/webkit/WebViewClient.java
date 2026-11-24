package android.webkit;

/** Callbacks are never made: nothing is loaded. */
public class WebViewClient {
    public static final int ERROR_UNKNOWN = -1, ERROR_HOST_LOOKUP = -2, ERROR_CONNECT = -6, ERROR_TIMEOUT = -8;
    public boolean shouldOverrideUrlLoading(WebView v, String u) { return false; }
    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return false; }
    public WebResourceResponse shouldInterceptRequest(WebView v, String u) { return null; }
    public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return null; }
    public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { return false; }
}
