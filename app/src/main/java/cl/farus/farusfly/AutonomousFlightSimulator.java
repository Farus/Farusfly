package cl.farus.farusfly;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Deterministic 2-D autonomous practice world. It has no DJI SDK dependency. */
public final class AutonomousFlightSimulator {
    private static final double DRONE_RADIUS_M = 1.0;
    private static final double SAFETY_MARGIN_M = 2.0;
    private static final double FOLLOW_DISTANCE_M = 10.0;
    private static final double MAX_SPEED_MPS = 3.0;
    private static final double WORLD_LIMIT_M = 46.0;

    public static final class Obstacle {
        public final String label;
        public final double eastM;
        public final double northM;
        public final double radiusM;

        Obstacle(String label, double eastM, double northM, double radiusM) {
            this.label = label;
            this.eastM = eastM;
            this.northM = northM;
            this.radiusM = radiusM;
        }
    }

    public static final class Snapshot {
        public final double droneEastM;
        public final double droneNorthM;
        public final double targetEastM;
        public final double targetNorthM;
        public final double altitudeM;
        public final double minimumClearanceM;
        public final String state;
        public final boolean collision;
        public final List<Obstacle> obstacles;

        Snapshot(double droneEastM, double droneNorthM, double targetEastM,
                 double targetNorthM, double altitudeM, double minimumClearanceM,
                 String state, boolean collision, List<Obstacle> obstacles) {
            this.droneEastM = droneEastM;
            this.droneNorthM = droneNorthM;
            this.targetEastM = targetEastM;
            this.targetNorthM = targetNorthM;
            this.altitudeM = altitudeM;
            this.minimumClearanceM = minimumClearanceM;
            this.state = state;
            this.collision = collision;
            this.obstacles = obstacles;
        }
    }

    private final List<Obstacle> obstacles;
    private double droneEastM;
    private double droneNorthM;
    private double targetEastM;
    private double targetNorthM = 30.0;
    private double elapsedSeconds;
    private int preferredAvoidanceSide = 1;
    private String state = "LISTO · CONTROL AUTÓNOMO VIRTUAL";

    public AutonomousFlightSimulator() {
        List<Obstacle> world = new ArrayList<>();
        world.add(new Obstacle("MURALLA", 0.0, 12.0, 4.0));
        world.add(new Obstacle("ÁRBOL", 11.0, 20.0, 3.2));
        world.add(new Obstacle("RAMAS", -10.0, 24.0, 2.8));
        obstacles = Collections.unmodifiableList(world);
    }

    public Snapshot reset() {
        droneEastM = 0.0;
        droneNorthM = 0.0;
        targetEastM = 0.0;
        targetNorthM = 30.0;
        elapsedSeconds = 0.0;
        preferredAvoidanceSide = 1;
        state = "LISTO · CONTROL AUTÓNOMO VIRTUAL";
        return snapshot();
    }

    public Snapshot step(double requestedDeltaSeconds) {
        double dt = clamp(requestedDeltaSeconds, 0.02, 0.25);
        elapsedSeconds += dt;
        updateTarget();

        double toTargetEast = targetEastM - droneEastM;
        double toTargetNorth = targetNorthM - droneNorthM;
        double targetDistance = Math.hypot(toTargetEast, toTargetNorth);
        if (targetDistance <= FOLLOW_DISTANCE_M) {
            state = "OBJETIVO CENTRADO · MANTENIENDO DISTANCIA VIRTUAL";
            return snapshot();
        }

        double desiredEast = toTargetEast / targetDistance;
        double desiredNorth = toTargetNorth / targetDistance;
        double speed = Math.min(MAX_SPEED_MPS, (targetDistance - FOLLOW_DISTANCE_M) * 0.75);
        double directionEast = desiredEast;
        double directionNorth = desiredNorth;

        if (!corridorClear(directionEast, directionNorth, 7.0)) {
            double[] first = rotated(desiredEast, desiredNorth, preferredAvoidanceSide * 70.0);
            double[] second = rotated(desiredEast, desiredNorth, -preferredAvoidanceSide * 70.0);
            boolean firstClear = corridorClear(first[0], first[1], 5.0);
            boolean secondClear = corridorClear(second[0], second[1], 5.0);
            if (firstClear || secondClear) {
                double[] selected = firstClear ? first : second;
                directionEast = selected[0];
                directionNorth = selected[1];
                if (!firstClear) preferredAvoidanceSide *= -1;
                state = preferredAvoidanceSide > 0
                        ? "EVITANDO OBSTÁCULO VIRTUAL POR DERECHA"
                        : "EVITANDO OBSTÁCULO VIRTUAL POR IZQUIERDA";
            } else {
                state = "DETENIDO · SIN CORREDOR VIRTUAL DESPEJADO";
                return snapshot();
            }
        } else {
            state = "SIGUIENDO OBJETIVO VIRTUAL · VISTA CENTRADA";
        }

        double step = speed * dt;
        double nextEast = clamp(droneEastM + directionEast * step, -WORLD_LIMIT_M, WORLD_LIMIT_M);
        double nextNorth = clamp(droneNorthM + directionNorth * step, -WORLD_LIMIT_M, WORLD_LIMIT_M);
        if (pointClear(nextEast, nextNorth)) {
            droneEastM = nextEast;
            droneNorthM = nextNorth;
        } else {
            state = "DETENIDO · MARGEN VIRTUAL DE SEGURIDAD";
        }
        return snapshot();
    }

    public Snapshot snapshot() {
        double clearance = minimumClearance(droneEastM, droneNorthM);
        return new Snapshot(droneEastM, droneNorthM, targetEastM, targetNorthM, 5.0,
                clearance, state, clearance < 0.0, obstacles);
    }

    private void updateTarget() {
        targetEastM = 18.0 * Math.sin(elapsedSeconds * 0.12);
        targetNorthM = 22.0 + 8.0 * Math.cos(elapsedSeconds * 0.09);
    }

    private boolean corridorClear(double directionEast, double directionNorth, double lookAheadM) {
        double futureEast = droneEastM + directionEast * lookAheadM;
        double futureNorth = droneNorthM + directionNorth * lookAheadM;
        for (Obstacle obstacle : obstacles) {
            double distance = distanceToSegment(obstacle.eastM, obstacle.northM,
                    droneEastM, droneNorthM, futureEast, futureNorth);
            if (distance < obstacle.radiusM + DRONE_RADIUS_M + SAFETY_MARGIN_M) return false;
        }
        return true;
    }

    private boolean pointClear(double eastM, double northM) {
        return minimumClearance(eastM, northM) >= 0.0;
    }

    private double minimumClearance(double eastM, double northM) {
        double result = Double.POSITIVE_INFINITY;
        for (Obstacle obstacle : obstacles) {
            double clearance = Math.hypot(eastM - obstacle.eastM, northM - obstacle.northM)
                    - obstacle.radiusM - DRONE_RADIUS_M;
            result = Math.min(result, clearance);
        }
        return result;
    }

    private static double distanceToSegment(double pointX, double pointY, double startX,
                                            double startY, double endX, double endY) {
        double dx = endX - startX;
        double dy = endY - startY;
        double lengthSquared = dx * dx + dy * dy;
        if (lengthSquared <= 0.0) return Math.hypot(pointX - startX, pointY - startY);
        double projection = ((pointX - startX) * dx + (pointY - startY) * dy) / lengthSquared;
        projection = clamp(projection, 0.0, 1.0);
        return Math.hypot(pointX - (startX + projection * dx),
                pointY - (startY + projection * dy));
    }

    private static double[] rotated(double x, double y, double degrees) {
        double radians = Math.toRadians(degrees);
        double cosine = Math.cos(radians);
        double sine = Math.sin(radians);
        return new double[]{x * cosine - y * sine, x * sine + y * cosine};
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
