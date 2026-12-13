package com.example.ticmouseproto;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

// Created by MainActivity with its shared Bluetooth HID transport.
@SuppressLint("ViewConstructor")
final class PresenterView extends FrameLayout {
    private static final int BACKGROUND = 0xff101821;
    private static final int SURFACE = 0xff223244;
    private static final int TEXT = 0xfff0f6fc;
    private static final int MUTED = 0xffadc1d2;
    private static final int ACCENT = 0xffbce8ff;
    private static final int INK = 0xff0f2a3a;
    private static final int WARNING = 0xffffcfb8;

    // Usage IDs from the HID Keyboard/Keypad usage page.
    private static final int PAGE_DOWN = 0x4e, PAGE_UP = 0x4b;
    private static final int F5 = 0x3e, LEFT_SHIFT = 0x02, B = 0x05, ESCAPE = 0x29;
    private static final int LEFT_CONTROL = 0x01, A = 0x04, L = 0x0f;

    private final MouseView hid;
    private final Panel home, actions, pointerOptions, connection, confirm;
    private final Button status, next, previous, start, blank, end, laser, arrow, disconnectOrPair;
    private final TextView connectionDetail;
    private Panel current;

    PresenterView(Context context, MouseView hid, Runnable showMouse) {
        super(context);
        this.hid = hid;
        setBackgroundColor(BACKGROUND);

        home = panel();
        actions = panel();
        pointerOptions = panel();
        connection = panel();
        confirm = panel();
        status = button(home, "PCと接続", 14, SURFACE, TEXT, .25f, .055f, .75f, .248f, () -> {
            show(connection);
            if (!hid.hasHidHost() && !hid.isHidBusy()) hid.onHidButton();
        });
        MouseView board = new MouseView(context, hid);
        board.setContentDescription("ポインター操作。中央レバーで連続移動、外周の矢印で微調整");
        home.addView(board, new Position(.25f, .25f, .75f, .75f));
        previous = button(home, "‹\n戻る", 15, SURFACE, TEXT, .025f, .36f, .24f, .64f,
                () -> send(0, PAGE_UP));
        next = button(home, "›\n次へ", 15, ACCENT, INK, .76f, .36f, .975f, .64f,
                () -> send(0, PAGE_DOWN));
        previous.setContentDescription("前のスライドまたはアニメーション");
        next.setContentDescription("次のスライドまたはアニメーション");
        button(home, "操作", 16, SURFACE, TEXT, .29f, .757f, .71f, .95f, () -> show(actions));

        backButton(actions, home);
        start = button(actions, "現在から\n開始", 14, ACCENT, INK, .13f, .325f, .49f, .575f,
                () -> sendAndReturn(LEFT_SHIFT, F5));
        blank = button(actions, "黒画面\n切替", 14, SURFACE, TEXT, .51f, .325f, .87f, .575f,
                () -> sendAndReturn(0, B));
        end = button(actions, "発表終了", 14, SURFACE, WARNING, .16f, .595f, .49f, .845f,
                () -> show(confirm));
        button(actions, "ポインター", 13, SURFACE, TEXT, .51f, .595f, .84f, .845f, () -> show(pointerOptions));

        backButton(pointerOptions, actions);
        laser = button(pointerOptions, "レーザー", 14, ACCENT, INK, .13f, .325f, .49f, .575f,
                () -> sendAndReturn(LEFT_CONTROL, L));
        arrow = button(pointerOptions, "矢印", 15, SURFACE, TEXT, .51f, .325f, .87f, .575f,
                () -> sendAndReturn(LEFT_CONTROL, A));
        button(pointerOptions, "マウス画面", 15, SURFACE, TEXT, .22f, .595f, .78f, .845f, showMouse);

        backButton(connection, home);
        connectionDetail = label(connection, "", .13f, .325f, .87f, .59f);
        connectionDetail.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        disconnectOrPair = button(connection, "ペアリング", 16, ACCENT, INK,
                .22f, .61f, .78f, .86f, hid::onHidButton);

        backButton(confirm, actions);
        label(confirm, "スライドショーを\n終了しますか？", .12f, .325f, .88f, .57f);
        button(confirm, "終了する", 16, WARNING, INK, .23f, .60f, .77f, .85f,
                () -> sendAndReturn(0, ESCAPE));

        show(home);
        refreshConnection();
    }

    void refreshConnection() {
        boolean connected = hid.hasHidHost();
        status.setText(connected ? "● PC接続済み" : hid.isHidBusy() ? "接続中…" : "PCと接続");
        connectionDetail.setText(hid.getHidStatus());
        disconnectOrPair.setText(connected ? "切断" : "ペアリング");
        disconnectOrPair.setEnabled(!hid.isHidBusy());
        next.setEnabled(connected);
        previous.setEnabled(connected);
        start.setEnabled(connected);
        blank.setEnabled(connected);
        end.setEnabled(connected);
        laser.setEnabled(connected);
        arrow.setEnabled(connected);
        if (!connected && current == confirm) show(connection);
    }

    void showHome() {
        show(home);
    }

    boolean goBack() {
        if (current == home) return false;
        show(current == confirm || current == pointerOptions ? actions : home);
        return true;
    }

    private boolean send(int modifiers, int key) {
        if (hid.sendPresentationKey(modifiers, key)) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            return true;
        }
        show(connection);
        return false;
    }

    private void sendAndReturn(int modifiers, int key) {
        if (send(modifiers, key)) show(home);
    }

    private void show(Panel panel) {
        if (current != null) current.setVisibility(GONE);
        current = panel;
        panel.setVisibility(VISIBLE);
    }

    private Panel panel() {
        Panel panel = new Panel(getContext());
        panel.setVisibility(GONE);
        addView(panel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        return panel;
    }

    private void backButton(Panel panel, Panel target) {
        button(panel, "‹  戻る", 15, SURFACE, TEXT, .25f, .06f, .75f, .31f, () -> show(target));
    }

    private TextView label(Panel panel, String text, float left, float top, float right, float bottom) {
        TextView label = new TextView(getContext());
        label.setText(text);
        label.setTextColor(MUTED);
        label.setTextSize(15);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(3);
        panel.addView(label, new Position(left, top, right, bottom));
        return label;
    }

    private Button button(Panel panel, String text, int textSize, int color, int ink,
                          float left, float top, float right, float bottom, Runnable click) {
        Button button = new Button(getContext());
        button.setText(text);
        button.setTextSize(textSize);
        button.setAllCaps(false);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{0xff9eb5c7, ink}));
        button.setGravity(Gravity.CENTER);
        button.setPadding(0, 0, 0, 0);
        button.setMinimumWidth(0);
        button.setMinimumHeight(0);
        button.setMinWidth(0);
        button.setMinHeight(0);
        button.setStateListAnimator(null);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{SURFACE, color}));
        shape.setCornerRadius(18 * getResources().getDisplayMetrics().density);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.argb(45, 251, 253, 255)),
                shape, null));
        button.setOnClickListener(view -> click.run());
        panel.addView(button, new Position(left, top, right, bottom));
        return button;
    }

    private static final class Position extends ViewGroup.LayoutParams {
        final float left, top, right, bottom;

        Position(float left, float top, float right, float bottom) {
            super(WRAP_CONTENT, WRAP_CONTENT);
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    // Position controls in the largest centered square so round corners stay clear.
    private static final class Panel extends ViewGroup {
        Panel(Context context) { super(context); }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = MeasureSpec.getSize(heightSpec);
            int size = Math.min(width, height);
            setMeasuredDimension(width, height);
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                Position p = (Position) child.getLayoutParams();
                child.measure(MeasureSpec.makeMeasureSpec(Math.round(p.right * size) - Math.round(p.left * size), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(Math.round(p.bottom * size) - Math.round(p.top * size), MeasureSpec.EXACTLY));
            }
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int size = Math.min(getWidth(), getHeight());
            int x = (getWidth() - size) / 2;
            int y = (getHeight() - size) / 2;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                Position p = (Position) child.getLayoutParams();
                child.layout(x + Math.round(p.left * size), y + Math.round(p.top * size),
                        x + Math.round(p.right * size), y + Math.round(p.bottom * size));
            }
        }
    }
}
