package com.example.ticmouseproto;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.wear.protolayout.ActionBuilders;
import androidx.wear.protolayout.ColorBuilders;
import androidx.wear.protolayout.DimensionBuilders;
import androidx.wear.protolayout.LayoutElementBuilders;
import androidx.wear.protolayout.ModifiersBuilders;
import androidx.wear.protolayout.ResourceBuilders;
import androidx.wear.protolayout.TimelineBuilders;
import androidx.wear.tiles.RequestBuilders;
import androidx.wear.tiles.TileBuilders;
import androidx.wear.tiles.TileService;

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

/**
 * Tile that shows the connected PC (if any) and opens TicMouse on tap.
 *
 * Design: dark navy disc with an accent ring and a mouse glyph in the
 * centre. The accent is green while a PC is connected and muted blue-grey
 * otherwise, so the state reads at a glance; the pill under the title
 * repeats it in words with the PC name.
 */
public class TicMouseTileService extends TileService {
    private static final String RESOURCES_VERSION = "2";

    private static final int BG = 0xFF040A12;
    private static final int MOUSE_BG = 0xFF102030;
    private static final int TEXT = 0xFFF0F6FC;
    private static final int MUTED = 0xFF8CAAC3;
    private static final int ACCENT_CONNECTED = 0xFF34FFBE;
    private static final int ACCENT_IDLE = 0xFF7DA0BE;
    private static final int PILL_CONNECTED = 0xFF0A2822;
    private static final int PILL_IDLE = 0xFF121C28;

    @Override
    protected ListenableFuture<TileBuilders.Tile> onTileRequest(
            RequestBuilders.TileRequest request) {
        SharedPreferences prefs = getSharedPreferences("ticmouse", Context.MODE_PRIVATE);
        android.bluetooth.BluetoothDevice host = HidSession.get(this).hidHostDevice();
        String connected = host == null ? prefs.getString("connected_pc_name", null)
                : HidSession.deviceName(host);
        String last = prefs.getString("last_pc_name", null);
        boolean isConnected = connected != null;
        String status = isConnected ? connected + " と接続中"
                : last != null ? "未接続（前回: " + last + "）" : "未接続";
        int accent = isConnected ? ACCENT_CONNECTED : ACCENT_IDLE;

        LayoutElementBuilders.LayoutElement content =
                new LayoutElementBuilders.Column.Builder()
                        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                        .addContent(mouseGlyph(accent))
                        .addContent(spacer(10f))
                        .addContent(text("TicMouse", 22f, TEXT, true))
                        .addContent(spacer(8f))
                        .addContent(statusPill(status, accent,
                                isConnected ? PILL_CONNECTED : PILL_IDLE))
                        .addContent(spacer(8f))
                        .addContent(text("タップで開く", 12f, MUTED, false))
                        .build();

        // Accent ring following the round screen edge.
        LayoutElementBuilders.LayoutElement ring = new LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.expand())
                .setHeight(DimensionBuilders.expand())
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .setModifiers(new ModifiersBuilders.Modifiers.Builder()
                        .setBackground(new ModifiersBuilders.Background.Builder()
                                .setColor(ColorBuilders.argb(BG))
                                .setCorner(corner(999f))
                                .build())
                        .setBorder(new ModifiersBuilders.Border.Builder()
                                .setWidth(DimensionBuilders.dp(3f))
                                .setColor(ColorBuilders.argb(accent))
                                .build())
                        .build())
                .addContent(content)
                .build();

        LayoutElementBuilders.LayoutElement layout = new LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.expand())
                .setHeight(DimensionBuilders.expand())
                .setModifiers(new ModifiersBuilders.Modifiers.Builder()
                        .setBackground(new ModifiersBuilders.Background.Builder()
                                .setColor(ColorBuilders.argb(BG))
                                .build())
                        .setPadding(new ModifiersBuilders.Padding.Builder()
                                .setAll(DimensionBuilders.dp(6f))
                                .build())
                        .setClickable(new ModifiersBuilders.Clickable.Builder()
                                .setId("open")
                                .setOnClick(new ActionBuilders.LaunchAction.Builder()
                                        .setAndroidActivity(new ActionBuilders.AndroidActivity.Builder()
                                                .setPackageName(getPackageName())
                                                .setClassName(MainActivity.class.getName())
                                                .build())
                                        .build())
                                .build())
                        .build())
                .addContent(ring)
                .build();

        TileBuilders.Tile tile = new TileBuilders.Tile.Builder()
                .setResourcesVersion(RESOURCES_VERSION)
                .setTileTimeline(new TimelineBuilders.Timeline.Builder()
                        .addTimelineEntry(new TimelineBuilders.TimelineEntry.Builder()
                                .setLayout(new LayoutElementBuilders.Layout.Builder()
                                        .setRoot(layout)
                                        .build())
                                .build())
                        .build())
                .build();
        return Futures.immediateFuture(tile);
    }

    /** Mouse body with wheel and L/R markings, drawn from rounded boxes. */
    private static LayoutElementBuilders.LayoutElement mouseGlyph(int accent) {
        LayoutElementBuilders.LayoutElement wheel = new LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.dp(10f))
                .setHeight(DimensionBuilders.dp(22f))
                .setModifiers(new ModifiersBuilders.Modifiers.Builder()
                        .setBackground(new ModifiersBuilders.Background.Builder()
                                .setColor(ColorBuilders.argb(accent))
                                .setCorner(corner(5f))
                                .build())
                        .build())
                .build();
        LayoutElementBuilders.LayoutElement buttons = new LayoutElementBuilders.Row.Builder()
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .addContent(text("L", 15f, 0xFFBCE8FF, true))
                .addContent(new LayoutElementBuilders.Spacer.Builder()
                        .setWidth(DimensionBuilders.dp(22f))
                        .build())
                .addContent(text("R", 15f, 0xFFBCE8FF, true))
                .build();
        LayoutElementBuilders.LayoutElement inner =
                new LayoutElementBuilders.Column.Builder()
                        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                        .addContent(wheel)
                        .addContent(spacer(14f))
                        .addContent(buttons)
                        .build();
        return new LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.dp(64f))
                .setHeight(DimensionBuilders.dp(92f))
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .setModifiers(new ModifiersBuilders.Modifiers.Builder()
                        .setBackground(new ModifiersBuilders.Background.Builder()
                                .setColor(ColorBuilders.argb(MOUSE_BG))
                                .setCorner(corner(32f))
                                .build())
                        .setBorder(new ModifiersBuilders.Border.Builder()
                                .setWidth(DimensionBuilders.dp(2f))
                                .setColor(ColorBuilders.argb(accent))
                                .build())
                        .setPadding(new ModifiersBuilders.Padding.Builder()
                                .setTop(DimensionBuilders.dp(12f))
                                .build())
                        .build())
                .addContent(inner)
                .build();
    }

    private static LayoutElementBuilders.LayoutElement statusPill(
            String status, int accent, int pillBg) {
        LayoutElementBuilders.LayoutElement dot = new LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.dp(8f))
                .setHeight(DimensionBuilders.dp(8f))
                .setModifiers(new ModifiersBuilders.Modifiers.Builder()
                        .setBackground(new ModifiersBuilders.Background.Builder()
                                .setColor(ColorBuilders.argb(accent))
                                .setCorner(corner(4f))
                                .build())
                        .build())
                .build();
        LayoutElementBuilders.LayoutElement row = new LayoutElementBuilders.Row.Builder()
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .addContent(dot)
                .addContent(new LayoutElementBuilders.Spacer.Builder()
                        .setWidth(DimensionBuilders.dp(7f))
                        .build())
                .addContent(text(status, 14f, TEXT, false))
                .build();
        return new LayoutElementBuilders.Box.Builder()
                .setModifiers(new ModifiersBuilders.Modifiers.Builder()
                        .setBackground(new ModifiersBuilders.Background.Builder()
                                .setColor(ColorBuilders.argb(pillBg))
                                .setCorner(corner(999f))
                                .build())
                        .setBorder(new ModifiersBuilders.Border.Builder()
                                .setWidth(DimensionBuilders.dp(1f))
                                .setColor(ColorBuilders.argb(accent))
                                .build())
                        .setPadding(new ModifiersBuilders.Padding.Builder()
                                .setStart(DimensionBuilders.dp(14f))
                                .setEnd(DimensionBuilders.dp(14f))
                                .setTop(DimensionBuilders.dp(6f))
                                .setBottom(DimensionBuilders.dp(6f))
                                .build())
                        .build())
                .addContent(row)
                .build();
    }

    @Override
    protected ListenableFuture<ResourceBuilders.Resources> onTileResourcesRequest(
            RequestBuilders.ResourcesRequest request) {
        return Futures.immediateFuture(new ResourceBuilders.Resources.Builder()
                .setVersion(RESOURCES_VERSION)
                .build());
    }

    private static ModifiersBuilders.Corner corner(float radiusDp) {
        return new ModifiersBuilders.Corner.Builder()
                .setRadius(DimensionBuilders.dp(radiusDp))
                .build();
    }

    private static LayoutElementBuilders.Text text(
            String value, float sizeSp, int argb, boolean bold) {
        LayoutElementBuilders.FontStyle.Builder style =
                new LayoutElementBuilders.FontStyle.Builder()
                        .setSize(DimensionBuilders.sp(sizeSp))
                        .setColor(ColorBuilders.argb(argb));
        if (bold) {
            style.setWeight(new LayoutElementBuilders.FontWeightProp.Builder()
                    .setValue(LayoutElementBuilders.FONT_WEIGHT_BOLD).build());
        }
        return new LayoutElementBuilders.Text.Builder()
                .setText(value)
                .setFontStyle(style.build())
                .build();
    }

    private static LayoutElementBuilders.Spacer spacer(float heightDp) {
        return new LayoutElementBuilders.Spacer.Builder()
                .setHeight(DimensionBuilders.dp(heightDp))
                .build();
    }
}
