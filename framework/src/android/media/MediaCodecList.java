package android.media;

import dev.droine.host.Native;
import java.util.ArrayList;

/** The decoders of Windows. */
public final class MediaCodecList {
    public static final int REGULAR_CODECS = 0, ALL_CODECS = 1;
    private static ArrayList<MediaCodecInfo> list;
    public MediaCodecList(int kind) {}
    static synchronized ArrayList<MediaCodecInfo> all() {
        if (list == null) {
            list = new ArrayList<>();
            for (String m : new String[] {"video/avc", "video/hevc", "video/x-vnd.on2.vp9"})
                if (Native.videoSupported(m)) list.add(new MediaCodecInfo("OMX.droine." + (m.endsWith("vp9") ? "vp9" : m.substring(6)) + ".decoder", m));
            if (Native.aacSupported()) list.add(new MediaCodecInfo("OMX.droine.aac.decoder", MediaFormat.MIMETYPE_AUDIO_AAC));
        }
        return list;
    }
    static MediaCodecInfo decoder(String mime) {
        for (MediaCodecInfo i : all()) if (i.getSupportedTypes()[0].equalsIgnoreCase(mime)) return i;
        return null;
    }
    public static int getCodecCount() { return all().size(); }
    public static MediaCodecInfo getCodecInfoAt(int i) { if (i < 0 || i >= all().size()) throw new IllegalArgumentException(); return all().get(i); }
    public MediaCodecInfo[] getCodecInfos() { return all().toArray(new MediaCodecInfo[0]); }
    public String findDecoderForFormat(MediaFormat f) { MediaCodecInfo i = decoder(f.getString(MediaFormat.KEY_MIME)); return i == null ? null : i.getName(); }
    public String findEncoderForFormat(MediaFormat f) { return null; }
}
