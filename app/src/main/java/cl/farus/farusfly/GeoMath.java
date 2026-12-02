package cl.farus.farusfly;

/** Great-circle distances for the GPX route preview. */
final class GeoMath {
    private static final double EARTH_RADIUS_METERS = 6_371_000.0;

    private GeoMath() { }

    static double distanceMeters(double latitudeA, double longitudeA,
                                 double latitudeB, double longitudeB) {
        validate(latitudeA, longitudeA);
        validate(latitudeB, longitudeB);
        double lat1 = Math.toRadians(latitudeA);
        double lat2 = Math.toRadians(latitudeB);
        double deltaLat = lat2 - lat1;
        double deltaLon = Math.toRadians(longitudeB - longitudeA);
        double sinLat = Math.sin(deltaLat / 2.0);
        double sinLon = Math.sin(deltaLon / 2.0);
        double h = sinLat * sinLat
                + Math.cos(lat1) * Math.cos(lat2) * sinLon * sinLon;
        h = Math.max(0.0, Math.min(1.0, h));
        return EARTH_RADIUS_METERS * 2.0 * Math.atan2(Math.sqrt(h), Math.sqrt(1.0 - h));
    }

    private static void validate(double latitude, double longitude) {
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude)
                || latitude < -90.0 || latitude > 90.0
                || longitude < -180.0 || longitude > 180.0) {
            throw new IllegalArgumentException("Coordenada GPS fuera de rango");
        }
    }
}
