package com.example.ticmouseproto;

import org.junit.Test;
import static org.junit.Assert.*;

public class HidRegistrationTest {
    private final HidRegistration session = new HidRegistration();

    private int startWaiting() {
        assertTrue(session.start());
        int t = session.token();
        assertTrue(session.bind(t));
        assertTrue(session.proxyReady(t));
        return t;
    }

    @Test public void synchronousFalseStillAllowsSuccessCallback() {
        int t = startWaiting();
        assertTrue(HidRegistration.callbackTimeout(false) > 0);
        assertTrue(HidRegistration.callbackTimeout(true) > 0);
        assertTrue(session.registered(t));
        assertTrue(session.ready());
        assertFalse(session.registered(t));
        assertFalse(session.start());
    }

    @Test public void staleCallbacksCannotTakeOverNewRegistration() {
        int old = startWaiting();
        assertEquals(500, session.retry(old));
        int next = session.token();
        assertFalse(session.registered(old));
        assertFalse(session.bind(old));
        assertFalse(session.proxyReady(old));
        assertTrue(session.bind(next));
        assertFalse(session.bind(next));
        assertTrue(session.proxyReady(next));
        assertTrue(session.registered(next));
        assertFalse(session.current(old));
        assertEquals(-1, session.retry(old));
        assertTrue(session.ready());
    }

    @Test public void stopDuringBackoffCancelsRetriesAndAllowsRestart() {
        int old = startWaiting();
        session.retry(old);
        int pending = session.token();
        session.stop();
        assertFalse(session.bind(pending));
        assertFalse(session.active());
        int t = startWaiting();
        assertFalse(session.current(old));
        assertTrue(session.registered(t));
    }

    @Test public void acceptedThenLostDoesNotCreateInfiniteRetryLoop() {
        int t = startWaiting();
        for (long delay : new long[]{500, 1000, 2000, 4000, 8000}) {
            assertTrue(session.registered(t));
            assertEquals(delay, session.retry(t));
            t = session.token();
            assertTrue(session.bind(t));
            assertTrue(session.proxyReady(t));
        }
        assertEquals(-1, session.retry(t));
    }

    @Test public void onlyStableCurrentRegistrationResetsBudget() {
        int old = startWaiting();
        session.retry(old);
        int t = session.token();
        session.bind(t);
        session.proxyReady(t);
        session.registered(t);
        session.stable(old);
        assertEquals(2, session.attempt());
        session.stable(t);
        assertEquals(1, session.attempt());
    }
}
