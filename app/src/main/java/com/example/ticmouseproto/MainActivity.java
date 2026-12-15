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

public class MainActivity extends Activity {
    private MouseView mouseView;
    private PresenterView presenterView;
    private Integer discoverableResult;
    private OnBackInvokedCallback backCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        mouseView = new MouseView(this);
        presenterView = new PresenterView(this, mouseView);
        mouseView.setHidStateListener(presenterView::refreshConnection);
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
        if (Build.VERSION.SDK_INT >= 31 && requestCode == MouseView.REQ_BT_CONNECT && mouseView != null) {
            boolean granted = checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
                    == PackageManager.PERMISSION_GRANTED;
            mouseView.onBluetoothPermissionResult(granted);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MouseView.REQ_BT_DISCOVERABLE && mouseView != null) {
            discoverableResult = resultCode;
        }
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        // Wear OS can unregister the HID app while its system dialog is in front.
        if (discoverableResult != null) {
            mouseView.onDiscoverableResult(discoverableResult);
            discoverableResult = null;
        } else {
            mouseView.restoreConnectedHost();
        }
    }

    @Override
    protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
        }
        if (mouseView != null) mouseView.shutdown();
        super.onDestroy();
    }
}
