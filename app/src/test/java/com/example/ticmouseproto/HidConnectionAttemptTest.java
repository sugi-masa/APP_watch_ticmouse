package com.example.ticmouseproto;

import org.junit.Test;
import static android.bluetooth.BluetoothProfile.*;
import static com.example.ticmouseproto.HidConnectionAttempt.Result.*;
import static org.junit.Assert.*;

public class HidConnectionAttemptTest {
    private final HidConnectionAttempt attempt = new HidConnectionAttempt(0);
    private int requests;

    @Test public void slowWindowsHandshakeFinishesWithoutAnotherRequest() {
        assertEquals(WAITING, attempt.poll(STATE_CONNECTING, 15000, this::reject));
        assertEquals(WAITING, attempt.poll(STATE_CONNECTING, 22200, this::reject));
        assertEquals(CONNECTED, attempt.poll(STATE_CONNECTED, 22306, this::reject));
        assertEquals(0, requests);
    }

    @Test public void stuckWindowsHandshakeIsBounded() {
        assertEquals(TIMED_OUT, attempt.poll(STATE_CONNECTING, 30000, this::reject));
    }

    @Test public void connectingOrConnectedNeedsNoNewRequest() {
        assertEquals(WAITING, attempt.poll(STATE_CONNECTING, 0, this::reject));
        assertEquals(CONNECTED, attempt.poll(STATE_CONNECTED, 15000, this::reject));
        assertEquals(0, requests);
    }

    @Test public void rejectedRequestCanStillBeFollowedByInboundConnection() {
        assertEquals(WAITING, attempt.poll(STATE_DISCONNECTED, 0, this::reject));
        assertEquals(CONNECTED, attempt.poll(STATE_CONNECTED, 600, this::reject));
        assertEquals(1, requests);
    }

    @Test public void connectionAttemptsAreLimitedAndTimeout() {
        for (int ms = 0; ms < 15000; ms += 100) {
            assertEquals(WAITING, attempt.poll(STATE_DISCONNECTED, ms, this::reject));
            assertEquals(ms < 2500 ? 1 : 2, requests);
        }
        assertEquals(TIMED_OUT, attempt.poll(STATE_DISCONNECTED, 15000, this::reject));
        assertEquals(2, requests);
    }

    @Test public void acceptedDoesNotMeanConnected() {
        assertEquals(WAITING, attempt.poll(STATE_DISCONNECTED, 0, () -> true));
        assertEquals(WAITING, attempt.poll(STATE_DISCONNECTED, 5900, this::reject));
        assertEquals(0, requests);
        assertEquals(WAITING, attempt.poll(STATE_DISCONNECTED, 6000, this::reject));
        assertEquals(1, requests);
    }

    private boolean reject() { requests++; return false; }
}
