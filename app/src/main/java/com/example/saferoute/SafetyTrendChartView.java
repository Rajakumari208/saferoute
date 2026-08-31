package com.example.saferoute;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import java.util.List;

/**
 * Custom View to render a smooth weekly safety trend line.
 */
public class SafetyTrendChartView extends View {

    private List<Float> dataPoints;
    private String[] labels = {"Mon", "Wed", "Fri", "Sun"};
    private Paint linePaint, pointPaint, textPaint, axisPaint;
    private Path linePath;

    public SafetyTrendChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        linePaint.setColor(Color.parseColor("#00A896"));
        linePaint.setStrokeWidth(6f);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setStrokeCap(Paint.Cap.ROUND);

        pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        pointPaint.setColor(Color.parseColor("#00A896"));
        pointPaint.setStyle(Paint.Style.FILL);

        textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(Color.parseColor("#8B92B8"));
        textPaint.setTextSize(24f);
        textPaint.setTextAlign(Paint.Align.CENTER);

        axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        axisPaint.setColor(Color.parseColor("#252B4D"));
        axisPaint.setStrokeWidth(2f);

        linePath = new Path();
    }

    public void setData(List<Float> points) {
        this.dataPoints = points;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (dataPoints == null || dataPoints.size() < 2) {
            canvas.drawText("Not enough data yet", getWidth() / 2f, getHeight() / 2f, textPaint);
            return;
        }

        float width = getWidth();
        float height = getHeight();
        float padding = 40f;
        float chartWidth = width - 2 * padding;
        float chartHeight = height - 2 * padding - 40f; // extra space for labels

        float xStep = chartWidth / (dataPoints.size() - 1);
        
        linePath.reset();
        for (int i = 0; i < dataPoints.size(); i++) {
            float x = padding + i * xStep;
            float y = padding + (1 - (dataPoints.get(i) / 100f)) * chartHeight;
            
            if (i == 0) {
                linePath.moveTo(x, y);
            } else {
                // Simplified "smooth" curve using lineTo for brevity, 
                // or quadTo for actual curves.
                linePath.lineTo(x, y);
            }
            
            // Draw end dot
            if (i == dataPoints.size() - 1) {
                canvas.drawCircle(x, y, 10f, pointPaint);
            }
        }
        canvas.drawPath(linePath, linePaint);

        // Draw Labels (Mon, Wed, Fri, Sun at fixed positions relative to data size)
        for (int i = 0; i < labels.length; i++) {
            float x = padding + (i * (chartWidth / 3f));
            canvas.drawText(labels[i], x, height - 10f, textPaint);
        }
    }
}
