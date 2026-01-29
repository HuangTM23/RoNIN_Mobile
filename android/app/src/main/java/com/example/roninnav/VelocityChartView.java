package com.example.roninnav;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import java.util.Arrays;
import java.util.Locale;
/**
 * Simple dual-line chart for velocity X/Y over the last minute.
 */
public class VelocityChartView extends View {
    private static final int BUFFER_SECONDS = 60; // keep 1 minute
    private static final int SAMPLE_RATE_HZ = 10; // update ~10Hz (based on stride)
    private static final int BUFFER_SIZE = BUFFER_SECONDS * SAMPLE_RATE_HZ;
    private final float[] vxBuf = new float[BUFFER_SIZE];
    private final float[] vyBuf = new float[BUFFER_SIZE];
    private int head = 0;
    private int count = 0;
    private final Paint gridPaint = new Paint();
    private final Paint vxPaint = new Paint();
    private final Paint vyPaint = new Paint();
    private final Paint textPaint = new Paint();
    public VelocityChartView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        gridPaint.setColor(Color.LTGRAY);
        gridPaint.setStrokeWidth(1f);
        gridPaint.setStyle(Paint.Style.STROKE);
        vxPaint.setColor(Color.RED);
        vxPaint.setStrokeWidth(3f);
        vxPaint.setStyle(Paint.Style.STROKE);
        vxPaint.setAntiAlias(true);
        vyPaint.setColor(Color.BLUE);
        vyPaint.setStrokeWidth(3f);
        vyPaint.setStyle(Paint.Style.STROKE);
        vyPaint.setAntiAlias(true);
        textPaint.setColor(Color.DKGRAY);
        textPaint.setTextSize(28f);
        reset();
    }
    public void reset() {
        Arrays.fill(vxBuf, 0f);
        Arrays.fill(vyBuf, 0f);
        head = 0;
        count = 0;
        invalidate();
    }
    public void push(float vx, float vy) {
        vxBuf[head] = vx;
        vyBuf[head] = vy;
        head = (head + 1) % BUFFER_SIZE;
        if (count < BUFFER_SIZE) count++;
        invalidate();
    }
    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        canvas.drawColor(Color.WHITE);

        // Determine Y scale from buffer (auto-scale)
        float maxAbs = 1f;
        for (int i = 0; i < count; i++) {
            int idx = (head - 1 - i + BUFFER_SIZE) % BUFFER_SIZE;
            maxAbs = Math.max(maxAbs, Math.abs(vxBuf[idx]));
            maxAbs = Math.max(maxAbs, Math.abs(vyBuf[idx]));
        }

        float margin = 16f;
        float topHeaderHeight = 60f; // Space for the text at the top
        float leftAxisWidth = 60f;
        float usableH = h - 2*margin - topHeaderHeight;
        float usableW = w - 2*margin - leftAxisWidth;
        float centerY = topHeaderHeight + margin + usableH/2f;
        float chartTop = topHeaderHeight + margin;
        float chartBottom = h - margin;
        float chartLeft = margin + leftAxisWidth;
        float chartRight = w - margin;

        // Draw grid within usable area
        // Horizontal lines (at max, 0, min)
        canvas.drawLine(chartLeft, chartTop, chartRight, chartTop, gridPaint);
        canvas.drawLine(chartLeft, centerY, chartRight, centerY, gridPaint);
        canvas.drawLine(chartLeft, chartBottom, chartRight, chartBottom, gridPaint);
        
        // Vertical lines
        for (int i = 1; i <= 4; i++) {
            float x = chartLeft + usableW * i / 5f;
            canvas.drawLine(x, chartTop, x, chartBottom, gridPaint);
        }

        // Draw scale labels
        String maxText = String.format(Locale.US, "%.1f", maxAbs);
        String minText = String.format(Locale.US, "%.1f", -maxAbs);
        // Draw scale labels on the left, aligned with grid lines
        canvas.drawText(maxText, 5f, chartTop + 20f, textPaint);
        canvas.drawText("0.0", 5f, centerY + 10f, textPaint);
        canvas.drawText(minText, 5f, chartBottom - 5f, textPaint);

        // Draw lines: oldest at left, newest at right
        float prevX = chartLeft, prevYx = centerY, prevYy = centerY;
        
        for (int i = count - 1, xIndex = 0; i >= 0; i--, xIndex++) {
            int idx = (head - 1 - i + BUFFER_SIZE) % BUFFER_SIZE;
            float x = chartLeft + usableW * (xIndex / (float)Math.max(1, BUFFER_SIZE - 1));
            float yx = centerY - (vxBuf[idx] / maxAbs) * (usableH/2f);
            float yy = centerY - (vyBuf[idx] / maxAbs) * (usableH/2f);
            if (xIndex > 0) {
                canvas.drawLine(prevX, prevYx, x, yx, vxPaint);
                canvas.drawLine(prevX, prevYy, x, yy, vyPaint);
            }
            prevX = x;
            prevYx = yx;
            prevYy = yy;
        }
        // Current values text
        float curVx = count == 0 ? 0f : vxBuf[(head - 1 + BUFFER_SIZE) % BUFFER_SIZE];
        float curVy = count == 0 ? 0f : vyBuf[(head - 1 + BUFFER_SIZE) % BUFFER_SIZE];

        // Draw Vx and Vy on the same line
        String vxText = String.format(Locale.US, "Vx: %.3f m/s", curVx);
        String vyText = String.format(Locale.US, "Vy: %.3f m/s", curVy);

        // Draw text background for readability
        Paint bgPaint = new Paint();
        bgPaint.setColor(Color.argb(200, 255, 255, 255));
        bgPaint.setStyle(Paint.Style.FILL);
        float textHeight = 40f;
        canvas.drawRect(margin, margin, w - margin, margin + textHeight, bgPaint);

        canvas.drawText(vxText, margin + 10f, margin + 28f, textPaint);
        // Measure Vx text width to place Vy next to it with some padding
        float vxWidth = textPaint.measureText(vxText);
        canvas.drawText(vyText, margin + vxWidth + 50f, margin + 28f, textPaint);
    }
}