package cl.farus.farusfly;

/** Normalized device coordinates for a 9:16 crop, with an adjustable horizontal center. */
final class VerticalCropMath {
    static final float TARGET_ASPECT = 9f / 16f;

    private VerticalCropMath() { }

    /** Returns {left, right, bottom, top} in Media3 normalized device coordinates. */
    static float[] toNdc(int width, int height, float horizontalCenter) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Video dimensions must be positive");
        float center = Math.max(0f, Math.min(1f, horizontalCenter));
        float aspect = width / (float) height;
        if (aspect > TARGET_ASPECT) {
            float cropWidth = TARGET_ASPECT / aspect;
            float leftFraction = (1f - cropWidth) * center;
            return new float[]{2f * leftFraction - 1f,
                    2f * (leftFraction + cropWidth) - 1f, -1f, 1f};
        }
        float cropHeight = aspect / TARGET_ASPECT;
        float topFraction = (1f - cropHeight) * 0.5f;
        float bottomFraction = topFraction + cropHeight;
        return new float[]{-1f, 1f, 1f - 2f * bottomFraction, 1f - 2f * topFraction};
    }

    static int croppedWidth(int width, int height) {
        return Math.round(Math.min(width, height * TARGET_ASPECT));
    }

    static int croppedHeight(int width, int height) {
        return Math.round(Math.min(height, width / TARGET_ASPECT));
    }
}
