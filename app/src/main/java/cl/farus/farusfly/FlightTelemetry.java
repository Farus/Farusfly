package cl.farus.farusfly;

import java.util.Locale;

/**
 * Pure-Java helpers for the manual flight basics: telemetry formatting, gimbal limits
 * and the safety checks applied before sending takeoff, landing or RTH commands.
 *
 * <p>Nothing here talks to the DJI SDK or moves the aircraft. The activity asks these
 * helpers whether a command is allowed and shows the result; the pilot still confirms
 * every command and can always take over with the RC-N1 sticks.</p>
 */
public final class FlightTelemetry {
    /** DJI Mini 2 controllable gimbal pitch range. */
    public static final float GIMBAL_MIN_PITCH = -90f;
    public static final float GIMBAL_MAX_PITCH = 20f;
    public static final float GIMBAL_STEP = 10f;

    private FlightTelemetry() { }

    /** Adds a step to the current gimbal pitch and clamps it to the Mini 2 range. */
    public static float nextGimbalPitch(float currentPitch, float deltaDegrees) {
        if (!Float.isFinite(currentPitch) || !Float.isFinite(deltaDegrees)) return 0f;
        float next = currentPitch + deltaDegrees;
        if (next < GIMBAL_MIN_PITCH) return GIMBAL_MIN_PITCH;
        if (next > GIMBAL_MAX_PITCH) return GIMBAL_MAX_PITCH;
        return next;
    }

    /** Horizontal speed from the DJI velocity components, in m/s. */
    public static float horizontalSpeed(float velocityX, float velocityY) {
        if (!Float.isFinite(velocityX) || !Float.isFinite(velocityY)) return 0f;
        return (float) Math.hypot(velocityX, velocityY);
    }

    public static String batteryLabel(int percent) {
        if (percent < 0 || percent > 100) return "BAT —";
        return "BAT " + percent + "%";
    }

    public static String stateLabel(boolean flying, boolean motorsOn) {
        if (flying) return "EN VUELO";
        if (motorsOn) return "MOTORES ENCENDIDOS";
        return "EN TIERRA";
    }

    /** @return {@code null} when takeoff is allowed, or the reason to show the pilot */
    public static String takeoffBlockReason(boolean connected, boolean telemetryReady,
                                            boolean flying, boolean motorsOn) {
        if (!connected) return "No hay Mini 2 conectado.";
        if (!telemetryReady) return "Espera a que llegue la telemetría del controlador antes de despegar.";
        if (flying) return "El Mini 2 ya está en vuelo.";
        if (motorsOn) return "Los motores ya están encendidos; usa aterrizar o el RC-N1.";
        return null;
    }

    /** @return {@code null} when landing is allowed, or the reason to show the pilot */
    public static String landingBlockReason(boolean connected, boolean telemetryReady,
                                            boolean flying, boolean motorsOn) {
        if (!connected) return "No hay Mini 2 conectado.";
        if (!telemetryReady) return "Espera a que llegue la telemetría del controlador antes de aterrizar.";
        if (!flying && !motorsOn) return "El Mini 2 ya está en tierra.";
        return null;
    }

    /** @return {@code null} when RTH is allowed, or the reason to show the pilot */
    public static String rthBlockReason(boolean connected, boolean telemetryReady,
                                        boolean flying, boolean goingHome) {
        if (!connected) return "No hay Mini 2 conectado.";
        if (!telemetryReady) return "Espera a que llegue la telemetría del controlador antes de activar RTH.";
        if (goingHome) return "El regreso RTH ya está activo.";
        if (!flying) return "El Mini 2 no está en vuelo.";
        return null;
    }

    /** @return {@code null} when cancelling RTH is allowed, or the reason to show the pilot */
    public static String cancelRthBlockReason(boolean connected, boolean goingHome) {
        if (!connected) return "No hay Mini 2 conectado.";
        if (!goingHome) return "No hay un regreso RTH activo.";
        return null;
    }

    /** Compact two-line HUD shown on the camera/flight screen. */
    public static String hud(boolean connected, boolean telemetryReady, boolean flying,
                             boolean motorsOn, boolean goingHome, String flightMode,
                             int batteryPercent, int satellites, float altitudeMeters,
                             float distanceMeters, float horizontalSpeedMps) {
        if (!connected) return "SIN TELEMETRÍA";
        if (!telemetryReady) return "CONECTADO · esperando telemetría…";
        String mode = flightMode == null || flightMode.isEmpty() ? "—" : flightMode;
        String rth = goingHome ? " · RTH ACTIVO" : "";
        return String.format(Locale.ROOT,
                "%s · GPS %d sat · ALT %.1f m · DIST %.0f m · VEL %.1f m/s%n%s · %s%s",
                batteryLabel(batteryPercent), Math.max(0, satellites), altitudeMeters,
                Math.max(0f, distanceMeters), Math.max(0f, horizontalSpeedMps),
                mode, stateLabel(flying, motorsOn), rth);
    }
}
