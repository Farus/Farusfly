package cl.farus.farusfly;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

/** Animated, illustrative QuickShot preview. It never connects to DJI or moves an aircraft. */
public final class FlightStudioPreview extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String mode = "Reverse Reveal AI";
    private float progress;

    public FlightStudioPreview(Context context) { super(context); init(); }
    public FlightStudioPreview(Context context, AttributeSet attrs) { super(context, attrs); init(); }
    public FlightStudioPreview(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr); init();
    }

    private void init() { setLayerType(View.LAYER_TYPE_SOFTWARE, null); }

    public void setScene(String value, float fraction) {
        mode = value == null ? "Reverse Reveal AI" : value;
        progress = Math.max(0f, Math.min(1f, fraction));
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        canvas.drawColor(Color.rgb(8, 25, 33));

        paint.setColor(0xFF183A43);
        paint.setStrokeWidth(1f);
        for (int i = 1; i < 8; i++) canvas.drawLine(w * i / 8f, 0, w * i / 8f, h, paint);
        for (int i = 1; i < 5; i++) canvas.drawLine(0, h * i / 5f, w, h * i / 5f, paint);
        paint.setColor(0xFF264953);
        canvas.drawRect(0, h * .78f, w, h, paint);
        paint.setColor(0xFF8BE0CB);
        canvas.drawText("EJEMPLO VISUAL · SIN VUELO REAL", 18, 28, labelPaint(0xFF8BE0CB, 12));

        float sx = w * .70f, sy = h * .68f;
        float[] start = position(0f, w, h, sx, sy);
        Path path = new Path();
        for (int i = 0; i <= 60; i++) {
            float t = i / 60f;
            float[] p = position(t, w, h, sx, sy);
            if (i == 0) path.moveTo(p[0], p[1]); else path.lineTo(p[0], p[1]);
        }
        paint.setColor(0xFF85EAD4);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        paint.setPathEffect(new android.graphics.DashPathEffect(new float[]{9f, 8f}, 0));
        canvas.drawPath(path, paint);
        paint.setPathEffect(null);
        paint.setStyle(Paint.Style.FILL);

        // Subject marker
        paint.setColor(0xFFFFC978);
        canvas.drawCircle(sx, sy, 10f, paint);
        canvas.drawRoundRect(sx - 5, sy + 9, sx + 5, sy + 28, 4, 4, paint);
        canvas.drawLine(sx, sy + 25, sx - 8, sy + 37, paint);
        canvas.drawLine(sx, sy + 25, sx + 8, sy + 37, paint);

        float[] drone = position(progress, w, h, sx, sy);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(drone[0], drone[1], 7f, paint);
        canvas.drawLine(drone[0] - 15, drone[1], drone[0] + 15, drone[1], paint);
        canvas.drawLine(drone[0], drone[1] - 8, drone[0], drone[1] + 8, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFB7C9CB);
        canvas.drawText("OBJETIVO", sx - 25, sy + 54, labelPaint(0xFFB7C9CB, 11));
        canvas.drawText(String.format(java.util.Locale.US, "%.0f%%", progress * 100),
                18, h - 16, labelPaint(0xFFFFFFFF, 14));
    }

    private float[] position(float t, float w, float h, float sx, float sy) {
        String name = mode.toLowerCase(java.util.Locale.ROOT);
        if (name.contains("rocket")) return new float[]{w * .32f, h * (.72f - .48f * t)};
        if (name.contains("circle")) {
            float a = (float) (Math.PI * 2 * t);
            return new float[]{sx + w * .23f * (float) Math.cos(a), sy + h * .12f * (float) Math.sin(a)};
        }
        if (name.contains("helix")) {
            float a = (float) (Math.PI * 4 * t);
            float radius = .30f * (1f - .48f * t);
            return new float[]{sx - w * radius * (float) Math.cos(a),
                    sy - h * (.06f + .32f * t) + h * radius * .24f * (float) Math.sin(a)};
        }
        if (name.contains("boomerang")) {
            return new float[]{w * (.20f + .52f * 4f * t * (1f - t)),
                    h * (.70f - .38f * (float) Math.sin(Math.PI * t))};
        }
        // Dronie and the custom Reverse Reveal share the outward-and-upward preview.
        return new float[]{w * (.22f + .24f * t), h * (.72f - .47f * t)};
    }

    private Paint labelPaint(int color, float size) {
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return paint;
    }
}

