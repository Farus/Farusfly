package cl.farus.farusfly;

import android.content.Context;
import android.media.MediaRecorder;
import android.media.audiofx.NoiseSuppressor;
import android.os.Build;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;

/** Captures ambient phone-microphone audio alongside a DJI microSD recording. */
final class AmbientAudioCapture {
    static final class Session {
        final File audioFile;
        final long audioStartElapsedNanos;
        final long videoStartElapsedNanos;

        Session(File audioFile, long audioStartElapsedNanos, long videoStartElapsedNanos) {
            this.audioFile = audioFile;
            this.audioStartElapsedNanos = audioStartElapsedNanos;
            this.videoStartElapsedNanos = videoStartElapsedNanos;
        }
    }

    private MediaRecorder recorder;
    private NoiseSuppressor noiseSuppressor;
    private File audioFile;
    private long audioStartElapsedNanos;
    private boolean noiseSuppressionEnabled;

    void start(Context context, File directory) throws IOException {
        if (recorder != null) throw new IllegalStateException("Audio is already recording");
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("No se pudo crear la carpeta de audio.");
        audioFile = new File(directory, "FarusFly_ambiente_" + System.currentTimeMillis() + ".m4a");
        MediaRecorder created = Build.VERSION.SDK_INT >= 31
                ? new MediaRecorder(context) : new MediaRecorder();
        try {
            created.setAudioSource(MediaRecorder.AudioSource.MIC);
            created.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            created.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            created.setAudioChannels(1);
            created.setAudioSamplingRate(48_000);
            created.setAudioEncodingBitRate(96_000);
            created.setOutputFile(audioFile.getAbsolutePath());
            created.prepare();
            recorder = created;
            enableNoiseSuppression(created.getAudioSessionId());
            created.start();
            audioStartElapsedNanos = SystemClock.elapsedRealtimeNanos();
        } catch (IOException | RuntimeException failure) {
            releaseEffect();
            try { created.reset(); } catch (RuntimeException ignored) { }
            try { created.release(); } catch (RuntimeException ignored) { }
            recorder = null;
            if (audioFile != null) audioFile.delete();
            audioFile = null;
            if (failure instanceof IOException) throw (IOException) failure;
            throw new IOException("No se pudo iniciar el micr�fono: " + failure.getClass().getSimpleName(), failure);
        }
    }

    boolean isNoiseSuppressionEnabled() { return noiseSuppressionEnabled; }

    Session stop(long videoStartElapsedNanos) {
        MediaRecorder active = recorder;
        recorder = null;
        boolean usable = false;
        if (active != null) {
            try {
                active.stop();
                usable = audioFile != null && audioFile.isFile() && audioFile.length() > 1024;
            } catch (RuntimeException ignored) {
                usable = false;
            } finally {
                releaseEffect();
                try { active.reset(); } catch (RuntimeException ignored) { }
                try { active.release(); } catch (RuntimeException ignored) { }
            }
        }
        Session session = usable
                ? new Session(audioFile, audioStartElapsedNanos, videoStartElapsedNanos) : null;
        if (!usable && audioFile != null) audioFile.delete();
        audioFile = null;
        audioStartElapsedNanos = 0L;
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
        releaseEffect();
        if (audioFile != null) audioFile.delete();
        audioFile = null;
        audioStartElapsedNanos = 0L;
    }

    private void enableNoiseSuppression(int audioSessionId) {
        noiseSuppressionEnabled = false;
        if (!NoiseSuppressor.isAvailable()) return;
        try {
            noiseSuppressor = NoiseSuppressor.create(audioSessionId);
            if (noiseSuppressor != null) {
                noiseSuppressor.setEnabled(true);
                noiseSuppressionEnabled = noiseSuppressor.getEnabled();
            }
        } catch (RuntimeException ignored) {
            releaseEffect();
        }
    }

    private void releaseEffect() {
        NoiseSuppressor effect = noiseSuppressor;
        noiseSuppressor = null;
        noiseSuppressionEnabled = false;
        if (effect != null) {
            try { effect.setEnabled(false); } catch (RuntimeException ignored) { }
            try { effect.release(); } catch (RuntimeException ignored) { }
        }
    }
}

