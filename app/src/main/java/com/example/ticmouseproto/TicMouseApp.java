package com.example.ticmouseproto;

import android.app.Application;

/** The activity, service and tile run in the same process. */
public final class TicMouseApp extends Application {
    private HidSession session;

    HidSession session() {
        if (session == null) session = new HidSession(this);
        return session;
    }
}
