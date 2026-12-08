package cl.farus.farusfly;

import java.util.Locale;

/**
 * Estimates vegetation and thin linear structures (branches) from a downscaled ARGB frame.
 *
 * <p>This is a heuristic estimator, not a trained tree/branch detector. It looks at hue,
 * saturation, local texture and gradient orientation, so it must be treated as a visual
 * reminder. It never controls, brakes or steers the aircraft, and it cannot measure distance.</p>
 */
public final class VegetationEstimator {
    public static final int LEVEL_NONE = 0;
    public static final int LEVEL_CAUTION = 1;
    public static final int LEVEL_ALERT = 2;

    private static final int COLUMNS = 48;
    private static final int ROWS = 27;
    private static final int SAMPLES_PER_AXIS = 2;

    private static final float GREEN_HUE_MIN = 65f;
    private static final float GREEN_HUE_MAX = 175f;
    private static final float MIN_SATURATION = 0.16f;
    private static final float MIN_VALUE = 0.07f;
    private static final float MIN_CELL_TEXTURE = 4f;

    private static final float CENTRAL_LEFT = 0.20f;
    private static final float CENTRAL_RIGHT = 0.80f;
    private static final float CENTRAL_TOP = 0.15f;
    private static final float CENTRAL_BOTTOM = 0.85f;

    private static final float VEGETATION_ALERT_CENTRAL = 0.22f;
    private static final float VEGETATION_ALERT_FRAME = 0.45f;
    private static final float VEGETATION_CAUTION_CENTRAL = 0.09f;
    private static final float VEGETATION_CAUTION_FRAME = 0.20f;

    private static final float BRANCH_LEFT = 0.15f;
    private static final float BRANCH_RIGHT = 0.85f;
    private static final float BRANCH_TOP = 0.10f;
    private static final float BRANCH_BOTTOM = 0.80f;
    private static final float EDGE_MAGNITUDE_MIN = 26f;
    private static final int EDGE_BINS = 6;
    private static final int BRANCH_MIN_EDGES = 6;
    private static final int BRANCH_MIN_DOMINANT = 6;
    private static final float BRANCH_ALERT_SCORE = 0.55f;
    private static final float BRANCH_CAUTION_SCORE = 0.30f;

    private VegetationEstimator() { }

    /** Result of one frame analysis. All coordinates are normalized to 0..1. */
    public static final class Result {
        public final float vegetationRatio;
        public final float centralVegetationRatio;
        public final float branchScore;
        public final int vegetationLevel;
        public final int branchLevel;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;
        public final String tag;
        public final String detail;

        Result(float vegetationRatio, float centralVegetationRatio, float branchScore,
               int vegetationLevel, int branchLevel,
               float left, float top, float right, float bottom,
               String tag, String detail) {
            this.vegetationRatio = vegetationRatio;
            this.centralVegetationRatio = centralVegetationRatio;
            this.branchScore = branchScore;
            this.vegetationLevel = vegetationLevel;
            this.branchLevel = branchLevel;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.tag = tag;
            this.detail = detail;
        }

        public int level() {
            return Math.max(vegetationLevel, branchLevel);
        }

        public boolean hasRegion() {
            return tag != null && !tag.isEmpty();
        }

        static Result empty() {
            return new Result(0f, 0f, 0f, LEVEL_NONE, LEVEL_NONE,
                    0f, 0f, 0f, 0f, "", "");
        }

        /** Vegetation description for diagnostics, without any flight instruction. */
        public String describe() {
            return String.format(Locale.ROOT,
                    "Veg %.0f%% (centro %.0f%%) · rama %.2f",
                    vegetationRatio * 100f, centralVegetationRatio * 100f, branchScore);
        }
    }

    /**
     * Analyzes one frame.
     *
     * @param argb   ARGB pixels, row by row
     * @param width  frame width in pixels
     * @param height frame height in pixels
     */
    public static Result analyze(int[] argb, int width, int height) {
        if (argb == null || width <= 0 || height <= 0 || argb.length < width * height) {
            return Result.empty();
        }
        int columns = Math.min(COLUMNS, width);
        int rows = Math.min(ROWS, height);
        if (columns < 3 || rows < 3) return Result.empty();

        float[] luminance = new float[columns * rows];
        boolean[] vegetationCells = new boolean[columns * rows];

        int vegetationCount = 0;
        int centralCount = 0;
        int centralVegetationCount = 0;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -1f, maxY = -1f;

        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                int index = row * columns + column;
                float sumRed = 0f, sumGreen = 0f, sumBlue = 0f;
                float sumLight = 0f, sumLightSquared = 0f;
                int samples = 0;
                for (int sy = 0; sy < SAMPLES_PER_AXIS; sy++) {
                    for (int sx = 0; sx < SAMPLES_PER_AXIS; sx++) {
                        int x = Math.min(width - 1, (int) ((column + (sx + 0.5f) / SAMPLES_PER_AXIS)
                                * width / columns));
                        int y = Math.min(height - 1, (int) ((row + (sy + 0.5f) / SAMPLES_PER_AXIS)
                                * height / rows));
                        int pixel = argb[y * width + x];
                        float red = (pixel >> 16) & 0xFF;
                        float green = (pixel >> 8) & 0xFF;
                        float blue = pixel & 0xFF;
                        sumRed += red;
                        sumGreen += green;
                        sumBlue += blue;
                        float light = (red * 299f + green * 587f + blue * 114f) / 1000f;
                        sumLight += light;
                        sumLightSquared += light * light;
                        samples++;
                    }
                }
                float meanLight = sumLight / samples;
                float variance = Math.max(0f, sumLightSquared / samples - meanLight * meanLight);
                float deviation = (float) Math.sqrt(variance);
                luminance[index] = meanLight;

                boolean greenish = isGreenish(sumRed / samples, sumGreen / samples, sumBlue / samples);
                boolean textured = deviation >= MIN_CELL_TEXTURE;
                if (greenish && textured) {
                    vegetationCells[index] = true;
                    vegetationCount++;
                    float nx = (column + 0.5f) / columns;
                    float ny = (row + 0.5f) / rows;
                    minX = Math.min(minX, nx);
                    minY = Math.min(minY, ny);
                    maxX = Math.max(maxX, nx);
                    maxY = Math.max(maxY, ny);
                }
                if (isCentral(nxOf(column, columns), nyOf(row, rows))) {
                    centralCount++;
                    if (vegetationCells[index]) centralVegetationCount++;
                }
            }
        }

        float vegetationRatio = vegetationCount / (float) (columns * rows);
        float centralRatio = centralCount == 0 ? 0f : centralVegetationCount / (float) centralCount;

        int vegetationLevel = LEVEL_NONE;
        if (centralRatio >= VEGETATION_ALERT_CENTRAL || vegetationRatio >= VEGETATION_ALERT_FRAME) {
            vegetationLevel = LEVEL_ALERT;
        } else if (centralRatio >= VEGETATION_CAUTION_CENTRAL
                || vegetationRatio >= VEGETATION_CAUTION_FRAME) {
            vegetationLevel = LEVEL_CAUTION;
        }

        BranchScore branch = detectBranch(luminance, vegetationCells, columns, rows);

        String tag = "";
        String detail = "";
        int level = Math.max(vegetationLevel, branch.level);
        if (vegetationLevel == LEVEL_ALERT && branch.level == LEVEL_ALERT) {
            tag = "VEGETACIÓN + RAMA";
        } else if (branch.level > vegetationLevel) {
            tag = "POSIBLE RAMA";
        } else if (vegetationLevel != LEVEL_NONE) {
            tag = "POSIBLE VEGETACIÓN";
        }

        if (tag.isEmpty()) {
            return new Result(vegetationRatio, centralRatio, branch.score,
                    vegetationLevel, branch.level,
                    0f, 0f, 0f, 0f, "", "");
        }

        float left, top, right, bottom;
        if (branch.level > vegetationLevel) {
            left = branch.left;
            top = branch.top;
            right = branch.right;
            bottom = branch.bottom;
        } else {
            left = minX;
            top = minY;
            right = maxX;
            bottom = maxY;
        }

        if (level == LEVEL_ALERT) {
            if ("POSIBLE RAMA".equals(tag)) {
                detail = "ALERTA PREVENTIVA: posible rama o estructura fina cruzando el corredor. "
                        + "Confirma visualmente y reduce el avance manualmente.";
            } else {
                detail = String.format(Locale.ROOT,
                        "ALERTA PREVENTIVA: posible vegetación densa (centro %.0f%% del corredor). "
                                + "Confirma visualmente y reduce el avance manualmente.",
                        centralRatio * 100f);
            }
        } else {
            detail = "AVISO VISUAL: " + tag + " posible fuera del corredor central. "
                    + "Confirma visualmente; no es un modelo entrenado.";
        }

        return new Result(vegetationRatio, centralRatio, branch.score,
                vegetationLevel, branch.level, left, top, right, bottom, tag, detail);
    }

    private static float nxOf(int column, int columns) {
        return (column + 0.5f) / columns;
    }

    private static float nyOf(int row, int rows) {
        return (row + 0.5f) / rows;
    }

    private static boolean isCentral(float nx, float ny) {
        return nx >= CENTRAL_LEFT && nx <= CENTRAL_RIGHT && ny >= CENTRAL_TOP && ny <= CENTRAL_BOTTOM;
    }

    static boolean isGreenish(float red, float green, float blue) {
        float maximum = Math.max(red, Math.max(green, blue));
        float minimum = Math.min(red, Math.min(green, blue));
        if (maximum <= 0f) return false;
        float delta = maximum - minimum;
        if (delta <= 0f) return false;
        float saturation = delta / maximum;
        float value = maximum / 255f;
        if (saturation < MIN_SATURATION || value < MIN_VALUE) return false;
        float hue;
        if (maximum == red) {
            hue = 60f * (((green - blue) / delta) % 6f);
        } else if (maximum == green) {
            hue = 60f * (((blue - red) / delta) + 2f);
        } else {
            hue = 60f * (((red - green) / delta) + 4f);
        }
        if (hue < 0f) hue += 360f;
        return hue >= GREEN_HUE_MIN && hue <= GREEN_HUE_MAX;
    }

    private static final class BranchScore {
        final int level;
        final float score;
        final float left, top, right, bottom;

        BranchScore(int level, float score, float left, float top, float right, float bottom) {
            this.level = level;
            this.score = score;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        static BranchScore none() {
            return new BranchScore(LEVEL_NONE, 0f, 0f, 0f, 0f, 0f);
        }
    }

    private static BranchScore detectBranch(float[] luminance, boolean[] vegetationCells,
                                            int columns, int rows) {
        int[] bins = new int[EDGE_BINS];
        int edges = 0;
        int candidates = 0;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE;
        float maxX = -1f, maxY = -1f;

        for (int row = 1; row < rows - 1; row++) {
            for (int column = 1; column < columns - 1; column++) {
                float nx = nxOf(column, columns);
                float ny = nyOf(row, rows);
                if (nx < BRANCH_LEFT || nx > BRANCH_RIGHT || ny < BRANCH_TOP || ny > BRANCH_BOTTOM) {
                    continue;
                }
                candidates++;
                float gx = (luminance[(row - 1) * columns + column + 1]
                        + 2f * luminance[row * columns + column + 1]
                        + luminance[(row + 1) * columns + column + 1])
                        - (luminance[(row - 1) * columns + column - 1]
                        + 2f * luminance[row * columns + column - 1]
                        + luminance[(row + 1) * columns + column - 1]);
                float gy = (luminance[(row + 1) * columns + column - 1]
                        + 2f * luminance[(row + 1) * columns + column]
                        + luminance[(row + 1) * columns + column + 1])
                        - (luminance[(row - 1) * columns + column - 1]
                        + 2f * luminance[(row - 1) * columns + column]
                        + luminance[(row - 1) * columns + column + 1]);
                float magnitude = (float) Math.hypot(gx, gy) / 4f;
                if (magnitude < EDGE_MAGNITUDE_MIN) continue;
                if (vegetationCells[row * columns + column]) continue;
                edges++;
                minX = Math.min(minX, nx);
                minY = Math.min(minY, ny);
                maxX = Math.max(maxX, nx);
                maxY = Math.max(maxY, ny);
                double angle = Math.toDegrees(Math.atan2(gy, gx));
                if (angle < 0d) angle += 180d;
                int bin = (int) (angle / 30d) % EDGE_BINS;
                bins[bin]++;
            }
        }

        if (candidates == 0 || edges < BRANCH_MIN_EDGES) return BranchScore.none();
        int dominant = 0;
        for (int count : bins) dominant = Math.max(dominant, count);
        float density = edges / (float) candidates;
        float cohesion = dominant / (float) edges;
        float densityFit;
        if (density < 0.015f) {
            densityFit = density / 0.015f;
        } else if (density > 0.30f) {
            densityFit = Math.max(0f, 1f - (density - 0.30f) / 0.20f);
        } else {
            densityFit = 1f;
        }
        float score = Math.max(0f, Math.min(1f, cohesion * densityFit));
        int level = LEVEL_NONE;
        if (score >= BRANCH_ALERT_SCORE && dominant >= BRANCH_MIN_DOMINANT) {
            level = LEVEL_ALERT;
        } else if (score >= BRANCH_CAUTION_SCORE) {
            level = LEVEL_CAUTION;
        }
        if (level == LEVEL_NONE) return BranchScore.none();
        return new BranchScore(level, score, minX, minY, maxX, maxY);
    }
}
