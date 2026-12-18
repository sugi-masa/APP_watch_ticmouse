package com.example.ticmouseproto;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.widget.Button;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import java.util.concurrent.FutureTask;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;

public final class PresenterViewTest {
    private static final class TestHost extends HidSession {
        final List<String> events = new ArrayList<>();
        TestHost(Context context) { super(context); }
        @Override boolean hasHidHost() { return true; }
        @Override void sendHidMotion(int x, int y) { events.add("move:" + x + ":" + y); }
        @Override boolean sendMouseClick(boolean left) { events.add(left ? "click:left" : "click:right"); return true; }
        @Override boolean sendPresentationKey(int modifiers, int usage) {
            events.add("key:" + modifiers + ":" + usage); return true;
        }
        @Override void sendScroll(int ticks) { if (ticks != 0) events.add("wheel:" + ticks); }
    }

    @Test public void gesturesAndCrown() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferences prefs = context.getSharedPreferences("ticmouse", 0);
        boolean hadMode = prefs.contains("presentation");
        boolean mode = prefs.getBoolean("presentation", false);
        try {
            prefs.edit().putBoolean("presentation", false).apply();
            FutureTask<Void> test = new FutureTask<>(() -> { verify(context); return null; });
            InstrumentationRegistry.getInstrumentation().runOnMainSync(test);
            test.get();
        } finally {
            if (hadMode) prefs.edit().putBoolean("presentation", mode).apply();
            else prefs.edit().remove("presentation").apply();
        }
    }

    @Test public void tileContainsOnePageAndMatchingResources() throws Exception {
        class TestTile extends TicMouseTileService {
            TestTile(Context context) { attachBaseContext(context); }
        }
        TestTile tile = new TestTile(InstrumentationRegistry.getInstrumentation().getTargetContext());
        androidx.wear.tiles.TileBuilders.Tile page = tile.onTileRequest(null).get();
        equal(page.getTileTimeline().getTimelineEntries().size(), 1, "tile page");
        equal(tile.onTileResourcesRequest(null).get().getVersion(), page.getResourcesVersion(), "resources");
    }

    private void verify(Context context) throws Exception {
        TestHost host = new TestHost(context);
        PresenterView view = new PresenterView(context, host);
        view.measure(android.view.View.MeasureSpec.makeMeasureSpec(384, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(384, android.view.View.MeasureSpec.EXACTLY));
        view.layout(0,0,384,384);
        TrackpadView pad = field(view,"pad",TrackpadView.class);
        long t = SystemClock.uptimeMillis();
        tap(pad, t, 100);
        equal(host.events, new ArrayList<String>(), "single tap");
        tap(pad, t + 140, 100);
        tap(pad, t + 550, 282);
        tap(pad, t + 670, 282);
        tap(pad, t + 1100, 100);
        tap(pad, t + 1240, 282);
        equal(host.events, Arrays.asList("click:left","click:right"), "double taps and mixed sides");
        touch(pad,t+2000,t+2000,MotionEvent.ACTION_DOWN,70);
        touch(pad,t+2000,t+2040,MotionEvent.ACTION_MOVE,130);
        touch(pad,t+2000,t+2110,MotionEvent.ACTION_CANCEL,130);
        check(host.events.get(2).startsWith("move:"), "drag moved");
        int before = host.events.size();
        tap(pad,t+2250,130);
        equal(host.events.size(),before,"cancelled drag never clicks");
        field(view,"mode",Button.class).performClick();
        tap(pad,t+3000,100);
        tap(pad,t+3120,100);
        tap(pad,t+3500,280);
        tap(pad,t+3620,280);
        equal(host.events.subList(before,host.events.size()), Arrays.asList("key:0:78","key:0:75"), "PPT left/right");
        for (int i=0;i<3;i++) rotary(view,.4f,InputDevice.SOURCE_ROTARY_ENCODER);
        rotary(view,-1.6f,InputDevice.SOURCE_ROTARY_ENCODER);
        equal(host.events.subList(before+2,host.events.size()), Arrays.asList("wheel:1","wheel:-1"), "rotary accumulation and direction");
        check(Arrays.equals(HidReports.mouse(2,0,0,-1,false), new byte[]{2,0,0,-1}), "HID mouse packet");
        check(Arrays.equals(HidReports.mouse(1,10,-7,3,true), new byte[]{1,10,-7}), "HID boot mouse packet");
    }

    private static <T> T field(Object object,String name,Class<T> type) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(object));
    }
    private static void tap(TrackpadView view,long time,int x) {
        touch(view,time,time,MotionEvent.ACTION_DOWN,x);
        touch(view,time,time+30,MotionEvent.ACTION_UP,x);
    }
    private static void touch(TrackpadView view,long down,long when,int action,int x) {
        MotionEvent event = MotionEvent.obtain(down,when,action,x,190,0);
        try { view.onTouchEvent(event); } finally { event.recycle(); }
    }
    private static void rotary(PresenterView view,float scroll,int source) {
        MotionEvent.PointerProperties property = new MotionEvent.PointerProperties(); property.id = 0;
        MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
        coords.setAxisValue(MotionEvent.AXIS_SCROLL,scroll);
        long time = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(time,time,MotionEvent.ACTION_SCROLL,1,
              new MotionEvent.PointerProperties[]{property},new MotionEvent.PointerCoords[]{coords},
              0,0,1,1,0,0,source,0);
        try { check(view.handleRotary(event),"rotary handled"); } finally { event.recycle(); }
    }
    private static void equal(Object actual,Object expected,String message) {
        check(expected.equals(actual),message + ": " + actual);
    }
    private static void check(boolean value,String message) {
        if (!value) throw new AssertionError(message);
    }
}
