package cl.farus.farusfly;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Copies drone video and phone AAC into one MP4 without re-encoding the 4K video. */
final class VideoAudioSynchronizer {
    private VideoAudioSynchronizer() { }

    static File merge(File videoFile, AmbientAudioCapture.Session session, File outputDirectory)
            throws IOException {
        return merge(videoFile, session, outputDirectory, 0L);
    }

    static File merge(File videoFile, AmbientAudioCapture.Session session, File outputDirectory,
                      long manualOffsetMs) throws IOException {
        if (session == null || !session.audioFile.isFile()) {
            throw new IOException("No hay audio ambiente para sincronizar.");
        }
        if (!videoFile.isFile() || videoFile.length() == 0) {
            throw new IOException("El video DJI está vacío.");
        }
        if (!outputDirectory.exists() && !outputDirectory.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta temporal.");
        }

        MediaExtractor video = new MediaExtractor();
        MediaExtractor audio = new MediaExtractor();
        MediaMuxer muxer = null;
        boolean muxerStarted = false;
        File output = new File(outputDirectory, baseName(videoFile.getName()) + "_con_audio.mp4");
        output.delete();
        try {
            video.setDataSource(videoFile.getAbsolutePath());
            audio.setDataSource(session.audioFile.getAbsolutePath());
            int videoSourceTrack = findTrack(video, "video/");
            int audioSourceTrack = findTrack(audio, "audio/");
            if (videoSourceTrack < 0) throw new IOException("No se encontró la pista de video DJI.");
            if (audioSourceTrack < 0) throw new IOException("No se encontró la pista AAC del teléfono.");

            MediaFormat videoFormat = video.getTrackFormat(videoSourceTrack);
            MediaFormat audioFormat = audio.getTrackFormat(audioSourceTrack);
            video.selectTrack(videoSourceTrack);
            audio.selectTrack(audioSourceTrack);
            long firstVideoSampleUs = video.getSampleTime();
            long firstAudioSampleUs = audio.getSampleTime();
            if (firstVideoSampleUs < 0L || firstAudioSampleUs < 0L) {
                throw new IOException("Una de las pistas no contiene muestras para sincronizar.");
            }
            long videoDurationUs = getDuration(videoFormat);
            long audioDurationUs = getDuration(audioFormat);
            AudioSyncTimeline timeline = AudioSyncTimeline.create(
                    session.audioStartElapsedNanos, session.audioEndElapsedNanos,
                    session.videoStartElapsedNanos, session.videoEndElapsedNanos,
                    firstAudioSampleUs, firstVideoSampleUs, audioDurationUs, videoDurationUs,
                    manualOffsetMs);

            muxer = new MediaMuxer(output.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int videoOutputTrack = muxer.addTrack(videoFormat);
            int audioOutputTrack = muxer.addTrack(audioFormat);
            muxer.start();
            muxerStarted = true;

            ByteBuffer videoBuffer = ByteBuffer.allocateDirect(bufferCapacity(videoFormat));
            ByteBuffer audioBuffer = ByteBuffer.allocateDirect(bufferCapacity(audioFormat));
            MediaCodec.BufferInfo videoInfo = new MediaCodec.BufferInfo();
            MediaCodec.BufferInfo audioInfo = new MediaCodec.BufferInfo();
            while (true) {
                long videoTimeUs = video.getSampleTime();
                long audioTimeUs = nextAudioTime(audio, timeline);
                if (videoTimeUs < 0L && audioTimeUs < 0L) break;
                if (videoTimeUs >= 0L && (audioTimeUs < 0L || videoTimeUs <= audioTimeUs)) {
                    if (timeline.isAtOrAfterVideoEnd(videoTimeUs)) break;
                    videoBuffer.clear();
                    int size = video.readSampleData(videoBuffer, 0);
                    if (size < 0) break;
                    videoInfo.set(0, size, videoTimeUs, video.getSampleFlags());
                    muxer.writeSampleData(videoOutputTrack, videoBuffer, videoInfo);
                    video.advance();
                } else {
                    long sourceTimeUs = audio.getSampleTime();
                    long adjustedTimeUs = timeline.toVideoTimeUs(sourceTimeUs);
                    audioBuffer.clear();
                    int size = audio.readSampleData(audioBuffer, 0);
                    if (size < 0) break;
                    audioInfo.set(0, size, adjustedTimeUs, audio.getSampleFlags());
                    muxer.writeSampleData(audioOutputTrack, audioBuffer, audioInfo);
                    audio.advance();
                }
            }
            muxer.stop();
            muxerStarted = false;
            if (!output.isFile() || output.length() == 0) {
                throw new IOException("El MP4 sincronizado quedó vacío.");
            }
            return output;
        } catch (IOException failure) {
            output.delete();
            throw failure;
        } catch (RuntimeException failure) {
            output.delete();
            throw new IOException("Falló la sincronización MP4: "
                    + failure.getClass().getSimpleName(), failure);
        } finally {
            if (muxer != null) {
                if (muxerStarted) {
                    try { muxer.stop(); } catch (RuntimeException ignored) { }
                }
                try { muxer.release(); } catch (RuntimeException ignored) { }
            }
            try { video.release(); } catch (RuntimeException ignored) { }
            try { audio.release(); } catch (RuntimeException ignored) { }
        }
    }

    private static long nextAudioTime(MediaExtractor audio, AudioSyncTimeline timeline) {
        while (true) {
            long sampleTimeUs = audio.getSampleTime();
            if (sampleTimeUs < 0L) return -1L;
            long adjusted = timeline.toVideoTimeUs(sampleTimeUs);
            if (timeline.isBeforeVideo(adjusted)) {
                audio.advance();
                continue;
            }
            if (timeline.isAtOrAfterVideoEnd(adjusted)) return -1L;
            return adjusted;
        }
    }

    private static long getDuration(MediaFormat format) {
        return format.containsKey(MediaFormat.KEY_DURATION)
                ? format.getLong(MediaFormat.KEY_DURATION) : Long.MAX_VALUE;
    }

    private static int findTrack(MediaExtractor extractor, String prefix) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(prefix)) return i;
        }
        return -1;
    }

    private static int bufferCapacity(MediaFormat format) {
        int requested = format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)
                ? format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) : 0;
        return Math.max(8 * 1_048_576, Math.min(32 * 1_048_576, requested + 262_144));
    }

    private static String baseName(String name) {
        int extension = name.lastIndexOf('.');
        return extension > 0 ? name.substring(0, extension) : name;
    }
}
