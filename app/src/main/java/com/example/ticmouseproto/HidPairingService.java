package com.example.ticmouseproto;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

/** Keep HID registration alive while Wear OS shows its own Bluetooth dialogs. */
public final class HidPairingService extends Service {
    private static final String CHANNEL = "hid_pairing";
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable expire = this::stopSelf;

    static void begin(Context context) {
        try {
            context.startForegroundService(new Intent(context, HidPairingService.class));
        } catch (SecurityException | IllegalStateException e) {
            Log.w("TicMouse", "Pairing limited to visible activity", e);
        }
    }

    static void end(Context context) {
        context.stopService(new Intent(context, HidPairingService.class));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, "PCとのペアリング", NotificationManager.IMPORTANCE_LOW));
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle("TicMouse")
                .setContentText("PCとのHID接続を待っています")
                .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
                .setOnlyAlertOnce(true)
                .build();
        try {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            timer.removeCallbacks(expire);
            timer.postDelayed(expire, 150000);
        } catch (SecurityException | IllegalStateException e) {
            Log.w("TicMouse", "Pairing service unavailable", e);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        timer.removeCallbacks(expire);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
