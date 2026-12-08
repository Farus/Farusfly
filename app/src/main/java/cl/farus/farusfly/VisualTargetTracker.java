package cl.farus.farusfly;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Associates supported visual detections between frames; it has no aircraft-control access. */
final class VisualTargetTracker {
    private static final float MIN_IOU = 0.18f;
    private static final float MAX_CENTER_DISTANCE = 0.18f;
    private static final int MAX_MISSED_FRAMES = 6;
    private static final float NEW_POSITION_WEIGHT = 0.65f;
    private static final float VELOCITY_WEIGHT = 0.45f;

    static final class Candidate {
        final String label;
        final float left;
        final float top;
        final float right;
        final float bottom;

        Candidate(String label, float left, float top, float right, float bottom) {
            this.label = normalizeLabel(label);
            this.left = clamp(left);
            this.top = clamp(top);
            this.right = clamp(right);
            this.bottom = clamp(bottom);
        }
    }

    static final class Match {
        final int candidateIndex;
        final int trackId;

        Match(int candidateIndex, int trackId) {
            this.candidateIndex = candidateIndex;
            this.trackId = trackId;
        }
    }

    private static final class Track {
        final int id;
        final String label;
        float left;
        float top;
        float right;
        float bottom;
        float velocityX;
        float velocityY;
        int missedFrames;

        Track(int id, Candidate candidate) {
            this.id = id;
            this.label = candidate.label;
            left = candidate.left;
            top = candidate.top;
            right = candidate.right;
            bottom = candidate.bottom;
        }

        void update(Candidate candidate) {
            float previousCenterX = (left + right) * 0.5f;
            float previousCenterY = (top + bottom) * 0.5f;
            float candidateCenterX = (candidate.left + candidate.right) * 0.5f;
            float candidateCenterY = (candidate.top + candidate.bottom) * 0.5f;
            velocityX = velocityX * (1f - VELOCITY_WEIGHT)
                    + (candidateCenterX - previousCenterX) * VELOCITY_WEIGHT;
            velocityY = velocityY * (1f - VELOCITY_WEIGHT)
                    + (candidateCenterY - previousCenterY) * VELOCITY_WEIGHT;
            left = blend(left, candidate.left);
            top = blend(top, candidate.top);
            right = blend(right, candidate.right);
            bottom = blend(bottom, candidate.bottom);
            missedFrames = 0;
        }
    }

    private final List<Track> tracks = new ArrayList<>();
    private int nextTrackId = 1;

    List<Match> update(List<Candidate> candidates) {
        for (Track track : tracks) track.missedFrames++;
        Set<Integer> usedTrackIds = new HashSet<>();
        List<Match> matches = new ArrayList<>();

        for (int candidateIndex = 0; candidateIndex < candidates.size(); candidateIndex++) {
            Candidate candidate = candidates.get(candidateIndex);
            if (!isTrackable(candidate.label) || !isValid(candidate)) continue;
            Track best = null;
            float bestScore = Float.NEGATIVE_INFINITY;
            for (Track track : tracks) {
                if (usedTrackIds.contains(track.id) || !track.label.equals(candidate.label)) continue;
                float overlap = iou(track, candidate);
                float distance = predictedCenterDistance(track, candidate);
                float allowedDistance = MAX_CENTER_DISTANCE + track.missedFrames * 0.035f;
                if (overlap < MIN_IOU && distance > allowedDistance) continue;
                float score = overlap - distance * 0.35f;
                if (score > bestScore) {
                    best = track;
                    bestScore = score;
                }
            }
            if (best == null) {
                best = new Track(nextTrackId++, candidate);
                tracks.add(best);
            } else {
                best.update(candidate);
            }
            usedTrackIds.add(best.id);
            matches.add(new Match(candidateIndex, best.id));
        }

        Iterator<Track> iterator = tracks.iterator();
        while (iterator.hasNext()) {
            Track track = iterator.next();
            if (track.missedFrames > MAX_MISSED_FRAMES) iterator.remove();
        }
        return matches;
    }

    boolean containsTrack(int trackId) {
        for (Track track : tracks) if (track.id == trackId) return true;
        return false;
    }

    void reset() {
        tracks.clear();
        nextTrackId = 1;
    }

    static boolean isTrackable(String label) {
        String normalized = normalizeLabel(label);
        return "PERSONA".equals(normalized)
                || "BICICLETA".equals(normalized)
                || "MOTOCICLETA".equals(normalized);
    }

    private static boolean isValid(Candidate candidate) {
        return candidate.right > candidate.left && candidate.bottom > candidate.top;
    }

    private static float iou(Track track, Candidate candidate) {
        float left = Math.max(track.left, candidate.left);
        float top = Math.max(track.top, candidate.top);
        float right = Math.min(track.right, candidate.right);
        float bottom = Math.min(track.bottom, candidate.bottom);
        float intersection = Math.max(0f, right - left) * Math.max(0f, bottom - top);
        float trackArea = Math.max(0f, track.right - track.left) * Math.max(0f, track.bottom - track.top);
        float candidateArea = Math.max(0f, candidate.right - candidate.left)
                * Math.max(0f, candidate.bottom - candidate.top);
        float union = trackArea + candidateArea - intersection;
        return union <= 0f ? 0f : intersection / union;
    }

    private static float predictedCenterDistance(Track track, Candidate candidate) {
        float predictionSteps = Math.min(3, Math.max(1, track.missedFrames));
        float predictedCenterX = (track.left + track.right) * 0.5f
                + track.velocityX * predictionSteps;
        float predictedCenterY = (track.top + track.bottom) * 0.5f
                + track.velocityY * predictionSteps;
        float dx = predictedCenterX - (candidate.left + candidate.right) * 0.5f;
        float dy = predictedCenterY - (candidate.top + candidate.bottom) * 0.5f;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static float blend(float previous, float current) {
        return previous * (1f - NEW_POSITION_WEIGHT) + current * NEW_POSITION_WEIGHT;
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private static String normalizeLabel(String label) {
        return label == null ? "" : label.trim().toUpperCase(Locale.ROOT);
    }
}
