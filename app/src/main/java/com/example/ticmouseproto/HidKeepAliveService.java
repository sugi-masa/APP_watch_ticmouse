package com.example.ticmouseproto;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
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

    static void start(Context context, int token) {
        context.startForegroundService(new Intent(context, HidKeepAliveService.class)
                .putExtra("token", token));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Log.i("TicMouseHID", "service onCreate");
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "HID接続", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Log.i("TicMouseHID", "service onStartCommand");
        HidSession session = HidSession.get(this);
        int token = intent == null ? -1 : intent.getIntExtra("token", -1);
        Intent openApp = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID);
        Notification notification = builder
                .setContentTitle("TicMouse")
                .setContentText("HID動作中。タップで操作画面を開きます")
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();
        try {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            Log.i(HidSession.TAG, "foreground ready token=" + token);
            if (session.starting(token)) session.foreground(this, token);
            else stopSelf(startId);
        } catch (IllegalStateException | SecurityException e) {
            Log.e(HidSession.TAG, "foreground failed", e);
            if (session.starting(token)) session.stop("サービス起動不可");
            stopSelf(startId);
        }
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        HidSession.get(this).serviceDestroyed(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
