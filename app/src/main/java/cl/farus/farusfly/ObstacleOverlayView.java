package cl.farus.farusfly;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/** Draws fine virtual-zone and object-tracking annotations over the camera preview. */
public final class ObstacleOverlayView extends View {
    private static final RectF ZONE = new RectF(0.25f, 0.25f, 0.75f, 0.75f);

    public interface TargetSelectionListener {
        void onTargetSelected(int trackId, String tag);
    }

    public static final class Detection {
        public final RectF bounds;
        public final String tag;
        public final int trackId;
        public final boolean selectable;

        public Detection(RectF bounds, String tag) {
            this(bounds, tag, -1, false);
        }

        public Detection(RectF bounds, String tag, int trackId, boolean selectable) {
            this.bounds = new RectF(bounds);
            this.tag = tag == null ? "OBJ" : tag;
            this.trackId = trackId;
            this.selectable = selectable;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Detection> detections = new ArrayList<>();
    private boolean active;
    private boolean alert;
    private int selectedTrackId = -1;
    private TargetSelectionListener targetSelectionListener;
    private boolean rememberLeft;
    private boolean rememberRight;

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

    public void setTargetSelectionListener(TargetSelectionListener listener) {
        targetSelectionListener = listener;
    }

    public void setSelectedTrackId(int trackId) {
        selectedTrackId = trackId;
        invalidate();
    }

    public void setSideMemory(boolean left, boolean right) {
        rememberLeft = left;
        rememberRight = right;
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!active || targetSelectionListener == null || getWidth() <= 0 || getHeight() <= 0) {
            return false;
        }
        float x = event.getX() / getWidth();
        float y = event.getY() / getHeight();
        Detection hit = findSelectableDetection(x, y);
        if (event.getAction() == MotionEvent.ACTION_DOWN) return hit != null;
        if (event.getAction() == MotionEvent.ACTION_UP && hit != null) {
            performClick();
            targetSelectionListener.onTargetSelected(hit.trackId, hit.tag);
            return true;
        }
        return hit != null;
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private Detection findSelectableDetection(float x, float y) {
        Detection best = null;
        float smallestArea = Float.MAX_VALUE;
        for (Detection detection : detections) {
            if (!detection.selectable || !detection.bounds.contains(x, y)) continue;
            float area = detection.bounds.width() * detection.bounds.height();
            if (area < smallestArea) {
                best = detection;
                smallestArea = area;
            }
        }
        return best;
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
            boolean selected = detection.trackId > 0 && detection.trackId == selectedTrackId;
            int color = selected ? Color.rgb(70, 220, 255)
                    : inZone ? Color.RED : Color.rgb(50, 230, 170);
            paint.setStrokeWidth(selected ? Math.max(2f, density * 1.5f)
                    : Math.max(1f, density * 0.45f));
            paint.setColor(color);
            drawBox(canvas, bounds, width, height);
            labelPaint.setColor(color);
            float x = Math.max(0f, bounds.left * width);
            float y = Math.max(density * 11f, bounds.top * height - density * 3f);
            canvas.drawText(selected ? "SEGUIMIENTO · " + detection.tag : detection.tag,
                    x, y, labelPaint);
        }
        drawSideReminder(canvas, rememberLeft, true, width, height, density);
        drawSideReminder(canvas, rememberRight, false, width, height, density);
    }

    private void drawSideReminder(Canvas canvas, boolean visible, boolean left, float width,
                                  float height, float density) {
        if (!visible) return;
        int color = Color.rgb(255, 190, 40);
        paint.setColor(color);
        paint.setStrokeWidth(Math.max(2f, density * 1.2f));
        float x = left ? density * 7f : width - density * 7f;
        canvas.drawLine(x, height * 0.22f, x, height * 0.78f, paint);
        labelPaint.setColor(color);
        String label = left ? "REVISAR LADO IZQ." : "REVISAR LADO DER.";
        float labelX = left ? density * 12f
                : Math.max(0f, width - labelPaint.measureText(label) - density * 12f);
        canvas.drawText(label, labelX, height * 0.20f, labelPaint);
    }

    private void drawBox(Canvas canvas, RectF box, float width, float height) {
        canvas.drawRect(box.left * width, box.top * height, box.right * width, box.bottom * height, paint);
    }
}
