package com.example.roninnav;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

public class TrajectoryView extends View {
    private final Paint paint = new Paint();
    private final Path path = new Path();
    
    // Scale factor: 1 meter = N pixels (zoomable)
    private float scaleFactor = 100.0f;
    
    // Trajectory Points (meters)
    private final List<float[]> points = new ArrayList<>();
    
    // Center the start point on screen
    private float offsetX = 0;
    private float offsetY = 0;

    // Gesture state
    private float lastTouchX;
    private float lastTouchY;
    private boolean isDragging = false;
    private float initialPinchDist = 0f;
    private float initialScale = 1f;

    private final Paint marker = new Paint();
    private final Paint textPaint = new Paint();
    private final Paint textBgPaint = new Paint();

    // Trajectory total distance in meters
    private float totalDistance = 0f;

    public TrajectoryView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setColor(Color.BLUE);
        paint.setStrokeWidth(5f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setAntiAlias(true);
        marker.setColor(Color.RED);
        marker.setStyle(Paint.Style.FILL);
        marker.setAntiAlias(true);

        // Text paint for distance display
        textPaint.setColor(0xFF333333);
        textPaint.setTextSize(36f);
        textPaint.setAntiAlias(true);
        textPaint.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));

        // Semi-transparent background for text
        textBgPaint.setColor(Color.argb(200, 255, 255, 255));
        textBgPaint.setStyle(Paint.Style.FILL);

        setClickable(true);
    }

    public void reset() {
        points.clear();
        path.reset();
        totalDistance = 0f;
        // Reset offsets to center
        offsetX = getWidth() / 2f;
        offsetY = getHeight() / 2f;
        points.add(new float[]{0f, 0f}); // Start at (0,0)
        invalidate();
    }

    /**
     * Update trajectory with new velocity vector
     * @param vx Velocity X (m/s)
     * @param vy Velocity Y (m/s)
     * @param dt Time delta (seconds)
     */
    public void updateTrajectory(float vx, float vy, float dt) {
        // Integrate velocity to position in meters
        if (points.isEmpty()) {
            points.add(new float[]{0f, 0f});
        }
        float[] last = points.get(points.size()-1);
        float nx = last[0] + vx * dt;
        float ny = last[1] + vy * dt;

        // Calculate distance increment
        float dx = nx - last[0];
        float dy = ny - last[1];
        float distance = (float) Math.sqrt(dx * dx + dy * dy);
        totalDistance += distance;

        points.add(new float[]{nx, ny});
        // Rebuild path after adding point
        rebuildPath();
        invalidate();
    }

    private void rebuildPath() {
        path.reset();
        if (points.isEmpty()) return;

        boolean first = true;
        for (float[] p : points) {
            // Screen coordinates:
            // X_screen = CenterX + X_meter * scale
            // Y_screen = CenterY - Y_meter * scale (Screen Y is down, World Y is up)
            float sx = offsetX + p[0] * scaleFactor;
            float sy = offsetY - p[1] * scaleFactor;
            
            if (first) {
                path.moveTo(sx, sy);
                first = false;
            } else {
                path.lineTo(sx, sy);
            }
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(Color.WHITE); // Background
        
        // Draw path
        canvas.drawPath(path, paint);
        
        // Draw current position marker
        if (!points.isEmpty()) {
            float[] last = points.get(points.size()-1);
            float cx = offsetX + last[0] * scaleFactor;
            float cy = offsetY - last[1] * scaleFactor;
            canvas.drawCircle(cx, cy, 8f, marker);
        }

        // Draw total distance at bottom center
        String distanceText = String.format(java.util.Locale.US, "Distance: %.2f m", totalDistance);
        float textWidth = textPaint.measureText(distanceText);
        float textHeight = textPaint.getTextSize();

        float textX = (getWidth() - textWidth) / 2f;
        float textY = getHeight() - 32f; // 32px from bottom

        // Draw semi-transparent background
        float padding = 16f;
        canvas.drawRoundRect(
            textX - padding,
            textY - textHeight - padding / 2,
            textX + textWidth + padding,
            textY + padding / 2,
            8f, 8f,
            textBgPaint
        );

        // Draw text
        canvas.drawText(distanceText, textX, textY, textPaint);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        // Center offsets when size changes
        offsetX = w / 2f;
        offsetY = h / 2f;
        rebuildPath();
    }

    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                isDragging = true;
                lastTouchX = event.getX();
                lastTouchY = event.getY();
                // Required for accessibility when view is clickable
                performClick();
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                // Start pinch
                if (event.getPointerCount() >= 2) {
                    initialPinchDist = distance(event);
                    initialScale = scaleFactor;
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (event.getPointerCount() >= 2 && initialPinchDist > 0f) {
                    float d = distance(event);
                    if (d > 0f) {
                        float scale = (d / initialPinchDist);
                        scaleFactor = clamp(initialScale * scale, 0.001f, 1000f);
                        rebuildPath();
                        invalidate();
                    }
                } else if (isDragging) {
                    float x = event.getX();
                    float y = event.getY();
                    float dx = x - lastTouchX;
                    float dy = y - lastTouchY;
                    offsetX += dx;
                    offsetY += dy;
                    lastTouchX = x;
                    lastTouchY = y;
                    rebuildPath();
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                isDragging = false;
                initialPinchDist = 0f;
                return true;
            }
        }
        return super.onTouchEvent(event);
    }

    private float distance(MotionEvent e) {
        if (e.getPointerCount() < 2) return 0f;
        float x0 = e.getX(0);
        float y0 = e.getY(0);
        float x1 = e.getX(1);
        float y1 = e.getY(1);
        float dx = x1 - x0;
        float dy = y1 - y0;
        return (float) Math.sqrt(dx*dx + dy*dy);
    }

    private float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    public void focusToFit() {
        // Auto-fit the trajectory into view with margins
        if (points.isEmpty()) return;
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (float[] p : points) {
            minX = Math.min(minX, p[0]);
            maxX = Math.max(maxX, p[0]);
            minY = Math.min(minY, p[1]);
            maxY = Math.max(maxY, p[1]);
        }
        float widthMeters = Math.max(1e-3f, maxX - minX);
        float heightMeters = Math.max(1e-3f, maxY - minY);
        float viewW = getWidth();
        float viewH = getHeight();
        float marginPx = 40f;
        float scaleX = (viewW - 2*marginPx) / widthMeters;
        float scaleY = (viewH - 2*marginPx) / heightMeters;
        // Choose uniform scale to keep aspect
        scaleFactor = clamp(Math.min(scaleX, scaleY), 0.001f, 2000f);
        // Center bounding box
        float centerXMeters = (minX + maxX) / 2f;
        float centerYMeters = (minY + maxY) / 2f;
        offsetX = viewW / 2f - centerXMeters * scaleFactor;
        offsetY = viewH / 2f + centerYMeters * scaleFactor; // note Y flip
        rebuildPath();
        invalidate();
    }

    // Optional getters for testing or external display
    public float getScaleFactor() { return scaleFactor; }
    public float getOffsetX() { return offsetX; }
    public float getOffsetY() { return offsetY; }
    public float getTotalDistance() { return totalDistance; }
}
