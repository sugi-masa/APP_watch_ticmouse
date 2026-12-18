package com.example.ticmouseproto;

import android.bluetooth.BluetoothProfile;
import java.util.function.BooleanSupplier;

/** Poll the selected PC's HID profile while Windows finishes setting up its drivers. */
final class HidConnectionAttempt {
    enum Result { CONNECTED, WAITING, TIMED_OUT }

    private final long deadline;
    private long nextRequest;
    private int requests;

    HidConnectionAttempt(long now) {
        deadline = now + 15000;
    }

    Result poll(int state, long now, BooleanSupplier requestConnection) {
        if (state == BluetoothProfile.STATE_CONNECTED) return Result.CONNECTED;
        // The Enduro took 22.3 s to finish a real Windows connection. Allow
        // that handshake to finish without extending a rejected request.
        long limit = state == BluetoothProfile.STATE_CONNECTING ? deadline + 15000 : deadline;
        if (now >= limit) return Result.TIMED_OUT;
        // connect() reports request acceptance only. Windows can initiate the connection too.
        if (state == BluetoothProfile.STATE_DISCONNECTED && now >= nextRequest && requests < 2) {
            requests++;
            nextRequest = now + (requestConnection.getAsBoolean() ? 6000 : 2500);
        }
        return Result.WAITING;
    }
}
