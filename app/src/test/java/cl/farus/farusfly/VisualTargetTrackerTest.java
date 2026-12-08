package cl.farus.farusfly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public final class VisualTargetTrackerTest {
    @Test public void keepsIdForNearbyDetectionOfSameClass() {
        VisualTargetTracker tracker = new VisualTargetTracker();
        int firstId = onlyId(tracker.update(Collections.singletonList(
                candidate("PERSONA", 0.20f, 0.20f, 0.40f, 0.70f))));
        int secondId = onlyId(tracker.update(Collections.singletonList(
                candidate("PERSONA", 0.23f, 0.21f, 0.43f, 0.71f))));
        assertEquals(firstId, secondId);
    }

    @Test public void givesDifferentIdsToTwoBicycles() {
        VisualTargetTracker tracker = new VisualTargetTracker();
        List<VisualTargetTracker.Match> matches = tracker.update(Arrays.asList(
                candidate("BICICLETA", 0.05f, 0.30f, 0.25f, 0.65f),
                candidate("BICICLETA", 0.70f, 0.30f, 0.92f, 0.65f)));
        assertEquals(2, matches.size());
        assertFalse(matches.get(0).trackId == matches.get(1).trackId);
    }

    @Test public void ignoresClassesOutsideVisualFollowScope() {
        VisualTargetTracker tracker = new VisualTargetTracker();
        assertTrue(tracker.update(Collections.singletonList(
                candidate("AUTO", 0.20f, 0.20f, 0.50f, 0.60f))).isEmpty());
    }

    @Test public void expiresTrackAfterConsecutiveMissingFrames() {
        VisualTargetTracker tracker = new VisualTargetTracker();
        int id = onlyId(tracker.update(Collections.singletonList(
                candidate("MOTOCICLETA", 0.20f, 0.20f, 0.50f, 0.60f))));
        for (int frame = 0; frame < 6; frame++) tracker.update(Collections.emptyList());
        assertTrue(tracker.containsTrack(id));
        tracker.update(Collections.emptyList());
        assertFalse(tracker.containsTrack(id));
    }

    @Test public void reacquiresMovingPersonAfterShortOcclusion() {
        VisualTargetTracker tracker = new VisualTargetTracker();
        int id = onlyId(tracker.update(Collections.singletonList(
                candidate("PERSONA", 0.10f, 0.20f, 0.25f, 0.70f))));
        onlyId(tracker.update(Collections.singletonList(
                candidate("PERSONA", 0.16f, 0.20f, 0.31f, 0.70f))));
        tracker.update(Collections.emptyList());
        tracker.update(Collections.emptyList());
        int reacquiredId = onlyId(tracker.update(Collections.singletonList(
                candidate("PERSONA", 0.28f, 0.20f, 0.43f, 0.70f))));
        assertEquals(id, reacquiredId);
    }

    private static VisualTargetTracker.Candidate candidate(String label, float left, float top,
                                                             float right, float bottom) {
        return new VisualTargetTracker.Candidate(label, left, top, right, bottom);
    }

    private static int onlyId(List<VisualTargetTracker.Match> matches) {
        assertEquals(1, matches.size());
        return matches.get(0).trackId;
    }
}
