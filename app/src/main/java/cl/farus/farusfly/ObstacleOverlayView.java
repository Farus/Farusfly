package cl.farus.farusfly;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** Draws fine virtual-zone and object-tracking annotations over the camera preview. */
public final class ObstacleOverlayView extends View {
    private static final RectF ZONE = new RectF(0.25f, 0.25f, 0.75f, 0.75f);

    public static final class Detection {
        public final RectF bounds;
        public final String tag;

        public Detection(RectF bounds, String tag) {
            this.bounds = new RectF(bounds);
            this.tag = tag == null ? "OBJ" : tag;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Detection> detections = new ArrayList<>();
    private boolean active;
    private boolean alert;

    public ObstacleOverlayView(Context context) {
        super(context);
    }

    public boolean setDetections(List<Detection> values, boolean enabled) {
        detections.clear();
        detections.addAll(values);
        active = enabled;
        alert = false;
        for (Detection detection : detections) {
            if (RectF.intersects(detection.bounds, ZONE)) {
                alert = true;
                break;
            }
        }
        invalidate();
        return alert;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!active) return;
        float width = getWidth();
        float height = getHeight();
        float density = getResources().getDisplayMetrics().density;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, density * 0.45f));
        paint.setColor(alert ? Color.RED : Color.rgb(255, 190, 40));
        drawBox(canvas, ZONE, width, height);
        labelPaint.setStyle(Paint.Style.FILL);
        labelPaint.setTextSize(density * 10f);
        labelPaint.setStrokeWidth(0f);
        for (Detection detection : detections) {
            RectF bounds = detection.bounds;
            boolean inZone = RectF.intersects(bounds, ZONE);
            int color = inZone ? Color.RED : Color.rgb(50, 230, 170);
            paint.setColor(color);
            drawBox(canvas, bounds, width, height);
            labelPaint.setColor(color);
            float x = Math.max(0f, bounds.left * width);
            float y = Math.max(density * 11f, bounds.top * height - density * 3f);
            canvas.drawText(detection.tag, x, y, labelPaint);
        }
    }

    private void drawBox(Canvas canvas, RectF box, float width, float height) {
        canvas.drawRect(box.left * width, box.top * height, box.right * width, box.bottom * height, paint);
    }
}
