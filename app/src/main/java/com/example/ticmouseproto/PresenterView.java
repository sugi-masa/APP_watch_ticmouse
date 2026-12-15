package com.example.ticmouseproto;

import android.annotation.SuppressLint;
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
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
    private final SharedPreferences preferences;
    private final Panel home, settings, actions, pointerOptions, confirm, computers;
    private final PcSearch pcSearch;
    private final LinearLayout pcRows;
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
        computers = panel();
        actions = panel();
        pointerOptions = panel();
        confirm = panel();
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
        mode = button(settings, "", 15, SURFACE, TEXT, .13f, .51f, .49f, .755f, this::changeMode);
        disconnectOrPair = button(settings, "HID接続", 15, ACCENT, INK,
                .51f, .51f, .87f, .755f, () -> {
                    if (!hid.hasHidHost() && (hid.canSearchPc() || PcSearch.hasPairedComputer(context))) {
                        show(computers);
                        searchComputers(false);
                    } else hid.onHidButton();
                });
        pptTools = button(settings, "PPT操作", 15, SURFACE, TEXT, .30f, .77f, .70f, .95f,
                () -> show(actions));

        backButton(computers, settings);
        TextView searchStatus = label(computers, "", .10f, .31f, .90f, .455f);
        searchStatus.setTextSize(13);
        ScrollView list = new ScrollView(context);
        pcRows = new LinearLayout(context);
        pcRows.setOrientation(LinearLayout.VERTICAL);
        list.addView(pcRows);
        computers.addView(list, new Position(.12f, .46f, .88f, .705f));
        pcSearch = new PcSearch(searchStatus, (pc, name) -> {
            Button row = new Button(context);
            row.setAllCaps(false);
            row.setText(name);
            row.setTextColor(ACCENT);
            row.setTextSize(13);
            row.setOnClickListener(v -> {
                show(settings);
                hid.connectToPc(pc);
            });
            pcRows.addView(row);
        });
        button(computers, "再検索", 13, SURFACE, TEXT, .19f, .72f, .49f, .90f, () -> searchComputers(true));
        button(computers, "検出", 13, SURFACE, TEXT, .51f, .72f, .81f, .90f, () -> {
            show(settings);
            hid.onHidButton();
        });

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

    private void searchComputers(boolean rescan) {
        pcRows.removeAllViews();
        pcSearch.start(rescan);
    }

    @Override protected void onDetachedFromWindow() {
        pcSearch.stop();
        super.onDetachedFromWindow();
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
        disconnectOrPair.setText(connected ? "HID切断" : hid.canSearchPc() ? "PC検索" : "HID接続");
        if (connected && current == computers) show(settings);
        disconnectOrPair.setEnabled(!hid.isHidBusy());
        start.setEnabled(connected);
        blank.setEnabled(connected);
        end.setEnabled(connected);
        laser.setEnabled(connected);
        arrow.setEnabled(connected);
        if (!connected && current == confirm) show(settings);
    }

    private void changeMode() {
        presentation = !presentation;
        preferences.edit().putBoolean("presentation", presentation).apply();
        refreshConnection();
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
        else if (current == actions || current == computers) show(settings);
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
        if (current == computers) pcSearch.stop();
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
