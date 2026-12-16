package com.example.ticmouseproto;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * Keeps the app in a foreground state while the Bluetooth HID device is
 * registered. Android may drop the HID registration when the app leaves
 * the foreground, which is exactly what happens when the user opens the
 * watch Bluetooth settings to search for and pair with the PC. Running
 * this service during pairing is meant to keep the HID SDP record alive
 * while Windows queries the watch's services.
 */
public class HidKeepAliveService extends Service {
    private static final String CHANNEL_ID = "hid_keepalive";
    private static final int NOTIFICATION_ID = 1;

    static void start(Context context) {
        Log.i("TicMouseHID", "service start() called");
        Intent intent = new Intent(context, HidKeepAliveService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    static void stop(Context context) {
        context.stopService(new Intent(context, HidKeepAliveService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i("TicMouseHID", "service onCreate");
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "HID接続", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.i("TicMouseHID", "service onStartCommand");
        Intent openApp = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        Notification notification = builder
                .setContentTitle("TicMouse HID登録中")
                .setContentText("PCとのペアリング中はこのままにしてください")
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        Log.i("TicMouseHID", "service startForeground done");
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
