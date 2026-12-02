package cl.farus.farusfly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class GeoMathTest {
    @Test public void sameCoordinateHasZeroDistance() {
        assertEquals(0.0, GeoMath.distanceMeters(-33.45, -70.66, -33.45, -70.66), 0.001);
    }

    @Test public void oneDegreeAtEquatorIsAbout111Point2Kilometers() {
        assertEquals(111_195.0, GeoMath.distanceMeters(0, 0, 0, 1), 3.0);
    }

    @Test public void distanceIsSymmetricAndFiniteNearAntipodes() {
        double forward = GeoMath.distanceMeters(12, -40, -12, 140);
        double reverse = GeoMath.distanceMeters(-12, 140, 12, -40);
        assertTrue(Double.isFinite(forward));
        assertEquals(forward, reverse, 0.001);
        assertEquals(20_015_087.0, forward, 5.0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvalidGpsCoordinates() {
        GeoMath.distanceMeters(91, 0, 0, 0);
    }
}
