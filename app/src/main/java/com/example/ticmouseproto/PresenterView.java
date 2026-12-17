package com.example.ticmouseproto;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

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
    private final SharedPreferences preferences;
    private final Panel home, settings, actions, pointerOptions, confirm, pcs;
    private final Button mode, pptTools, start, blank, end, laser, arrow, disconnectOrPair;
    private final TrackpadView pad;
    private final TextView connectionDetail;
    private Panel current;
    private boolean presentation;
    private float rotaryRemainder;

    PresenterView(Context context, MouseView hid) {
        super(context);
        this.hid = hid;
        preferences = context.getSharedPreferences("ticmouse", Context.MODE_PRIVATE);
        presentation = preferences.getBoolean("presentation", false);
        setBackgroundColor(BACKGROUND);

        home = panel();
        settings = panel();
        actions = panel();
        pointerOptions = panel();
        confirm = panel();
        pcs = panel();
        pad = new TrackpadView(context, new TrackpadView.Controls() {
            @Override public void move(int x, int y) {
                hid.sendHidMotion(x, y);
            }

            @Override public void activate(boolean left) {
                if (!hid.hasHidHost()) return;
                if (presentation) {
                    send(0, left ? PAGE_DOWN : PAGE_UP);
                } else if (hid.sendMouseClick(left)) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
            }
        });
        home.addView(pad, new Position(0, 0, 1, 1));
        ImageButton gear = new ImageButton(context);
        gear.setContentDescription("設定");
        gear.setImageResource(R.drawable.ic_settings);
        gear.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);
        gear.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55a0eaff), null, mask));
        gear.setPadding(0, 0, 0, 0);
        gear.setOnClickListener(view -> show(settings));
        // Keep the icon small within a 48dp target on a 192dp watch.
        home.addView(gear, new Position(.375f, .70f, .625f, .95f));

        backButton(settings, home);
        connectionDetail = label(settings, "", .12f, .285f, .88f, .50f);
        connectionDetail.setTextSize(13);
        connectionDetail.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        mode = button(settings, "", 15, SURFACE, TEXT, .13f, .50f, .49f, .69f, this::changeMode);
        disconnectOrPair = button(settings, "HID接続", 15, ACCENT, INK,
                .51f, .50f, .87f, .69f, hid::onHidButton);
        button(settings, "PC切替", 15, SURFACE, TEXT, .13f, .71f, .49f, .90f,
                () -> { refreshPcList(); show(pcs); });
        pptTools = button(settings, "PPT操作", 15, SURFACE, TEXT, .51f, .71f, .87f, .90f,
                () -> show(actions));

        backButton(pcs, settings);

        backButton(actions, settings);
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

        backButton(confirm, actions);
        label(confirm, "スライドショーを\n終了しますか？", .12f, .325f, .88f, .57f);
        button(confirm, "終了する", 16, WARNING, INK, .23f, .60f, .77f, .85f,
                () -> sendAndReturn(0, ESCAPE));

        show(home);
        refreshConnection();
    }

    void refreshConnection() {
        boolean connected = hid.hasHidHost();
        pad.updateMode(presentation, connected);
        if (!connected) rotaryRemainder = 0;
        mode.setText(presentation ? "モード\nPPT" : "モード\nマウス");
        mode.setContentDescription(presentation ? "PPTモード。押してマウスモードに変更" :
                "マウスモード。押してPPTモードに変更");
        pptTools.setEnabled(presentation);
        connectionDetail.setText(hid.getHidStatus());
        disconnectOrPair.setText(connected ? "HID切断" : "HID接続");
        disconnectOrPair.setEnabled(!hid.isHidBusy());
        start.setEnabled(connected);
        blank.setEnabled(connected);
        end.setEnabled(connected);
        laser.setEnabled(connected);
        arrow.setEnabled(connected);
        if (!connected && current == confirm) show(settings);
        if (current == pcs) refreshPcList();
    }

    private void changeMode() {
        presentation = !presentation;
        preferences.edit().putBoolean("presentation", presentation).apply();
        refreshConnection();
    }

    private void refreshPcList() {
        // Keep only the back button (first child), rebuild PC rows.
        while (pcs.getChildCount() > 1) pcs.removeViewAt(1);
        List<BluetoothDevice> list = hid.bondedPcs();
        BluetoothDevice host = hid.hidHostDevice();
        TextView header = label(pcs, host == null ? "現在: 未接続"
                : "現在: " + MouseView.deviceName(host) + " と接続中", .12f, .16f, .88f, .30f);
        header.setTextSize(13);
        TextView status = label(pcs, hid.getHidStatus(), .12f, .70f, .88f, .83f);
        status.setTextSize(12);
        if (list.isEmpty()) {
            label(pcs, "ペアリング済みPCなし", .12f, .34f, .88f, .52f);
        }
        int rows = Math.min(list.size(), 3);
        for (int i = 0; i < rows; i++) {
            BluetoothDevice pc = list.get(i);
            boolean connected = pc.equals(host);
            float top = .32f + i * .17f;
            button(pcs, (connected ? "●接続中 " : "") + MouseView.deviceName(pc), 14,
                    connected ? ACCENT : SURFACE, connected ? INK : TEXT,
                    .14f, top, .86f, top + .15f, () -> hid.connectToPc(pc));
        }
        button(pcs, "＋ 新しいPCとペアリング", 13, SURFACE, TEXT,
                .14f, .84f, .86f, .97f, hid::openPairingSettings);
    }

    boolean handleRotary(MotionEvent event) {
        if (current != home || event.getActionMasked() != MotionEvent.ACTION_SCROLL
                || !event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) return false;
        if (hid.hasHidHost()) {
            for (int i = 0; i < event.getHistorySize(); i++) {
                rotaryRemainder += event.getHistoricalAxisValue(MotionEvent.AXIS_SCROLL, i);
            }
            rotaryRemainder += event.getAxisValue(MotionEvent.AXIS_SCROLL);
            int ticks = (int) rotaryRemainder;
            rotaryRemainder -= ticks;
            hid.sendScroll(ticks);
        }
        return true;
    }

    void goBack() {
        if (current == confirm || current == pointerOptions) show(actions);
        else if (current == actions) show(settings);
        else if (current == pcs) show(settings);
        else if (current == settings) show(home);
    }

    private boolean send(int modifiers, int key) {
        if (hid.sendPresentationKey(modifiers, key)) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            return true;
        }
        show(settings);
        return false;
    }

    private void sendAndReturn(int modifiers, int key) {
        if (send(modifiers, key)) show(home);
    }

    private void show(Panel panel) {
        if (current == home) {
            pad.reset();
            rotaryRemainder = 0;
        }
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
