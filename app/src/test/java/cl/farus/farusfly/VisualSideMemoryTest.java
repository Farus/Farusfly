package cl.farus.farusfly;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class VisualSideMemoryTest {
    @Test public void retainsLeftCueForConfiguredWindow() {
        VisualSideMemory memory = new VisualSideMemory(3500L);
        assertTrue(memory.observe(1000L, true, false).left);
        assertTrue(memory.snapshot(4499L).left);
        assertFalse(memory.snapshot(4501L).left);
    }

    @Test public void sidesExpireIndependently() {
        VisualSideMemory memory = new VisualSideMemory(1000L);
        memory.observe(100L, true, false);
        memory.observe(700L, false, true);
        VisualSideMemory.Snapshot snapshot = memory.snapshot(1200L);
        assertFalse(snapshot.left);
        assertTrue(snapshot.right);
    }

    @Test public void resetRemovesEveryReminder() {
        VisualSideMemory memory = new VisualSideMemory(5000L);
        memory.observe(100L, true, true);
        memory.reset();
        VisualSideMemory.Snapshot snapshot = memory.snapshot(101L);
        assertFalse(snapshot.left);
        assertFalse(snapshot.right);
    }
}
