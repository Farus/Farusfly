import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.imageio.ImageIO;

import cl.farus.farusfly.VegetationEstimator;

/**
 * Offline harness for the pure-Java vegetation heuristic.
 *
 * <p>It reproduces the app pipeline: downscale the frame to 176 px wide with bilinear
 * filtering, extract ARGB and call {@link VegetationEstimator#analyze}. It writes one
 * CSV row per frame and never asserts anything; the aggregation is done separately.</p>
 */
public final class VegetationEval {
    private static final int SAMPLE_WIDTH = 176;

    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            System.err.println("Uso: VegetationEval <carpeta-cuadros> <salida.csv>");
            System.exit(2);
        }
        Path root = Path.of(args[0]);
        Path output = Path.of(args[1]);
        List<Path> images = new ArrayList<>();
        try (var stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                        return name.endsWith(".jpg") || name.endsWith(".jpeg")
                                || name.endsWith(".png");
                    })
                    .sorted()
                    .forEach(images::add);
        }
        if (images.isEmpty()) {
            System.err.println("No se encontraron imagenes en " + root);
            System.exit(2);
        }
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(output,
                StandardCharsets.UTF_8))) {
            out.println("scene,file,width,height,level,tag,vegetation_ratio,central_ratio,branch_score");
            for (Path image : images) {
                BufferedImage source = ImageIO.read(image.toFile());
                if (source == null) {
                    System.err.println("No se pudo leer " + image);
                    continue;
                }
                int targetWidth = Math.min(SAMPLE_WIDTH, source.getWidth());
                int targetHeight = Math.max(1,
                        Math.round(source.getHeight() * (targetWidth / (float) source.getWidth())));
                BufferedImage scaled = new BufferedImage(targetWidth, targetHeight,
                        BufferedImage.TYPE_INT_ARGB);
                Graphics2D graphics = scaled.createGraphics();
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null);
                graphics.dispose();
                int[] pixels = scaled.getRGB(0, 0, targetWidth, targetHeight, null, 0, targetWidth);

                VegetationEstimator.Result result =
                        VegetationEstimator.analyze(pixels, targetWidth, targetHeight);
                String scene = image.getParent().getFileName().toString();
                out.printf(Locale.ROOT, "%s,%s,%d,%d,%d,\"%s\",%.4f,%.4f,%.4f%n",
                        scene, image.getFileName(), targetWidth, targetHeight,
                        result.level(), result.tag, result.vegetationRatio,
                        result.centralVegetationRatio, result.branchScore);
            }
        }
        System.out.println("Cuadros analizados: " + images.size());
        System.out.println("CSV: " + output.toAbsolutePath());
    }
}
