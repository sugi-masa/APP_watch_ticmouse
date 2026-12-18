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

/** Tile that shows the connected PC (if any) and opens TicMouse on tap. */
public class TicMouseTileService extends TileService {
    private static final String RESOURCES_VERSION = "1";

    @Override
    protected ListenableFuture<TileBuilders.Tile> onTileRequest(
            RequestBuilders.TileRequest request) {
        SharedPreferences prefs = getSharedPreferences("ticmouse", Context.MODE_PRIVATE);
        android.bluetooth.BluetoothDevice host = HidSession.get(this).hidHostDevice();
        String connected = host == null ? null : HidSession.deviceName(host);
        String last = prefs.getString("last_pc_name", null);
        String status = connected != null ? connected + " と接続中"
                : last != null ? "未接続（前回: " + last + "）" : "未接続";

        LayoutElementBuilders.LayoutElement layout = new LayoutElementBuilders.Box.Builder()
                .setWidth(DimensionBuilders.expand())
                .setHeight(DimensionBuilders.expand())
                .setModifiers(new ModifiersBuilders.Modifiers.Builder()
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
                .addContent(new LayoutElementBuilders.Column.Builder()
                        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                        .addContent(text("TicMouse", 22f, 0xFFBCE8FF))
                        .addContent(spacer(8f))
                        .addContent(text(status, 15f, 0xFFF0F6FC))
                        .addContent(spacer(8f))
                        .addContent(text("タップで開く", 13f, 0xFFADC1D2))
                        .build())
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

    @Override
    protected ListenableFuture<ResourceBuilders.Resources> onTileResourcesRequest(
            RequestBuilders.ResourcesRequest request) {
        return Futures.immediateFuture(new ResourceBuilders.Resources.Builder()
                .setVersion(RESOURCES_VERSION)
                .build());
    }

    private static LayoutElementBuilders.Text text(String value, float sizeSp, int argb) {
        return new LayoutElementBuilders.Text.Builder()
                .setText(value)
                .setFontStyle(new LayoutElementBuilders.FontStyle.Builder()
                        .setSize(DimensionBuilders.sp(sizeSp))
                        .setColor(ColorBuilders.argb(argb))
                        .build())
                .build();
    }

    private static LayoutElementBuilders.Spacer spacer(float heightDp) {
        return new LayoutElementBuilders.Spacer.Builder()
                .setHeight(DimensionBuilders.dp(heightDp))
                .build();
    }
}
