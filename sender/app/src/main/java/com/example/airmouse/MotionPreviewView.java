package com.example.airmouse;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/** Minimal motion visualizer. Receives actual cursor deltas, not raw rotation. */
public class MotionPreviewView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float x = 0f;
    private float y = 0f;
    private long pulseUntil = 0L;
    private int pulseColor = 0xFF83EBC9;

    public MotionPreviewView(Context context) { super(context); }
    public MotionPreviewView(Context context, AttributeSet attrs) { super(context, attrs); }

    public void addMovement(double dx, double dy) {
        // Screen preview deliberately scales movement down to a manageable range.
        x += (float) dx * 0.6f;
        y += (float) dy * 0.6f;
        constrain();
        postInvalidate();
    }
    public void showClick() { pulseColor = 0xFFFFC6B9; pulseUntil = System.currentTimeMillis() + 260; postInvalidate(); }
    public void showScroll(int amount) { pulseColor = 0xFFBBB0FF; pulseUntil = System.currentTimeMillis() + 260; postInvalidate(); }
    public void resetCursor() { x = 0; y = 0; postInvalidate(); }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float border = dp(18);

        p.setStrokeWidth(dp(1));
        p.setColor(0x264D5063);
        c.drawLine(cx, border, cx, h - border, p);
        c.drawLine(border, cy, w - border, cy, p);

        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        p.setTextSize(dp(11));
        p.setColor(0xFFAAA9C4);
        c.drawText("UP", cx, dp(30), p);
        c.drawText("DOWN", cx, h - dp(21), p);
        c.drawText("LEFT", dp(31), cy - dp(14), p);
        c.drawText("RIGHT", w - dp(34), cy - dp(14), p);

        constrain();
        boolean pulse = System.currentTimeMillis() < pulseUntil;
        p.setStyle(Paint.Style.FILL);
        p.setColor(pulse ? pulseColor : 0x3383EBC9);
        c.drawCircle(cx + x, cy + y, dp(25), p);
        p.setColor(pulse ? pulseColor : 0xFF83EBC9);
        c.drawCircle(cx + x, cy + y, dp(10), p);
        if (pulse) postInvalidateDelayed(40);
    }
    private void constrain() {
        float maxX = Math.max(0f, getWidth() / 2f - dp(54));
        float maxY = Math.max(0f, getHeight() / 2f - dp(55));
        x = Math.max(-maxX, Math.min(maxX, x));
        y = Math.max(-maxY, Math.min(maxY, y));
    }
    private float dp(float d) { return d * getResources().getDisplayMetrics().density; }
}
