package cl.farus.farusfly;

/** Maps phone-audio sample timestamps onto the DJI video's media timeline. */
final class AudioSyncTimeline {
    private static final double MIN_CLOCK_SCALE = 0.995;
    private static final double MAX_CLOCK_SCALE = 1.005;
    private final long audioOriginInVideoUs;
    private final long videoStartUs;
    private final long videoEndUs;
    private final double audioToVideoScale;

    private AudioSyncTimeline(long audioOriginInVideoUs, long videoStartUs,
                              long videoEndUs, double audioToVideoScale) {
        this.audioOriginInVideoUs = audioOriginInVideoUs;
        this.videoStartUs = videoStartUs;
        this.videoEndUs = videoEndUs;
        this.audioToVideoScale = audioToVideoScale;
    }

    static AudioSyncTimeline create(long audioStartElapsedNanos, long audioEndElapsedNanos,
                                    long videoStartElapsedNanos, long videoEndElapsedNanos,
                                    long firstAudioSampleUs, long firstVideoSampleUs,
                                    long audioDurationUs, long videoDurationUs,
                                    long manualOffsetMs) {
        double videoUsPerWallUs = 1.0;
        double audioToVideoScale = 1.0;
        long audioWallDurationUs = (audioEndElapsedNanos - audioStartElapsedNanos) / 1_000L;
        long videoWallDurationUs = (videoEndElapsedNanos - videoStartElapsedNanos) / 1_000L;
        boolean validDurations = audioDurationUs > 0L && videoDurationUs > 0L
                && audioDurationUs < Long.MAX_VALUE && videoDurationUs < Long.MAX_VALUE
                && audioWallDurationUs > 0L && videoWallDurationUs > 0L;
        if (validDurations) {
            videoUsPerWallUs = videoDurationUs / (double) videoWallDurationUs;
            double audioUsPerWallUs = audioDurationUs / (double) audioWallDurationUs;
            if (audioUsPerWallUs > 0.0 && videoUsPerWallUs > 0.0) {
                audioToVideoScale = videoUsPerWallUs / audioUsPerWallUs;
                audioToVideoScale = Math.max(MIN_CLOCK_SCALE,
                        Math.min(MAX_CLOCK_SCALE, audioToVideoScale));
            }
        }

        double startDeltaUs = (audioStartElapsedNanos - videoStartElapsedNanos) / 1_000.0;
        long safeAdjustmentMs = Math.max(-10_000L, Math.min(10_000L, manualOffsetMs));
        long originUs = firstVideoSampleUs + Math.round(startDeltaUs * videoUsPerWallUs)
                - Math.round(firstAudioSampleUs * audioToVideoScale)
                + safeAdjustmentMs * 1_000L;
        long endUs = videoDurationUs >= Long.MAX_VALUE - Math.max(0L, firstVideoSampleUs)
                ? Long.MAX_VALUE : firstVideoSampleUs + videoDurationUs;
        return new AudioSyncTimeline(originUs, firstVideoSampleUs, endUs, audioToVideoScale);
    }

    long toVideoTimeUs(long audioSampleTimeUs) {
        return Math.round(audioSampleTimeUs * audioToVideoScale) + audioOriginInVideoUs;
    }

    boolean isBeforeVideo(long videoTimeUs) {
        return videoTimeUs < videoStartUs;
    }

    boolean isAtOrAfterVideoEnd(long videoTimeUs) {
        return videoTimeUs >= videoEndUs;
    }

    double getClockScaleForTest() {
        return audioToVideoScale;
    }
}
