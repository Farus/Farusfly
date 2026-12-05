package cl.farus.farusfly;

import android.content.Context;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;

/** Captures ambient phone-microphone audio alongside a DJI microSD recording. */
final class AmbientAudioCapture {
    static final class Session {
        final File audioFile;
        final long audioStartElapsedNanos;
        final long audioEndElapsedNanos;
        final long videoStartElapsedNanos;
        final long videoEndElapsedNanos;

        Session(File audioFile, long audioStartElapsedNanos, long audioEndElapsedNanos,
                long videoStartElapsedNanos, long videoEndElapsedNanos) {
            this.audioFile = audioFile;
            this.audioStartElapsedNanos = audioStartElapsedNanos;
            this.audioEndElapsedNanos = audioEndElapsedNanos;
            this.videoStartElapsedNanos = videoStartElapsedNanos;
            this.videoEndElapsedNanos = videoEndElapsedNanos;
        }
    }

    private MediaRecorder recorder;
    private File audioFile;
    private long audioStartElapsedNanos;
    private long recorderStartEstimateElapsedNanos;
    private boolean voiceInputSelected;

    void start(Context context, File directory) throws IOException {
        if (recorder != null) throw new IllegalStateException("Audio is already recording");
        recorderStartEstimateElapsedNanos = 0L;
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta de audio.");
        }
        audioFile = new File(directory, "FarusFly_ambiente_" + System.currentTimeMillis() + ".m4a");
        MediaRecorder created = Build.VERSION.SDK_INT >= 31
                ? new MediaRecorder(context) : new MediaRecorder();
        try {
            try {
                prepareAndStart(created, MediaRecorder.AudioSource.VOICE_RECOGNITION);
                voiceInputSelected = true;
            } catch (IOException | RuntimeException voiceInputFailure) {
                try {
                    created.reset();
                } catch (RuntimeException resetFailure) {
                    voiceInputFailure.addSuppressed(resetFailure);
                    throw voiceInputFailure;
                }
                prepareAndStart(created, MediaRecorder.AudioSource.MIC);
                voiceInputSelected = false;
            }
            recorder = created;
            audioStartElapsedNanos = recorderStartEstimateElapsedNanos;
        } catch (IOException | RuntimeException failure) {
            try { created.reset(); } catch (RuntimeException ignored) { }
            try { created.release(); } catch (RuntimeException ignored) { }
            recorder = null;
            voiceInputSelected = false;
            if (audioFile != null) audioFile.delete();
            audioFile = null;
            if (failure instanceof IOException) throw (IOException) failure;
            throw new IOException("No se pudo iniciar el micrófono: " + failure.getClass().getSimpleName(), failure);
        }
    }

    private void prepareAndStart(MediaRecorder recorder, int source) throws IOException {
        recorder.setAudioSource(source);
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
        recorder.setAudioChannels(1);
        recorder.setAudioSamplingRate(48_000);
        recorder.setAudioEncodingBitRate(96_000);
        recorder.setOutputFile(audioFile.getAbsolutePath());
        recorder.prepare();
        long startCallElapsedNanos = SystemClock.elapsedRealtimeNanos();
        recorder.start();
        long startReturnElapsedNanos = SystemClock.elapsedRealtimeNanos();
        recorderStartEstimateElapsedNanos = startCallElapsedNanos
                + (startReturnElapsedNanos - startCallElapsedNanos) / 2L;
    }

    boolean isVoiceInputSelected() { return voiceInputSelected; }

    Session stop(long videoStartElapsedNanos, long videoEndElapsedNanos) {
        MediaRecorder active = recorder;
        recorder = null;
        boolean usable = false;
        long audioEndElapsedNanos = SystemClock.elapsedRealtimeNanos();
        if (active != null) {
            try {
                active.stop();
                usable = audioFile != null && audioFile.isFile() && audioFile.length() > 1024;
            } catch (RuntimeException ignored) {
                usable = false;
            } finally {
                try { active.reset(); } catch (RuntimeException ignored) { }
                try { active.release(); } catch (RuntimeException ignored) { }
            }
        }
        Session session = usable
                ? new Session(audioFile, audioStartElapsedNanos, audioEndElapsedNanos,
                        videoStartElapsedNanos, videoEndElapsedNanos) : null;
        if (!usable && audioFile != null) audioFile.delete();
        audioFile = null;
        audioStartElapsedNanos = 0L;
        recorderStartEstimateElapsedNanos = 0L;
        voiceInputSelected = false;
        return session;
    }

    void cancel() {
        MediaRecorder active = recorder;
        recorder = null;
        if (active != null) {
            try { active.stop(); } catch (RuntimeException ignored) { }
            try { active.reset(); } catch (RuntimeException ignored) { }
            try { active.release(); } catch (RuntimeException ignored) { }
        }
        if (audioFile != null) audioFile.delete();
        audioFile = null;
        audioStartElapsedNanos = 0L;
        recorderStartEstimateElapsedNanos = 0L;
        voiceInputSelected = false;
    }
}
