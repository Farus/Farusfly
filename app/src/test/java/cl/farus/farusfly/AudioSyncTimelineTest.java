package cl.farus.farusfly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class AudioSyncTimelineTest {
    @Test public void positiveOffsetDelaysAudio() {
        AudioSyncTimeline timeline = AudioSyncTimeline.create(
                1_000_000_000L, 6_000_000_000L,
                1_000_000_000L, 6_000_000_000L,
                0L, 0L, 5_000_000L, 5_000_000L, 120L);
        assertEquals(120_000L, timeline.toVideoTimeUs(0L));
    }

    @Test public void negativeOffsetAdvancesAudio() {
        AudioSyncTimeline timeline = AudioSyncTimeline.create(
                1_000_000_000L, 6_000_000_000L,
                1_000_000_000L, 6_000_000_000L,
                0L, 0L, 5_000_000L, 5_000_000L, -80L);
        assertEquals(-80_000L, timeline.toVideoTimeUs(0L));
        assertTrue(timeline.isBeforeVideo(timeline.toVideoTimeUs(0L)));
    }

    @Test public void clockScaleCorrectsDurationDrift() {
        AudioSyncTimeline timeline = AudioSyncTimeline.create(
                1_000_000_000L, 6_000_000_000L,
                1_000_000_000L, 6_000_000_000L,
                0L, 0L, 5_005_000L, 5_000_000L, 0L);
        assertEquals(0.999001, timeline.getClockScaleForTest(), 0.00001);
        assertEquals(5_000_000L, timeline.toVideoTimeUs(5_005_000L));
    }
}
