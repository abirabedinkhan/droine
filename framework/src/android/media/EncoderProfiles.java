package android.media;

import java.util.List;

/** The recording settings of one quality: one video and one audio profile. */
public final class EncoderProfiles {
    private final int duration, format;
    private final List<VideoProfile> video;
    private final List<AudioProfile> audio;
    EncoderProfiles(CamcorderProfile p) {
        duration = p.duration;
        format = p.fileFormat;
        video = List.of(new VideoProfile(p.videoCodec, p.videoFrameWidth, p.videoFrameHeight, p.videoFrameRate, p.videoBitRate));
        audio = List.of(new AudioProfile(p.audioCodec, p.audioChannels, p.audioSampleRate, p.audioBitRate));
    }
    public int getDefaultDurationSeconds() { return duration; }
    public int getRecommendedFileFormat() { return format; }
    public List<VideoProfile> getVideoProfiles() { return video; }
    public List<AudioProfile> getAudioProfiles() { return audio; }

    public static final class VideoProfile {
        public static final int HDR_NONE = 0, HDR_HLG = 1, HDR_HDR10 = 2, HDR_HDR10PLUS = 3, HDR_DOLBY_VISION = 4;
        public static final int YUV_420 = 0, YUV_422 = 1, YUV_444 = 2;
        private final int codec, width, height, frameRate, bitrate;
        VideoProfile(int codec, int width, int height, int frameRate, int bitrate) { this.codec = codec; this.width = width; this.height = height; this.frameRate = frameRate; this.bitrate = bitrate; }
        public int getCodec() { return codec; }
        public String getMediaType() { return codec == MediaRecorder.VideoEncoder.H264 ? MediaFormat.MIMETYPE_VIDEO_AVC : "video/unknown"; }
        public int getBitrate() { return bitrate; }
        public int getFrameRate() { return frameRate; }
        public int getWidth() { return width; }
        public int getHeight() { return height; }
        /** AVCProfileHigh. */
        public int getProfile() { return 8; }
        public int getBitDepth() { return 8; }
        public int getChromaSubsampling() { return YUV_420; }
        public int getHdrFormat() { return HDR_NONE; }
    }
    public static final class AudioProfile {
        private final int codec, channels, sampleRate, bitrate;
        AudioProfile(int codec, int channels, int sampleRate, int bitrate) { this.codec = codec; this.channels = channels; this.sampleRate = sampleRate; this.bitrate = bitrate; }
        public int getCodec() { return codec; }
        public String getMediaType() { return codec == MediaRecorder.AudioEncoder.AAC ? MediaFormat.MIMETYPE_AUDIO_AAC : "audio/unknown"; }
        public int getBitrate() { return bitrate; }
        public int getSampleRate() { return sampleRate; }
        public int getChannels() { return channels; }
        /** AACObjectLC. */
        public int getProfile() { return 2; }
    }
}
