package cl.farus.farusfly;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** Local top-down flight-practice view. Coordinates are simulated metres, never phone GPS. */
public final class FlightSimulatorView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float eastM;
    private float northM;
    private float altitudeM = 8f;
    private AutonomousFlightSimulator.Snapshot autonomousState;

    public FlightSimulatorView(Context context) { super(context); }

    public void setPosition(float east, float north, float altitude) {
        autonomousState = null;
        eastM = east;
        northM = north;
        altitudeM = altitude;
        invalidate();
    }

    public void setAutonomousState(AutonomousFlightSimulator.Snapshot state) {
        autonomousState = state;
        if (state != null) {
            eastM = (float) state.droneEastM;
            northM = (float) state.droneNorthM;
            altitudeM = (float) state.altitudeM;
        }
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        canvas.drawColor(0xFF091C25);
        paint.setColor(0xFF25424C);
        paint.setStrokeWidth(1f);
        for (int i = 1; i < 8; i++) canvas.drawLine(w * i / 8f, 0, w * i / 8f, h, paint);
        for (int i = 1; i < 6; i++) canvas.drawLine(0, h * i / 6f, w, h * i / 6f, paint);

        float cx = w / 2f, cy = h / 2f;
        float scale = Math.min(w, h) / 105f;
        float x = cx + clamp(eastM * scale, -w * .40f, w * .40f);
        float y = cy - clamp(northM * scale, -h * .40f, h * .40f);

        if (autonomousState != null) {
            for (AutonomousFlightSimulator.Obstacle obstacle : autonomousState.obstacles) {
                float obstacleX = cx + (float) obstacle.eastM * scale;
                float obstacleY = cy - (float) obstacle.northM * scale;
                paint.setColor(0xAAFF6B6B);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(obstacleX, obstacleY,
                        Math.max(5f, (float) obstacle.radiusM * scale), paint);
                paint.setColor(Color.WHITE);
                paint.setTextSize(10f);
                canvas.drawText(obstacle.label, obstacleX + 5f, obstacleY - 6f, paint);
            }
            float targetX = cx + (float) autonomousState.targetEastM * scale;
            float targetY = cy - (float) autonomousState.targetNorthM * scale;
            paint.setColor(0xFFFFCA78);
            canvas.drawCircle(targetX, targetY, 9f, paint);
            paint.setColor(Color.WHITE);
            canvas.drawText("OBJETIVO", targetX + 10f, targetY, paint);
        }

        paint.setColor(0x55FFCA78);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        canvas.drawCircle(cx, cy, Math.min(w, h) * .42f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFCA78);
        canvas.drawCircle(cx, cy, 8f, paint);
        paint.setColor(0xFF85EAD4);
        canvas.drawLine(cx, cy, x, y, paint);
        canvas.drawCircle(x, y, 10f, paint);
        if (autonomousState != null) {
            canvas.drawText("DRON VIRTUAL", x + 12f, y - 8f, paint);
        }
        paint.setColor(Color.WHITE);
        paint.setTextSize(13f);
        canvas.drawText("DESPEGUE", cx + 12, cy - 9, paint);
        canvas.drawText(String.format(java.util.Locale.US, "N %.0f m  ·  E %.0f m  ·  H %.0f m",
                northM, eastM, altitudeM), 14, h - 16, paint);
    }

    private float clamp(float value, float min, float max) { return Math.max(min, Math.min(max, value)); }
}

