package cl.farus.farusfly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FlightTelemetryTest {

    @Test
    public void gimbalPitchMovesInStepsAndClampsToMini2Range() {
        assertEquals(10f, FlightTelemetry.nextGimbalPitch(0f, FlightTelemetry.GIMBAL_STEP), 0.001f);
        assertEquals(FlightTelemetry.GIMBAL_MIN_PITCH,
                FlightTelemetry.nextGimbalPitch(-85f, -FlightTelemetry.GIMBAL_STEP), 0.001f);
        assertEquals(FlightTelemetry.GIMBAL_MAX_PITCH,
                FlightTelemetry.nextGimbalPitch(15f, FlightTelemetry.GIMBAL_STEP), 0.001f);
        assertEquals(0f, FlightTelemetry.nextGimbalPitch(Float.NaN, 10f), 0.001f);
    }

    @Test
    public void horizontalSpeedCombinesVelocityComponents() {
        assertEquals(5f, FlightTelemetry.horizontalSpeed(3f, 4f), 0.001f);
        assertEquals(0f, FlightTelemetry.horizontalSpeed(Float.NaN, 4f), 0.001f);
    }

    @Test
    public void batteryLabelHandlesUnknownAndValidPercentages() {
        assertEquals("BAT —", FlightTelemetry.batteryLabel(-1));
        assertEquals("BAT —", FlightTelemetry.batteryLabel(101));
        assertEquals("BAT 0%", FlightTelemetry.batteryLabel(0));
        assertEquals("BAT 87%", FlightTelemetry.batteryLabel(87));
    }

    @Test
    public void stateLabelDistinguishesGroundMotorsAndFlight() {
        assertEquals("EN TIERRA", FlightTelemetry.stateLabel(false, false));
        assertEquals("MOTORES ENCENDIDOS", FlightTelemetry.stateLabel(false, true));
        assertEquals("EN VUELO", FlightTelemetry.stateLabel(true, true));
    }

    @Test
    public void takeoffIsAllowedOnlyConnectedGroundedWithTelemetry() {
        assertNull(FlightTelemetry.takeoffBlockReason(true, true, false, false));
        assertNotNull(FlightTelemetry.takeoffBlockReason(false, true, false, false));
        assertNotNull(FlightTelemetry.takeoffBlockReason(true, false, false, false));
        assertNotNull(FlightTelemetry.takeoffBlockReason(true, true, true, true));
        assertNotNull(FlightTelemetry.takeoffBlockReason(true, true, false, true));
    }

    @Test
    public void landingIsAllowedOnlyWhenAirborneOrMotorsOn() {
        assertNull(FlightTelemetry.landingBlockReason(true, true, true, true));
        assertNull(FlightTelemetry.landingBlockReason(true, true, false, true));
        assertNotNull(FlightTelemetry.landingBlockReason(true, true, false, false));
        assertNotNull(FlightTelemetry.landingBlockReason(false, true, true, true));
        assertNotNull(FlightTelemetry.landingBlockReason(true, false, true, true));
    }

    @Test
    public void rthRequiresFlightAndNoActiveReturn() {
        assertNull(FlightTelemetry.rthBlockReason(true, true, true, false));
        assertNotNull(FlightTelemetry.rthBlockReason(true, true, false, false));
        assertNotNull(FlightTelemetry.rthBlockReason(true, true, true, true));
        assertNotNull(FlightTelemetry.rthBlockReason(false, true, true, false));
        assertNotNull(FlightTelemetry.rthBlockReason(true, false, true, false));
    }

    @Test
    public void cancelRthRequiresAnActiveReturn() {
        assertNull(FlightTelemetry.cancelRthBlockReason(true, true));
        assertNotNull(FlightTelemetry.cancelRthBlockReason(true, false));
        assertNotNull(FlightTelemetry.cancelRthBlockReason(false, true));
    }

    @Test
    public void hudShowsTelemetryAndFlagsReturnToHome() {
        String hud = FlightTelemetry.hud(true, true, true, true, true, "GPS_ATTI",
                87, 14, 12.34f, 45.6f, 2.1f);
        assertTrue(hud, hud.contains("BAT 87%"));
        assertTrue(hud, hud.contains("GPS 14 sat"));
        assertTrue(hud, hud.contains("ALT 12.3 m"));
        assertTrue(hud, hud.contains("DIST 46 m"));
        assertTrue(hud, hud.contains("VEL 2.1 m/s"));
        assertTrue(hud, hud.contains("GPS_ATTI"));
        assertTrue(hud, hud.contains("EN VUELO"));
        assertTrue(hud, hud.contains("RTH ACTIVO"));
    }

    @Test
    public void hudHandlesDisconnectedAndWaitingStates() {
        assertEquals("SIN TELEMETRÍA",
                FlightTelemetry.hud(false, false, false, false, false, null, -1, 0, 0f, 0f, 0f));
        assertTrue(FlightTelemetry.hud(true, false, false, false, false, null,
                -1, 0, 0f, 0f, 0f).contains("esperando telemetría"));
        String grounded = FlightTelemetry.hud(true, true, false, false, false, null,
                -1, -5, 0f, -5f, -2f);
        assertTrue(grounded, grounded.contains("BAT —"));
        assertTrue(grounded, grounded.contains("GPS 0 sat"));
        assertTrue(grounded, grounded.contains("EN TIERRA"));
        assertTrue(grounded, grounded.contains("ALT 0.0 m"));
        assertTrue(grounded, grounded.contains("DIST 0 m"));
        assertTrue(grounded, grounded.contains("VEL 0.0 m/s"));
    }
}
