package com.example.ticmouseproto;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

public class MainActivity extends Activity implements HidSession.Ui {
    private static final int REQ_BT_CONNECT = 42;
    private HidSession hid;
    private PresenterView presenterView;
    private OnBackInvokedCallback backCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hid = HidSession.get(this);
        presenterView = new PresenterView(this, hid);
        setContentView(presenterView);
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = this::onBackPressed;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }
    }

    @Override
    public void onBackPressed() {
        // A rightward gesture on the active pad must never leave the activity.
        presenterView.goBack();
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        return (presenterView != null && presenterView.handleRotary(event)) || super.dispatchGenericMotionEvent(event);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (Build.VERSION.SDK_INT >= 31 && requestCode == REQ_BT_CONNECT && hid != null) {
            boolean granted = checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
            hid.onBluetoothPermissionResult(granted);
        }
    }

    @Override public void requestBluetooth() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.POST_NOTIFICATIONS}, REQ_BT_CONNECT);
        } else if (Build.VERSION.SDK_INT >= 31) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQ_BT_CONNECT);
        }
    }

    @Override public void showBluetoothSettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            android.widget.Toast.makeText(this, "設定 → 接続 → Bluetoothを開いてください",
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @Override public void refresh() { presenterView.refreshConnection(); }

    @Override protected void onPostResume() {
        super.onPostResume();
        hid.attach(this);
    }

    @Override protected void onPause() {
        hid.detach(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
        }
        super.onDestroy();
    }
}
