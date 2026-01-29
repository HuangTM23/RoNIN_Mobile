package com.example.roninnav;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.LinkedList;

public class SensorChartView extends View {
    private final LinkedList<Float> xData = new LinkedList<>();
    private final LinkedList<Float> yData = new LinkedList<>();
    private final LinkedList<Float> zData = new LinkedList<>();

    // Maintain 1 minute of data @ ~200Hz (downsampled for display? or keep all?)
    // 200 Hz * 60s = 12,000 points. Too many to draw every frame.
    // Let's store max 1200 points (displaying ~5-10 seconds effectively or subsampled)
    // Or if the user strictly wants 1 minute, we need to handle drawing efficiently.
    // Let's assume we display the latest N points that fit on screen, or subsample.
    // Given the constraints of a simple view, let's store 600 points (approx 3 seconds at 200Hz, or if subsampled 10x, 30s).
    // Let's try to store 1000 points.
    private static final int MAX_POINTS = 1000;
    
    private Paint gridPaint;
    private Paint xPaint, yPaint, zPaint;

    private float maxY = 1.0f; // Auto-scale range

    public SensorChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        gridPaint = new Paint();
        gridPaint.setColor(0xFFEEEEEE);
        gridPaint.setStrokeWidth(2);

        xPaint = new Paint();
        xPaint.setColor(0xFFFF0000); // Red
        xPaint.setStrokeWidth(3);
        xPaint.setAntiAlias(true);

        yPaint = new Paint();
        yPaint.setColor(0xFF00FF00); // Green
        yPaint.setStrokeWidth(3);
        yPaint.setAntiAlias(true);

        zPaint = new Paint();
        zPaint.setColor(0xFF0000FF); // Blue
        zPaint.setStrokeWidth(3);
        zPaint.setAntiAlias(true);
    }

    public void push(float x, float y, float z) {
        if (xData.size() >= MAX_POINTS) xData.removeFirst();
        if (yData.size() >= MAX_POINTS) yData.removeFirst();
        if (zData.size() >= MAX_POINTS) zData.removeFirst();

        xData.add(x);
        yData.add(y);
        zData.add(z);

        // Simple auto-scale update
        float max = Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z)));
        if (max > maxY) {
            maxY = max;
        } else {
            // Slowly decay max to zoom in if signal is small
            maxY = maxY * 0.99f + max * 0.01f; 
            if (maxY < 0.1f) maxY = 0.1f;
        }

        postInvalidate(); // Redraw
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int w = getWidth();
        int h = getHeight();
        float cy = h / 2f;

        // Draw center line
        canvas.drawLine(0, cy, w, cy, gridPaint);

        if (xData.isEmpty()) return;

        float stepX = (float) w / (MAX_POINTS - 1);
        float scaleY = (h / 2f) / (maxY * 1.1f); // Leave 10% margin

        // Draw paths manually for performance (lines)
        // Instead of Path object which can be slow to rebuild, we draw lines.
        // Or simple lines.
        
        for (int i = 1; i < xData.size(); i++) {
            float x1 = (i - 1) * stepX;
            float x2 = i * stepX;

            // X Axis
            float y1 = cy - xData.get(i - 1) * scaleY;
            float y2 = cy - xData.get(i) * scaleY;
            canvas.drawLine(x1, y1, x2, y2, xPaint);

            // Y Axis
            y1 = cy - yData.get(i - 1) * scaleY;
            y2 = cy - yData.get(i) * scaleY;
            canvas.drawLine(x1, y1, x2, y2, yPaint);

            // Z Axis
            y1 = cy - zData.get(i - 1) * scaleY;
            y2 = cy - zData.get(i) * scaleY;
            canvas.drawLine(x1, y1, x2, y2, zPaint);
        }
        
        // Draw Label
        canvas.drawText(String.format("Scale: ±%.2f", maxY), 10, 30, xPaint);
    }
}
