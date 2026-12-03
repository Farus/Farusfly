package cl.farus.farusfly;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class VerticalCropMathTest {
    @Test public void miniTwo4kCropIsVertical2160High() {
        assertEquals(1215, VerticalCropMath.croppedWidth(3840, 2160));
        assertEquals(2160, VerticalCropMath.croppedHeight(3840, 2160));
    }

    @Test public void horizontalSliderMovesCropAcrossFullSource() {
        float[] left = VerticalCropMath.toNdc(3840, 2160, 0f);
        float[] center = VerticalCropMath.toNdc(3840, 2160, 0.5f);
        float[] right = VerticalCropMath.toNdc(3840, 2160, 1f);
        assertEquals(-1f, left[0], 0.0001f);
        assertEquals(0f, center[0] + center[1], 0.0001f);
        assertEquals(1f, right[1], 0.0001f);
        assertEquals(-1f, center[2], 0.0001f);
        assertEquals(1f, center[3], 0.0001f);
    }

    @Test public void alreadyVerticalInputIsNotCropped() {
        float[] crop = VerticalCropMath.toNdc(1080, 1920, 0.5f);
        assertEquals(-1f, crop[0], 0.0001f);
        assertEquals(1f, crop[1], 0.0001f);
        assertEquals(-1f, crop[2], 0.0001f);
        assertEquals(1f, crop[3], 0.0001f);
    }
}
