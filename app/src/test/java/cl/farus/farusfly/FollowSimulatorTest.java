package cl.farus.farusfly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class FollowSimulatorTest {
    @Test public void noTargetAlwaysBlocksMovement() {
        FollowSimulator.Result result = new FollowSimulator().update(0.5, 0.2, false, 100);
        assertEquals(0.0, result.yaw, 0.0);
        assertEquals(0.0, result.forward, 0.0);
        assertTrue(result.state.contains("CONTROL BLOQUEADO"));
    }

    @Test public void visibleTargetOnlyProducesBoundedImagePlaneYaw() {
        FollowSimulator simulator = new FollowSimulator();
        FollowSimulator.Result result = null;
        for (int frame = 0; frame < 30; frame++) {
            result = simulator.update(1.0, 0.3, true, frame * 100L);
        }
        assertTrue(Math.abs(result.yaw) <= 0.25);
        assertEquals(0.0, result.forward, 0.0);
        assertTrue(result.state.contains("SIN MOVIMIENTO REAL"));
    }

    @Test public void invalidOrStaleTargetCannotProduceForwardMotion() {
        FollowSimulator simulator = new FollowSimulator();
        simulator.update(0.9, 0.2, true, 0);
        FollowSimulator.Result stale = simulator.update(0.1, 0.2, true, 2001);
        FollowSimulator.Result invalid = simulator.update(Double.NaN, 0.2, true, 2100);
        assertEquals(0.0, stale.forward, 0.0);
        assertEquals(0.0, invalid.forward, 0.0);
        assertTrue(invalid.state.contains("CONTROL BLOQUEADO"));
    }
}
