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
            String[][] video = {{"video/avc", "avc"}, {"video/hevc", "hevc"}, {"video/x-vnd.on2.vp9", "vp9"}, {"video/av01", "av1"}};
            for (String[] m : video)
                if (Native.videoSupported(m[0])) list.add(new MediaCodecInfo("OMX.droine." + m[1] + ".decoder", m[0]));
            String[][] audio = {{MediaFormat.MIMETYPE_AUDIO_AAC, "aac"}, {"audio/opus", "opus"}, {"audio/flac", "flac"}, {"audio/mpeg", "mp3"}, {"audio/alac", "alac"}};
            for (String[] m : audio)
                if (Native.aacSupported(m[0])) list.add(new MediaCodecInfo("OMX.droine." + m[1] + ".decoder", m[0]));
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
