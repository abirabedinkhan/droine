package android.renderscript;

import android.content.Context;

/** Only blurring of bitmaps is provided. */
public class RenderScript {
    public static final int CREATE_FLAG_NONE = 0;
    public enum ContextType { NORMAL, DEBUG, PROFILE }
    public enum Priority { LOW, NORMAL }
    public static class RSMessageHandler implements Runnable { protected int[] mData; protected int mID, mLength; public void run() {} }
    public static class RSErrorHandler implements Runnable { protected String mErrorMessage; protected int mErrorNum; public void run() {} }
    RenderScript() {}
    public static RenderScript create(Context c) { return new RenderScript(); }
    public static RenderScript create(Context c, ContextType t) { return new RenderScript(); }
    public static RenderScript create(Context c, ContextType t, int f) { return new RenderScript(); }
    public static RenderScript createMultiContext(Context c, ContextType t, int f, int api) { return new RenderScript(); }
    public static void releaseAllContexts() {}
    public static long getMinorVersion() { return 0; }
    public void setMessageHandler(RSMessageHandler h) {}
    public void setErrorHandler(RSErrorHandler h) {}
    public void setPriority(Priority p) {}
    public void contextDump() {}
    public void finish() {}
    public void destroy() {}
}
