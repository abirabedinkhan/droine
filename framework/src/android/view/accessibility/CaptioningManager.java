package android.view.accessibility;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import java.util.Locale;

/** Caption settings. Windows has none Droine reads, so captions are off and use the default style. */
public class CaptioningManager {
    public CaptioningManager(Context c) {}

    public final boolean isEnabled() { return false; }
    public final String getRawLocale() { return null; }
    public final Locale getLocale() { return null; }
    public final float getFontScale() { return 1f; }
    public int getRawUserStyle() { return 0; }
    public CaptionStyle getUserStyle() { return CaptionStyle.DEFAULT; }
    public final boolean isSystemAudioCaptioningEnabled() { return false; }
    public final void setSystemAudioCaptioningEnabled(boolean on) {}
    public final boolean isSystemAudioCaptioningUiEnabled() { return false; }
    public final void setSystemAudioCaptioningUiEnabled(boolean on) {}
    public void addCaptioningChangeListener(CaptioningChangeListener l) {}
    public void removeCaptioningChangeListener(CaptioningChangeListener l) {}
    public boolean isCallCaptioningEnabled() { return false; }

    public abstract static class CaptioningChangeListener {
        public CaptioningChangeListener() {}
        public void onEnabledChanged(boolean enabled) {}
        public void onUserStyleChanged(CaptionStyle style) {}
        public void onLocaleChanged(Locale locale) {}
        public void onFontScaleChanged(float scale) {}
        public void onSystemAudioCaptioningChanged(boolean enabled) {}
        public void onSystemAudioCaptioningUiChanged(boolean enabled) {}
    }

    public static final class CaptionStyle {
        public static final int COLOR_UNSPECIFIED = 0x00FFFFFF, PRESET_CUSTOM = -1;
        public static final int EDGE_TYPE_UNSPECIFIED = -1, EDGE_TYPE_NONE = 0, EDGE_TYPE_OUTLINE = 1, EDGE_TYPE_DROP_SHADOW = 2, EDGE_TYPE_RAISED = 3, EDGE_TYPE_DEPRESSED = 4;
        public static final CaptionStyle DEFAULT = new CaptionStyle(Color.WHITE, Color.BLACK, EDGE_TYPE_NONE, Color.BLACK, COLOR_UNSPECIFIED, null);
        public static final CaptionStyle UNSPECIFIED = new CaptionStyle(COLOR_UNSPECIFIED, COLOR_UNSPECIFIED, EDGE_TYPE_UNSPECIFIED, COLOR_UNSPECIFIED, COLOR_UNSPECIFIED, null);
        public static final CaptionStyle[] PRESETS = {
            DEFAULT,
            new CaptionStyle(Color.BLACK, Color.WHITE, EDGE_TYPE_NONE, Color.BLACK, COLOR_UNSPECIFIED, null),
            new CaptionStyle(Color.YELLOW, Color.BLACK, EDGE_TYPE_NONE, Color.BLACK, COLOR_UNSPECIFIED, null),
            new CaptionStyle(Color.YELLOW, Color.BLUE, EDGE_TYPE_NONE, Color.BLACK, COLOR_UNSPECIFIED, null),
            UNSPECIFIED,
        };
        public final int foregroundColor, backgroundColor, edgeType, edgeColor, windowColor;
        public final String mRawTypeface;

        private CaptionStyle(int fg, int bg, int edge, int edgeColor, int window, String typeface) {
            foregroundColor = fg; backgroundColor = bg; edgeType = edge; this.edgeColor = edgeColor; windowColor = window; mRawTypeface = typeface;
        }
        public static boolean hasColor(int c) { return c >>> 24 != 0 || (c & 0xFFFF00) == 0; }
        public CaptionStyle applyStyle(CaptionStyle o) {
            return new CaptionStyle(o.hasForegroundColor() ? o.foregroundColor : foregroundColor, o.hasBackgroundColor() ? o.backgroundColor : backgroundColor,
                o.hasEdgeType() ? o.edgeType : edgeType, o.hasEdgeColor() ? o.edgeColor : edgeColor, o.hasWindowColor() ? o.windowColor : windowColor,
                o.mRawTypeface != null ? o.mRawTypeface : mRawTypeface);
        }
        public boolean hasBackgroundColor() { return hasColor(backgroundColor); }
        public boolean hasForegroundColor() { return hasColor(foregroundColor); }
        public boolean hasEdgeType() { return edgeType != EDGE_TYPE_UNSPECIFIED; }
        public boolean hasEdgeColor() { return hasColor(edgeColor); }
        public boolean hasWindowColor() { return hasColor(windowColor); }
        public Typeface getTypeface() { return mRawTypeface == null ? null : Typeface.create(mRawTypeface, Typeface.NORMAL); }
        public static CaptionStyle getCustomStyle(ContentResolver r) { return DEFAULT; }
    }
}
