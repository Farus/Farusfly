package cl.farus.farusfly;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class AutonomousFlightSimulatorTest {
    @Test public void autonomousPracticeMovesButNeverCollides() {
        AutonomousFlightSimulator simulator = new AutonomousFlightSimulator();
        AutonomousFlightSimulator.Snapshot start = simulator.snapshot();
        boolean avoidedObstacle = false;
        AutonomousFlightSimulator.Snapshot current = start;
        for (int frame = 0; frame < 1200; frame++) {
            current = simulator.step(0.1);
            avoidedObstacle |= current.state.contains("EVITANDO") || current.state.contains("DETENIDO");
            assertFalse(current.collision);
        }
        assertTrue(Math.hypot(current.droneEastM - start.droneEastM,
                current.droneNorthM - start.droneNorthM) > 1.0);
        assertTrue(avoidedObstacle);
    }

    @Test public void worldContainsRequestedVirtualHazards() {
        AutonomousFlightSimulator.Snapshot snapshot = new AutonomousFlightSimulator().snapshot();
        String labels = snapshot.obstacles.toString();
        boolean tree = false;
        boolean branches = false;
        boolean wall = false;
        for (AutonomousFlightSimulator.Obstacle obstacle : snapshot.obstacles) {
            tree |= "ÁRBOL".equals(obstacle.label);
            branches |= "RAMAS".equals(obstacle.label);
            wall |= "MURALLA".equals(obstacle.label);
        }
        assertTrue(tree && branches && wall);
    }
}
