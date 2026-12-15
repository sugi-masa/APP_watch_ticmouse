package com.example.ticmouseproto;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

// Constructed programmatically so the pad can share the activity's HID actions.
@SuppressLint("ViewConstructor")
final class TrackpadView extends View {
    interface Controls {
        void move(int x, int y);
        void activate(boolean left);
    }

    private static final int LEFT_ACTION = View.generateViewId();
    private static final int RIGHT_ACTION = View.generateViewId();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Controls controls;
    private final int touchSlop, doubleTapSlop;
    private final float gain;

    private final Shader face = new RadialGradient(0, -42, 218, 0xff142533, 0xff03080f, Shader.TileMode.CLAMP);
    private final Shader metal = new LinearGradient(-125, -125, 125, 125,
            new int[]{0xff283743, 0xff9fb7c6, 0xff233341, 0xff15222e, 0xff73899a, 0xff263541},
            null, Shader.TileMode.CLAMP);
    private final Path grid = new Path();
    private final Path majorTicks = new Path(), minorTicks = new Path();
    private final Drawable letters;
    private float cx, cy, radius;
    private boolean presentation, connected;
    private int pointerId = -1;
    private boolean dragging;
    private long downAt, previousTap = -1;
    private float startX, startY, lastX, lastY, tapX, tapY, xRemainder, yRemainder;

    TrackpadView(Context context, Controls controls) {
        super(context);
        this.controls = controls;
        letters = context.getDrawable(R.drawable.pad_letters);
        letters.setBounds(-192, -192, 192, 192);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setLetterSpacing(.2f);
        // Build the dial once, leaving gaps for the illuminated arcs.
        for (int angle = 0; angle < 360; angle += 3) {
            int offset = Math.abs(angle % 180 - 90);
            if (offset <= 7 || offset >= 57) continue;
            float x = (float) Math.cos(Math.toRadians(angle));
            float y = (float) Math.sin(Math.toRadians(angle));
            boolean major = angle % 15 == 0;
            int inner = major ? 171 : 175;
            Path ticks = major ? majorTicks : minorTicks;
            ticks.moveTo(180 * x, 180 * y);
            ticks.lineTo(inner * x, inner * y);
        }
        for (int x = -156; x <= 156; x += 12) {
            for (int y = -156; y <= 156; y += 12) {
                if (x * x + y * y < 160 * 160) grid.addCircle(x, y, 1, Path.Direction.CW);
            }
        }
        ViewConfiguration configuration = ViewConfiguration.get(context);
        touchSlop = configuration.getScaledTouchSlop();
        doubleTapSlop = configuration.getScaledDoubleTapSlop();
        gain = 1.6f / getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setContentDescription("マウスパッド。指を滑らせてポインターを移動");
    }

    void updateMode(boolean presentation, boolean connected) {
        if (this.presentation == presentation && this.connected == connected) return;
        this.presentation = presentation;
        this.connected = connected;
        reset();
    }

    void reset() {
        finishTouch();
        previousTap = -1;
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        cx = w / 2f;
        cy = h / 2f;
        radius = Math.min(cx, cy);
    }

    @Override protected void onDraw(Canvas canvas) {
        int accent = presentation ? 0xffbc94ff : 0xff54eaff;
        // The dial and vector lettering share a 384-unit square. Touches stay in screen pixels.
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(radius / 192f, radius / 192f);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(face);
        canvas.drawCircle(0, 0, 192, paint);
        paint.setShader(null);
        paint.setColor(0x34426278);
        canvas.drawPath(grid, paint);
        drawBezel(canvas, accent);
        letters.draw(canvas);
        drawIndicators(canvas, accent);
        canvas.restore();

        if (pointerId != -1) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(accent);
            paint.setAlpha(65);
            canvas.drawCircle(lastX, lastY, radius * .09f, paint);
            paint.setColor(accent);
            canvas.drawCircle(lastX, lastY, radius * .025f, paint);
        }
    }

    private void drawBezel(Canvas canvas, int accent) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setAlpha(190);
        paint.setShader(metal);
        paint.setStrokeWidth(4);
        canvas.drawCircle(0, 0, 186, paint);
        paint.setShader(null);
        paint.setColor(0xff23394a);
        paint.setStrokeWidth(1);
        canvas.drawCircle(0, 0, 166, paint);

        paint.setColor(0xff70889b);
        paint.setStrokeWidth(2.5f);
        canvas.drawPath(majorTicks, paint);
        paint.setColor(0xff344958);
        paint.setStrokeWidth(1.5f);
        canvas.drawPath(minorTicks, paint);

        // Two illuminated rails and shorter index marks at twelve and six.
        for (int side = 0; side < 2; side++) {
            paint.setColor(accent);
            paint.setStrokeWidth(12);
            paint.setAlpha(30);
            canvas.drawArc(-175, -175, 175, 175, -25, 50, false, paint);
            paint.setStrokeWidth(5);
            paint.setAlpha(255);
            canvas.drawArc(-175, -175, 175, 175, -25, 50, false, paint);
            canvas.drawArc(-175, -175, 175, 175, -32, 5, false, paint);
            canvas.drawArc(-175, -175, 175, 175, 27, 5, false, paint);
            canvas.drawArc(-175, -175, 175, 175, 84, 12, false, paint);
            canvas.rotate(180);
        }
    }

    private void drawIndicators(Canvas canvas, int accent) {
        paint.setColor(0xff385467);
        paint.setStrokeWidth(1.5f);
        canvas.drawLine(0, -86, 0, -14, paint);
        canvas.drawLine(0, 14, 0, 86, paint);
        paint.setColor(accent);
        paint.setStrokeWidth(2);
        canvas.drawLine(-6, 0, 6, 0, paint);
        canvas.drawLine(0, -6, 0, 6, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(21);
        paint.setColor(accent);
        canvas.drawText(presentation ? "PPT" : "MOUSE", 0, -107, paint);
        paint.setStyle(connected ? Paint.Style.FILL : Paint.Style.STROKE);
        paint.setColor(connected ? accent : 0xff8098a9);
        canvas.drawCircle(0, -141, 4, paint);

        if (presentation) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            paint.setColor(accent);
            for (int side = 0; side < 2; side++) {
                for (int x = -94; x <= -84; x += 10) {
                    canvas.drawLine(x, 58, x + 7, 65, paint);
                    canvas.drawLine(x, 72, x + 7, 65, paint);
                }
                canvas.scale(-1, 1);
            }
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                pointerId = event.getPointerId(0);
                startX = lastX = event.getX();
                startY = lastY = event.getY();
                downAt = event.getEventTime();
                dragging = false;
                invalidate();
                break;
            case MotionEvent.ACTION_MOVE:
                int index = event.findPointerIndex(pointerId);
                if (index >= 0) updatePosition(event.getX(index), event.getY(index));
                break;
            case MotionEvent.ACTION_UP:
                if (pointerId != -1) {
                    updatePosition(event.getX(), event.getY());
                    if (!dragging && event.getEventTime() - downAt < ViewConfiguration.getLongPressTimeout()) {
                        registerTap(event.getEventTime());
                    } else {
                        previousTap = -1;
                    }
                }
                finishTouch();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                reset();
                break;
            default:
                break;
        }
        return true;
    }

    private void updatePosition(float x, float y) {
        if (!dragging) {
            if (Math.hypot(x - startX, y - startY) <= touchSlop) return;
            dragging = true;
            previousTap = -1;
        }
        xRemainder += (x - lastX) * gain;
        yRemainder += (y - lastY) * gain;
        lastX = x;
        lastY = y;
        int dx = (int) xRemainder;
        int dy = (int) yRemainder;
        xRemainder -= dx;
        yRemainder -= dy;
        if (dx != 0 || dy != 0) controls.move(dx, dy);
        invalidate();
    }

    private void registerTap(long when) {
        boolean left = startX < cx;
        if (previousTap >= 0 && downAt - previousTap <= ViewConfiguration.getDoubleTapTimeout()
                && left == (tapX < cx) && Math.hypot(startX - tapX, startY - tapY) <= doubleTapSlop) {
            previousTap = -1;
            controls.activate(left);
        } else {
            previousTap = when;
            tapX = startX;
            tapY = startY;
        }
    }

    private void finishTouch() {
        pointerId = -1;
        xRemainder = yRemainder = 0;
        invalidate();
    }

    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (!hasWindowFocus) reset();
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(LEFT_ACTION, presentation ? "次へ" : "左クリック"));
        info.addAction(new AccessibilityNodeInfo.AccessibilityAction(RIGHT_ACTION, presentation ? "戻る" : "右クリック"));
    }

    @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == LEFT_ACTION || action == RIGHT_ACTION) {
            controls.activate(action == LEFT_ACTION);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }
}
