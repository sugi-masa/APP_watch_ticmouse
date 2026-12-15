package com.example.ticmouseproto;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.view.WindowManager;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.FrameLayout;

public class MainActivity extends Activity {
    private MouseView mouseView;
    private PresenterView presenterView;
    private OnBackInvokedCallback backCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        mouseView = new MouseView(this);
        presenterView = new PresenterView(this, mouseView, this::showMouse);
        mouseView.setHidStateListener(presenterView::refreshConnection);
        FrameLayout screen = new FrameLayout(this);
        screen.addView(mouseView, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        screen.addView(presenterView, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        mouseView.setVisibility(View.GONE);
        setContentView(screen);
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = this::onBackPressed;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }
    }

    private void showMouse() {
        presenterView.setVisibility(View.GONE);
        mouseView.setVisibility(View.VISIBLE);
    }

    @Override
    public void onBackPressed() {
        if (mouseView.getVisibility() == View.VISIBLE) {
            mouseView.setVisibility(View.GONE);
            presenterView.showHome();
            presenterView.setVisibility(View.VISIBLE);
        } else {
            // Keep rightward pad gestures from exiting the app. The crown press still opens Home.
            presenterView.goBack();
        }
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
            mouseView.onDiscoverableResult(resultCode);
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
