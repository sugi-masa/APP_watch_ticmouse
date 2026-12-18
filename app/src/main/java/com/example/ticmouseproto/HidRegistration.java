package com.example.ticmouseproto;

/** Main-thread state machine. A proxy, its callback and all its timers share one token. */
final class HidRegistration {
    enum Phase { IDLE, STARTING, BINDING, WAITING, READY, BACKOFF }
    private static final long[] DELAYS = {500, 1000, 2000, 4000, 8000};
    static final long PROXY_TIMEOUT = 7000;
    static final long STABLE_TIME = 30000;
    private int generation;
    private int failures;
    private Phase phase = Phase.IDLE;

    int token() { return generation; }
    Phase phase() { return phase; }
    boolean ready() { return phase == Phase.READY; }
    boolean active() { return phase != Phase.IDLE; }
    boolean current(int token) { return token == generation && active(); }
    int attempt() { return failures + 1; }

    boolean start() {
        if (active()) return false;
        generation++;
        failures = 0;
        phase = Phase.STARTING;
        return true;
    }

    boolean bind(int token) {
        if (!current(token) || (phase != Phase.STARTING && phase != Phase.BACKOFF)) return false;
        phase = Phase.BINDING;
        return true;
    }

    boolean proxyReady(int token) {
        if (!current(token) || phase != Phase.BINDING) return false;
        phase = Phase.WAITING;
        return true;
    }

    static long callbackTimeout(boolean accepted) {
        // A false return has been followed by registered=true on TicWatch.
        return accepted ? 7000 : 2500;
    }

    boolean registered(int token) {
        if (!current(token) || phase != Phase.WAITING) return false;
        phase = Phase.READY;
        return true;
    }

    void stable(int token) {
        if (current(token) && ready()) failures = 0;
    }

    // Invalidate callbacks BEFORE closing the proxy. Repeated short-lived
    // registrations consume the same budget as synchronous rejections.
    long retry(int token) {
        if (!current(token) || phase == Phase.BACKOFF || failures >= DELAYS.length) return -1;
        generation++;
        phase = Phase.BACKOFF;
        return DELAYS[failures++];
    }

    void stop() {
        generation++;
        phase = Phase.IDLE;
    }
}
