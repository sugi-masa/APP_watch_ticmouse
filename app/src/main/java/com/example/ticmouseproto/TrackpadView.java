package com.example.ticmouseproto;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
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
    private static final int ACCENT = 0xff86e5f4;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Controls controls;
    private final int touchSlop, doubleTapSlop;
    private final float gain;

    private Shader face;
    private float cx, cy, radius;
    private boolean presentation, connected;
    private int pointerId = -1;
    private boolean dragging;
    private long downAt, previousTap = -1;
    private float startX, startY, lastX, lastY, tapX, tapY, xRemainder, yRemainder;

    TrackpadView(Context context, Controls controls) {
        super(context);
        this.controls = controls;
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
        face = new LinearGradient(0, 0, w, Math.max(1, h),
                new int[]{0xff23333e, 0xff11191f, 0xff19252d, 0xff0d1419},
                new float[]{0f, .38f, .69f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(face);
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(radius * .009f);
        paint.setColor(0xff455764);
        canvas.drawCircle(cx, cy, radius * .965f, paint);
        paint.setColor(0xff253b47);
        canvas.drawCircle(cx, cy, radius * .92f, paint);
        canvas.drawLine(cx, cy - radius * .48f, cx, cy + radius * .45f, paint);
        for (int i = -5; i <= 5; i++) {
            paint.setColor(i == 0 ? ACCENT : 0xff405963);
            float x = cx + i * radius * .066f;
            canvas.drawLine(x, cy - radius * .86f, x, cy - radius * .82f, paint);
        }

        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(radius * .115f);
        paint.setColor(connected ? ACCENT : 0xffafc0ca);
        canvas.drawText(presentation ? "PPT" : "マウス", cx, cy - radius * .63f, paint);
        paint.setTextSize(radius * .16f);
        paint.setColor(0xffdbe8ed);
        canvas.drawText(presentation ? "次へ" : "左クリック", cx - radius * .43f, cy, paint);
        canvas.drawText(presentation ? "戻る" : "右クリック", cx + radius * .43f, cy, paint);
        paint.setTextSize(radius * .091f);
        paint.setColor(0xffa2b7c3);
        canvas.drawText("ダブルタップ", cx - radius * .43f, cy + radius * .16f, paint);
        canvas.drawText("ダブルタップ", cx + radius * .43f, cy + radius * .16f, paint);
        if (pointerId != -1) {
            paint.setColor(0x4086e5f4);
            canvas.drawCircle(lastX, lastY, radius * .07f, paint);
            paint.setColor(ACCENT);
            canvas.drawCircle(lastX, lastY, radius * .021f, paint);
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
