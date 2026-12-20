package eu.siacs.conversations.utils;

/** Per-send choices; uploading a batch must not change the user's global settings. */
public enum MediaQuality {
    STANDARD(1600, 500 * 1024, 80, 720, 2_000_000),
    HD(2560, 2 * 1024 * 1024, 90, 1080, 6_000_000);

    public final int imageResolution;
    public final long imageBytes;
    public final int imageQuality;
    public final int videoResolution;
    public final long videoBitrate;

    MediaQuality(int imageResolution, long imageBytes, int imageQuality,
                 int videoResolution, long videoBitrate) {
        this.imageResolution = imageResolution;
        this.imageBytes = imageBytes;
        this.imageQuality = imageQuality;
        this.videoResolution = videoResolution;
        this.videoBitrate = videoBitrate;
    }

    public static MediaQuality from(String value) {
        return HD.name().equals(value) ? HD : STANDARD;
    }
}
