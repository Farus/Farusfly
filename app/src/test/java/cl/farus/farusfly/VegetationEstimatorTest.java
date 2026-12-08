package cl.farus.farusfly;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.Random;
import org.junit.Test;

public class VegetationEstimatorTest {
    private static final int WIDTH = 176;
    private static final int HEIGHT = 99;

    private static int argb(int red, int green, int blue) {
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }

    /** Light blue sky with a soft vertical gradient, similar to an outdoor frame. */
    private static int[] clearSky() {
        int[] pixels = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            int blue = 210 + (y * 20) / HEIGHT;
            for (int x = 0; x < WIDTH; x++) {
                pixels[y * WIDTH + x] = argb(120, 170, blue);
            }
        }
        return pixels;
    }

    private static void fillRect(int[] pixels, float left, float top, float right, float bottom,
                                 int color) {
        int x0 = Math.max(0, Math.round(left * WIDTH));
        int x1 = Math.min(WIDTH - 1, Math.round(right * WIDTH));
        int y0 = Math.max(0, Math.round(top * HEIGHT));
        int y1 = Math.min(HEIGHT - 1, Math.round(bottom * HEIGHT));
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                pixels[y * WIDTH + x] = color;
            }
        }
    }

    /** Fills a rectangle with noisy foliage colours so the texture gate is satisfied. */
    private static void fillCanopy(int[] pixels, float left, float top, float right, float bottom,
                                   long seed) {
        Random random = new Random(seed);
        int x0 = Math.max(0, Math.round(left * WIDTH));
        int x1 = Math.min(WIDTH - 1, Math.round(right * WIDTH));
        int y0 = Math.max(0, Math.round(top * HEIGHT));
        int y1 = Math.min(HEIGHT - 1, Math.round(bottom * HEIGHT));
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                int red = 40 + random.nextInt(50);
                int green = 90 + random.nextInt(90);
                int blue = 30 + random.nextInt(40);
                pixels[y * WIDTH + x] = argb(red, green, blue);
            }
        }
    }

    private static void drawThickLine(int[] pixels, float x0, float y0, float x1, float y1,
                                      float thickness, int color) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float lengthSquared = dx * dx + dy * dy;
        float half = thickness / 2f;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                float t = lengthSquared <= 0f ? 0f
                        : ((x - x0) * dx + (y - y0) * dy) / lengthSquared;
                t = Math.max(0f, Math.min(1f, t));
                float px = x0 + t * dx;
                float py = y0 + t * dy;
                if (Math.hypot(x - px, y - py) <= half) {
                    pixels[y * WIDTH + x] = color;
                }
            }
        }
    }

    private static void drawCheckerboard(int[] pixels, int square) {
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                boolean light = ((x / square) + (y / square)) % 2 == 0;
                pixels[y * WIDTH + x] = light ? argb(245, 245, 245) : argb(20, 20, 20);
            }
        }
    }

    @Test
    public void clearSkyReportsNothing() {
        VegetationEstimator.Result result =
                VegetationEstimator.analyze(clearSky(), WIDTH, HEIGHT);

        assertEquals(VegetationEstimator.LEVEL_NONE, result.vegetationLevel);
        assertEquals(VegetationEstimator.LEVEL_NONE, result.branchLevel);
        assertTrue(result.vegetationRatio < 0.05f);
        assertTrue(result.branchScore < 0.30f);
        assertFalse(result.hasRegion());
        assertEquals("", result.detail);
    }

    @Test
    public void denseCanopyInCorridorRaisesAlert() {
        int[] pixels = clearSky();
        fillCanopy(pixels, 0.12f, 0.08f, 0.88f, 0.92f, 7L);

        VegetationEstimator.Result result =
                VegetationEstimator.analyze(pixels, WIDTH, HEIGHT);

        assertEquals(VegetationEstimator.LEVEL_ALERT, result.vegetationLevel);
        assertTrue(result.centralVegetationRatio >= 0.6f);
        assertTrue(result.hasRegion());
        assertTrue(result.detail.contains("vegetación"));
        assertTrue(result.left >= 0f && result.right <= 1f);
        assertTrue(result.right > result.left);
        assertTrue(result.bottom > result.top);
    }

    @Test
    public void vegetationOnlyInCornerIsNotAnAlert() {
        int[] pixels = clearSky();
        fillCanopy(pixels, 0.00f, 0.72f, 0.18f, 1.00f, 11L);

        VegetationEstimator.Result result =
                VegetationEstimator.analyze(pixels, WIDTH, HEIGHT);

        assertTrue(result.vegetationRatio < 0.10f);
        assertTrue(result.centralVegetationRatio < 0.10f);
        assertTrue(result.vegetationLevel <= VegetationEstimator.LEVEL_CAUTION);
    }

    @Test
    public void flatGreenSurfaceIsNotVegetation() {
        int[] pixels = clearSky();
        fillRect(pixels, 0.10f, 0.10f, 0.90f, 0.90f, argb(60, 140, 60));

        VegetationEstimator.Result result =
                VegetationEstimator.analyze(pixels, WIDTH, HEIGHT);

        assertEquals(VegetationEstimator.LEVEL_NONE, result.vegetationLevel);
    }

    @Test
    public void greyWallIsNotVegetation() {
        int[] pixels = new int[WIDTH * HEIGHT];
        Random random = new Random(3L);
        for (int index = 0; index < pixels.length; index++) {
            int tone = 148 + random.nextInt(3);
            pixels[index] = argb(tone, tone, tone);
        }

        VegetationEstimator.Result result =
                VegetationEstimator.analyze(pixels, WIDTH, HEIGHT);

        assertEquals(VegetationEstimator.LEVEL_NONE, result.vegetationLevel);
        assertEquals(VegetationEstimator.LEVEL_NONE, result.branchLevel);
    }

    @Test
    public void thinBranchAcrossCorridorRaisesAlert() {
        int[] pixels = clearSky();
        drawThickLine(pixels, WIDTH * 0.22f, HEIGHT * 0.20f, WIDTH * 0.78f, HEIGHT * 0.62f,
                HEIGHT * 0.075f, argb(62, 46, 32));

        VegetationEstimator.Result result =
                VegetationEstimator.analyze(pixels, WIDTH, HEIGHT);

        assertEquals(VegetationEstimator.LEVEL_ALERT, result.branchLevel);
        assertTrue(result.branchScore >= 0.55f);
        assertTrue(result.tag.contains("RAMA"));
        assertTrue(result.vegetationRatio < 0.10f);
    }

    @Test
    public void busyCheckerboardIsNotABranch() {
        int[] pixels = new int[WIDTH * HEIGHT];
        drawCheckerboard(pixels, 4);

        VegetationEstimator.Result result =
                VegetationEstimator.analyze(pixels, WIDTH, HEIGHT);

        assertNotEquals(VegetationEstimator.LEVEL_ALERT, result.branchLevel);
    }

    @Test
    public void messagesNeverClaimVegetationIsOutsideTheCorridor() {
        int[] pixels = clearSky();
        fillCanopy(pixels, 0.02f, 0.05f, 0.30f, 0.40f, 5L);

        VegetationEstimator.Result result =
                VegetationEstimator.analyze(pixels, WIDTH, HEIGHT);

        assertFalse(result.detail.contains("fuera del corredor"));
    }

    @Test
    public void invalidInputIsSafe() {
        assertEquals(VegetationEstimator.LEVEL_NONE,
                VegetationEstimator.analyze(null, 0, 0).level());
        assertEquals(VegetationEstimator.LEVEL_NONE,
                VegetationEstimator.analyze(new int[4], 10, 10).level());
        assertEquals("", VegetationEstimator.analyze(new int[4], 10, 10).detail);
    }
}
