package com.example.ticmouseproto;

import android.Manifest;
import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppQosSettings;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * One main-thread HID session per process. The foreground service owns the
 * registration lifetime. Activities (including tile launches) only attach UI.
 */
class HidSession {
    static final String TAG = "TicMouseHID";
    interface Ui {
        void refresh();
        void requestBluetooth();
        void showBluetoothSettings();
    }

    static HidSession get(Context context) {
        return ((TicMouseApp) context.getApplicationContext()).session();
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final BluetoothAdapter adapter;
    private final HidRegistration cycle = new HidRegistration();
    private final Handler timers = new Handler(Looper.getMainLooper());
    private final Handler links = new Handler(Looper.getMainLooper());
    private Ui ui;
    private HidKeepAliveService service;
    private BluetoothHidDevice hidDevice;
    private BluetoothDevice hidHost;
    private boolean hidBootProtocol;
    private byte hidKeyboardLeds;
    private String hidStatus = "HID未登録";
    private boolean permissionPending, pendingPairing, openedSettings, submitted;
    private BluetoothDevice pendingTarget;
    private HidConnectionAttempt connection;
    private long disconnectDeadline;
    private boolean disconnectRetried;

    HidSession(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("ticmouse", Context.MODE_PRIVATE);
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
    }

    void attach(Ui screen) {
        ui = screen;
        if (cycle.active() && !permitted()) stop("付近のデバイスを許可");
        if (cycle.active()) checkAccess(connectOp());
        if (cycle.ready()) {
            reconcile();
            if (openedSettings && cycle.ready() && !isHidBusy())
                hidStatus = hidHost == null ? "HID登録済み\nPCを選択できます"
                        : deviceName(hidHost) + "\nHID接続済み";
            openedSettings = false;
            if (pendingPairing) openPairingSettings();
        }
        refreshHidState();
    }

    void detach(Ui screen) { if (ui == screen) ui = null; }
    boolean hasHidHost() { return hidHost != null && !isHidBusy(); }
    BluetoothDevice hidHostDevice() { return hidHost; }
    boolean active() { return cycle.active(); }
    boolean ready() { return cycle.ready(); }
    boolean disconnecting() { return disconnectDeadline != 0; }
    boolean isHidBusy() {
        return permissionPending || (active() && !ready()) || connection != null || disconnectDeadline != 0;
    }
    String getHidStatus() { return hidStatus; }
    private void refreshHidState() { if (ui != null) ui.refresh(); }
    private void status(String value) { hidStatus = value; refreshHidState(); }
    private boolean permitted() {
        return Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    void onHidButton() {
        if (disconnecting()) return;
        if (hasHidHost()) disconnectCurrent();
        else if (active()) stop("HIDを停止しました");
        else begin();
    }

    private void begin() {
        if (active() || permissionPending) return;
        if (!permitted()) {
            if (ui == null) return;
            permissionPending = true;
            status("付近のデバイスを許可");
            ui.requestBluetooth();
            return;
        }
        if (!checkAccess(connectOp())) return;
        if (adapter == null || !adapter.isEnabled()) {
            stop(adapter == null ? "Bluetooth非対応" : "Bluetoothをオンに");
            return;
        }
        if (!cycle.start()) return;
        int token = cycle.token();
        status("HIDサービス起動中…");
        try {
            HidKeepAliveService.start(context, token);
            timers.postDelayed(() -> {
                if (cycle.current(token) && cycle.phase() == HidRegistration.Phase.STARTING)
                    stop("サービス起動待ち終了");
            }, 8000);
        } catch (RuntimeException e) {
            Log.e(TAG, "foreground start failed", e);
            stop("サービスを起動できません");
        }
    }

    void onBluetoothPermissionResult(boolean granted) {
        if (!permissionPending) return;
        permissionPending = false;
        if (granted) begin();
        else stop("付近のデバイスを許可");
    }

    boolean starting(int token) {
        return cycle.current(token) && cycle.phase() == HidRegistration.Phase.STARTING;
    }

    void foreground(HidKeepAliveService owner, int token) {
        if (!starting(token)) return;
        service = owner;
        bind(token);
    }

    void serviceDestroyed(HidKeepAliveService owner) {
        if (service != owner) return;
        service = null;
        stop("サービスが終了しました");
    }

    void stop(String message) {
        Log.i(TAG, "stop phase=" + cycle.phase() + " reason=" + message);
        cycle.stop();
        timers.removeCallbacksAndMessages(null);
        permissionPending = pendingPairing = openedSettings = false;
        cancelSwitch();
        // Some stacks return false even while a registration is pending.
        releaseProxy(submitted);
        setHost(null);
        if (service != null) {
            HidKeepAliveService owner = service;
            service = null;
            owner.stopSelf();
        }
        status(message);
    }

    private void bind(int token) {
        if (!cycle.bind(token)) return;
        timers.removeCallbacksAndMessages(null);
        if (!permitted() || !adapter.isEnabled()) {
            stop(permitted() ? "Bluetoothをオンに" : "付近のデバイスを許可");
            return;
        }
        status("HID登録中 (" + cycle.attempt() + ")");
        try {
            boolean requested = adapter.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    if (profile != BluetoothProfile.HID_DEVICE) return;
                    if (!cycle.proxyReady(token)) {
                        if (proxy != hidDevice) close(proxy);
                        return;
                    }
                    hidDevice = (BluetoothHidDevice) proxy;
                    register(token);
                }

                @Override public void onServiceDisconnected(int profile) {
                    if (profile == BluetoothProfile.HID_DEVICE && cycle.current(token))
                        retry(token, "プロキシ切断", false);
                }
            }, BluetoothProfile.HID_DEVICE);
            if (!requested) retry(token, "プロキシ取得失敗", false);
            else if (cycle.current(token) && cycle.phase() == HidRegistration.Phase.BINDING)
                timers.postDelayed(() -> retry(token, "プロキシ応答なし", false), HidRegistration.PROXY_TIMEOUT);
        } catch (SecurityException e) {
            onHidPermissionRevoked();
        } catch (RuntimeException e) {
            Log.e(TAG, "getProfileProxy failed", e);
            retry(token, "プロキシ例外", false);
        }
    }

    private void close(BluetoothProfile proxy) {
        try { adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy); }
        catch (RuntimeException e) { Log.w(TAG, "closeProfileProxy", e); }
    }

    private void releaseProxy(boolean unregister) {
        BluetoothHidDevice previous = hidDevice;
        hidDevice = null;
        submitted = false;
        if (previous == null) return;
        try {
            if (unregister && permitted()) Log.i(TAG, "unregisterApp accepted=" + previous.unregisterApp());
        } catch (SecurityException e) {
            Log.w(TAG, "permission revoked during unregister");
        } catch (RuntimeException e) {
            Log.w(TAG, "unregisterApp failed", e);
        } finally {
            close(previous);
        }
    }

    private void retry(int token, String reason, boolean cleanup) {
        if (!cycle.current(token)) return;
        Log.w(TAG, "retry token=" + token + " phase=" + cycle.phase() + " cause=" + reason);
        timers.removeCallbacksAndMessages(null);
        long delay = cycle.retry(token);
        if (delay < 0 || !permitted() || !adapter.isEnabled()) {
            stop(!permitted() ? "付近のデバイスを許可" : !adapter.isEnabled() ?
                    "Bluetoothをオンに" : "HID登録失敗\n" + reason);
            return;
        }
        int next = cycle.token();
        releaseProxy(cleanup);
        setHost(null);
        links.removeCallbacksAndMessages(null);
        connection = null;
        disconnectDeadline = 0;
        status(reason + "\n再試行 " + (cycle.attempt() - 1));
        timers.postDelayed(() -> bind(next), delay);
    }

    private int connectOp() {
        if (Build.VERSION.SDK_INT < 31) return AppOpsManager.MODE_DEFAULT;
        try {
            String op = AppOpsManager.permissionToOp(Manifest.permission.BLUETOOTH_CONNECT);
            if (op != null) return context.getSystemService(AppOpsManager.class)
                    .unsafeCheckOpNoThrow(op, Process.myUid(), context.getPackageName());
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot read own app-op", e);
        }
        return AppOpsManager.MODE_DEFAULT;
    }

    private boolean checkAccess(int op) {
        if (op != AppOpsManager.MODE_IGNORED && op != AppOpsManager.MODE_ERRORED) return true;
        Log.w(TAG, "BLUETOOTH_CONNECT blocked op=" + op);
        stop("Bluetooth制限中\n権限を確認");
        return false;
    }

    private void register(int token) {
        timers.removeCallbacksAndMessages(null);
        if (!permitted()) { onHidPermissionRevoked(); return; }
        int op = connectOp();
        ActivityManager.RunningAppProcessInfo process = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(process);
        // Try the 0.9.11 QoS settings first, then the known-working 0.9.5 defaults.
        boolean qos = cycle.attempt() == 1;
        Log.i(TAG, "register token=" + token + " attempt=" + cycle.attempt() + " op=" + op
                + " importance=" + process.importance + " uid=" + Process.myUid() + " qos=" + qos);
        if (!checkAccess(op)) return;
        try {
            BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                    "TicMouse Presenter", "Bluetooth HID Keyboard and Mouse", "Sei",
                    BluetoothHidDevice.SUBCLASS1_COMBO, HidReports.DESCRIPTOR);
            BluetoothHidDeviceAppQosSettings out = qos ? new BluetoothHidDeviceAppQosSettings(
                    BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT, 800, 9, 0, 11250, 11250) : null;
            submitted = true;
            boolean accepted = hidDevice.registerApp(sdp, null, out, context.getMainExecutor(), callback(token));
            Log.i(TAG, "registerApp accepted=" + accepted + " token=" + token);
            timers.postDelayed(() -> {
                if (!cycle.current(token) || cycle.phase() != HidRegistration.Phase.WAITING) return;
                // Try one cleanup between rejected requests. Final stop also releases the proxy.
                retry(token, accepted ? "登録応答なし" : "登録要求拒否", accepted || cycle.attempt() == 2);
            }, HidRegistration.callbackTimeout(accepted));
        } catch (SecurityException e) {
            onHidPermissionRevoked();
        } catch (RuntimeException e) {
            Log.e(TAG, "registerApp error", e);
            retry(token, "登録例外", false);
        }
    }

    private BluetoothHidDevice.Callback callback(int token) {
        return new BluetoothHidDevice.Callback() {
            @Override public void onAppStatusChanged(BluetoothDevice device, boolean registered) {
                Log.i(TAG, "appStatus registered=" + registered + " token=" + token
                        + " current=" + cycle.current(token) + " plugged=" + (device != null));
                if (!cycle.current(token)) return;
                if (!registered) {
                    // Some stacks retain the UID until an explicit unregister.
                    // Invalidate the token before that call so it cannot schedule a second retry.
                    retry(token, "登録解除", true);
                    return;
                }
                if (!cycle.registered(token)) return;
                timers.removeCallbacksAndMessages(null);
                timers.postDelayed(() -> cycle.stable(token), HidRegistration.STABLE_TIME);
                hidStatus = "HID登録済み\nPC接続待ち";
                reconcile();
                if (!ready()) return;
                if (pendingPairing) openPairingSettings();
                else if (pendingTarget != null) switchToTarget();
                refreshHidState();
            }

            @Override public void onConnectionStateChanged(BluetoothDevice device, int state) {
                if (!cycle.current(token) || !ready() || device == null) return;
                Log.i(TAG, "connState=" + state + " token=" + token);
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    if (disconnectDeadline != 0 && device.equals(hidHost)) return;
                    setHost(device);
                    if (pendingTarget != null && !device.equals(pendingTarget)) switchToTarget();
                    else cancelSwitch();
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    if (hidHost != null && !device.equals(hidHost)) return;
                    setHost(null);
                    if (disconnectDeadline != 0) disconnected();
                    else if (connection == null) hidStatus = "HID登録済み\nPC未接続";
                } else if (state == BluetoothProfile.STATE_CONNECTING && hidHost == null) {
                    hidStatus = "HID接続中…";
                }
                refreshHidState();
            }

            @Override public void onSetProtocol(BluetoothDevice device, byte protocol) {
                if (!cycle.current(token) || !ready() || (hidHost != null && !hidHost.equals(device))) return;
                hidBootProtocol = protocol == BluetoothHidDevice.PROTOCOL_BOOT_MODE;
            }
            @Override public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) {

                if (!cycle.current(token) || !ready()) return;
                try {
                    if (type == BluetoothHidDevice.REPORT_TYPE_INPUT && id == HidReports.KEYBOARD_ID) {
                        hidDevice.replyReport(device, type, id, HidReports.key(0, 0));
                    } else if (type == BluetoothHidDevice.REPORT_TYPE_INPUT && id == HidReports.MOUSE_ID) {
                        hidDevice.replyReport(device, type, id, HidReports.mouse((byte) 0, (byte) 0, hidBootProtocol));
                    } else if (type == BluetoothHidDevice.REPORT_TYPE_OUTPUT && id == HidReports.KEYBOARD_ID) {
                        hidDevice.replyReport(device, type, id, new byte[]{hidKeyboardLeds});
                    } else {
                        hidDevice.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID);
                    }
                } catch (SecurityException e) {
                    onHidPermissionRevoked();
                }
            }
            @Override public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {

                if (!cycle.current(token) || !ready()) return;
                try {
                    if (type != BluetoothHidDevice.REPORT_TYPE_OUTPUT || id != HidReports.KEYBOARD_ID) {
                        hidDevice.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID);
                    } else if (data == null || data.length != 1) {
                        hidDevice.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_PARAM);
                    } else {
                        hidKeyboardLeds = data[0];
                        hidDevice.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS);
                    }
                } catch (SecurityException e) {
                    onHidPermissionRevoked();
                }
            }
        };
    }

    private void setHost(BluetoothDevice device) {
        if (device == null && hidHost == null) return;
        if (device == null || !device.equals(hidHost)) {
            hidBootProtocol = false;
            hidKeyboardLeds = 0;
        }
        hidHost = device;
        if (device != null) {
            String name = deviceName(device);
            hidStatus = name + "\nHID接続済み";
            prefs.edit().putString("last_pc_address", device.getAddress())
                    .putString("last_pc_name", name)
                    .putString("connected_pc_name", name).apply();
        } else {
            hidStatus = "HID登録済み\nPC未接続";
            prefs.edit().remove("connected_pc_name").apply();
        }
        try {
            androidx.wear.tiles.TileService.getUpdater(context).requestUpdate(TicMouseTileService.class);
        } catch (RuntimeException e) {
            Log.w(TAG, "tile update failed", e);
        }
    }

    private void reconcile() {
        try {
            List<BluetoothDevice> hosts = hidDevice.getConnectedDevices();
            BluetoothDevice actual = hosts.isEmpty() ? null : hosts.get(0);
            if (actual == null ? hidHost != null : !actual.equals(hidHost)) setHost(actual);
        } catch (SecurityException e) {
            onHidPermissionRevoked();
        }
    }

    static String deviceName(BluetoothDevice device) {
        try {
            String name = device.getName();
            if (name != null && !name.isEmpty()) return name;
        } catch (SecurityException ignored) {}
        return "PC";
    }

    List<BluetoothDevice> bondedPcs() {
        List<BluetoothDevice> pcs = new ArrayList<>();
        if (adapter == null || !permitted()) return pcs;
        try {
            for (BluetoothDevice pc : adapter.getBondedDevices()) {
                BluetoothClass type = pc.getBluetoothClass();
                if (type != null && type.getMajorDeviceClass() == BluetoothClass.Device.Major.COMPUTER)
                    pcs.add(pc);
            }
        } catch (SecurityException ignored) {
            return pcs;
        }
        String last = prefs.getString("last_pc_address", null);
        pcs.sort((a, b) -> Boolean.compare(b.getAddress().equals(last), a.getAddress().equals(last)));
        if (hidHost != null && !pcs.contains(hidHost)) pcs.add(0, hidHost);
        return pcs;
    }

    void openPairingSettings() {
        if (connection != null || disconnectDeadline != 0) return;
        pendingTarget = null;
        pendingPairing = true;
        if (!active()) begin();
        else if (ready() && ui != null) {
            pendingPairing = false;
            openedSettings = true;
            status("時計の設定で\nPCを選択");
            ui.showBluetoothSettings();
        }
    }

    void connectToPc(BluetoothDevice pc) {
        if (pc == null || isHidBusy()) return;
        pendingPairing = false;
        if (pc.equals(hidHost)) {
            disconnectCurrent();
            return;
        }
        pendingTarget = pc;
        if (!active()) begin();
        else if (ready()) switchToTarget();
    }

    private void switchToTarget() {
        if (pendingTarget.equals(hidHost)) {
            cancelSwitch();
            return;
        }
        if (hidHost != null) {
            disconnect();
            return;
        }
        connection = new HidConnectionAttempt(SystemClock.elapsedRealtime());
        pollConnection();
    }

    private void cancelSwitch() {
        links.removeCallbacksAndMessages(null);
        pendingTarget = null;
        connection = null;
        disconnectDeadline = 0;
    }

    void disconnectCurrent() {
        cancelSwitch();
        if (hidHost != null && ready()) disconnect();
    }

    private void disconnect() {
        links.removeCallbacksAndMessages(null);
        connection = null;
        try {
            disconnectRetried = false;
            disconnectDeadline = SystemClock.elapsedRealtime() + 10000;
            boolean sent = hidDevice.disconnect(hidHost);
            Log.i(TAG, "disconnect accepted=" + sent);
            status(pendingTarget == null ? "切断中…" : "PC切替中…");
            links.postDelayed(this::pollDisconnect, 500);
        } catch (SecurityException e) {
            onHidPermissionRevoked();
        }
    }

    private void pollDisconnect() {
        if (!ready() || disconnectDeadline == 0) return;
        try {
            int state = hidHost == null ? BluetoothProfile.STATE_DISCONNECTED : hidDevice.getConnectionState(hidHost);
            long remaining = disconnectDeadline - SystemClock.elapsedRealtime();
            if (state == BluetoothProfile.STATE_DISCONNECTED) {
                setHost(null);
                disconnected();
            } else if (remaining <= 0) {
                cancelSwitch();
                if (state != BluetoothProfile.STATE_CONNECTED) setHost(null);
                status("切断できません\n再試行してください");
            } else {
                // Enduro sometimes stays in DISCONNECTING until a second request.
                if (!disconnectRetried && remaining <= 5000) {
                    disconnectRetried = true;
                    Log.i(TAG, "disconnect retry state=" + state + " accepted=" + hidDevice.disconnect(hidHost));
                }
                links.postDelayed(this::pollDisconnect, 500);
            }
        } catch (SecurityException e) {
            onHidPermissionRevoked();
        }
    }

    private void disconnected() {
        links.removeCallbacksAndMessages(null);
        disconnectDeadline = 0;
        if (pendingTarget != null) switchToTarget();
        else status("HID登録済み\nPC未接続");
    }

    private void pollConnection() {
        if (!ready() || connection == null || pendingTarget == null) return;
        try {
            if (pendingTarget.getBondState() != BluetoothDevice.BOND_BONDED) {
                cancelSwitch();
                status("PCを再ペアリング");
                return;
            }
            int state = hidDevice.getConnectionState(pendingTarget);
            HidConnectionAttempt.Result result = connection.poll(state, SystemClock.elapsedRealtime(), () -> {
                boolean sent = hidDevice.connect(pendingTarget);
                Log.i(TAG, "connect accepted=" + sent);
                return sent;
            });
            if (result == HidConnectionAttempt.Result.CONNECTED) {
                setHost(pendingTarget);
                cancelSwitch();
                refreshHidState();
            } else if (result == HidConnectionAttempt.Result.TIMED_OUT) {
                cancelSwitch();
                status("ペアリング済み\nHID未接続");
            } else {
                status("HID接続を確認中…");
                links.postDelayed(this::pollConnection, 600);
            }
        } catch (SecurityException e) {
            onHidPermissionRevoked();
        }
    }

    private void onHidPermissionRevoked() {
        stop("Bluetooth権限を確認");
    }

    void sendHidMotion(int dx, int dy) {
        sendRelativeMouse(dx, dy, 0);
    }

    void sendScroll(int wheel) {
        if (!hidBootProtocol) sendRelativeMouse(0, 0, wheel);
    }

    private void sendRelativeMouse(int dx, int dy, int wheel) {
        while (hasHidHost() && (dx != 0 || dy != 0 || wheel != 0)) {
            int x = reportDelta(dx);
            int y = reportDelta(dy);
            int scroll = reportDelta(wheel);
            if (!sendMouseReport(0, x, y, scroll)) return;
            dx -= x;
            dy -= y;
            wheel -= scroll;
        }
    }

    private int reportDelta(int value) {
        return Math.max(-127, Math.min(127, value));
    }

    boolean sendMouseClick(boolean left) {
        if (!hasHidHost()) return false;
        return sendMouseReport(left ? 1 : 2, 0, 0, 0)
                && (sendMouseReport(0, 0, 0, 0) || sendMouseReport(0, 0, 0, 0));
    }

    private boolean sendMouseReport(int buttons, int x, int y, int wheel) {
        boolean sent = sendHidReport(HidReports.MOUSE_ID, HidReports.mouse(buttons, x, y, wheel, hidBootProtocol));
        if (!sent && hidHost != null) {
            hidStatus = "HID移動レポート送信失敗";
            refreshHidState();
        }
        return sent;
    }

    boolean sendPresentationKey(int modifiers, int usage) {
        if (!hasHidHost()) return false;
        boolean pressed = sendHidReport(HidReports.KEYBOARD_ID, HidReports.key(modifiers, usage));
        if (pressed) {
            byte[] release = HidReports.key(0, 0);
            if (sendHidReport(HidReports.KEYBOARD_ID, release)
                    || sendHidReport(HidReports.KEYBOARD_ID, release)) return true;
        }
        if (hidHost != null) {
            hidStatus = "キー送信に失敗しました";
            refreshHidState();
        }
        return false;
    }

    private boolean sendHidReport(byte id, byte[] report) {
        if (hidDevice == null || !ready() || !hasHidHost()) return false;
        try {
            return hidDevice.sendReport(hidHost, id, report);
        } catch (SecurityException ex) {
            onHidPermissionRevoked();
            return false;
        }
    }

}
