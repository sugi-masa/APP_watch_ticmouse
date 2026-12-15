package com.example.ticmouseproto;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;

/** One user-initiated search, limited to computers reported by Bluetooth Classic. */
final class PcSearch extends BroadcastReceiver {
    private final Context context;
    private final TextView status;
    private final BiConsumer<BluetoothDevice, String> addRow;
    private final Set<BluetoothDevice> results = new HashSet<>();
    private BluetoothAdapter adapter;
    private boolean listening, scanning;

    PcSearch(TextView status, BiConsumer<BluetoothDevice, String> addRow) {
        context = status.getContext();
        this.status = status;
        this.addRow = addRow;
    }

    static boolean hasPairedComputer(Context context) {
        if (Build.VERSION.SDK_INT >= 31 && context.checkSelfPermission(
                Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return false;
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) return false;
        try {
            for (BluetoothDevice device : adapter.getBondedDevices()) {
                if (computerName(device) != null) return true;
            }
        } catch (SecurityException ignored) {
            // The normal HID button will request the missing permissions.
        }
        return false;
    }

    void start(boolean rescan) {
        stop();
        results.clear();
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
        try {
            if (adapter == null || !adapter.isEnabled()) {
                status.setText("Bluetoothをオンに");
                return;
            }
            for (BluetoothDevice device : adapter.getBondedDevices()) add(device);
            if (!results.isEmpty() && !rescan) {
                status.setText(R.string.paired_computers);
                return;
            }
            if (Build.VERSION.SDK_INT < 31) {
                status.setText("登録済みのPCのみ");
                return;
            }
            if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                status.setText("付近のデバイスを許可");
                return;
            }
            IntentFilter filter = new IntentFilter(BluetoothDevice.ACTION_FOUND);
            filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
            // Both broadcasts are protected by Android and sent by the Bluetooth service.
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(this, filter, Context.RECEIVER_EXPORTED);
            else context.registerReceiver(this, filter);
            listening = true;
            scanning = adapter.startDiscovery();
            status.setText(scanning ? "PCを検索中…" : "検索を開始できません");
            if (!scanning) stop();
        } catch (SecurityException e) {
            stop();
            status.setText("付近のデバイスを許可");
        }
    }

    private static String computerName(BluetoothDevice device) throws SecurityException {
        BluetoothClass type = device.getBluetoothClass();
        if (type == null || type.getMajorDeviceClass() != BluetoothClass.Device.Major.COMPUTER) return null;
        String name = device.getName();
        return name == null || name.trim().isEmpty() ? null : name;
    }

    private void add(BluetoothDevice device) throws SecurityException {
        if (device == null || results.contains(device)) return;
        String name = computerName(device);
        if (name == null) return;
        results.add(device);
        addRow.accept(device, name);
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (!listening) return;
        if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(intent.getAction())) {
            scanning = false;
            status.setText(results.isEmpty() ? "PC側の検出をオンに" : "接続するPCを選択");
            stop();
        } else if (BluetoothDevice.ACTION_FOUND.equals(intent.getAction())) {
            try {
                add(intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE));
            } catch (SecurityException e) {
                stop();
                status.setText("付近のデバイスを許可");
            }
        }
    }

    void stop() {
        if (listening) context.unregisterReceiver(this);
        listening = false;
        if (scanning) {
            try {
                adapter.cancelDiscovery();
            } catch (SecurityException ignored) {
                // Permission may have been revoked during discovery.
            }
            scanning = false;
        }
    }
}
