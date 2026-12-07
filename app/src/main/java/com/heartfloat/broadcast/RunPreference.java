package com.heartfloat.broadcast;

import android.content.Context;
import android.content.SharedPreferences;

final class RunPreference {
    private static final String PREFERENCES = "heart_broadcast";
    private static final String DESIRED_RUNNING = "desired_running";
    private static final String WAITING_FOR_MANUAL_OPEN = "waiting_for_manual_open";

    private RunPreference() {
    }

    static boolean isDesiredRunning(Context context) {
        return preferences(context).getBoolean(DESIRED_RUNNING, false);
    }

    static void setDesiredRunning(Context context, boolean running) {
        preferences(context).edit()
            .putBoolean(DESIRED_RUNNING, running)
            .putBoolean(WAITING_FOR_MANUAL_OPEN, false)
            .apply();
    }

    static boolean shouldAutoResume(Context context) {
        SharedPreferences preferences = preferences(context);
        return preferences.getBoolean(DESIRED_RUNNING, false)
            && !preferences.getBoolean(WAITING_FOR_MANUAL_OPEN, false);
    }

    static void waitForManualOpen(Context context) {
        preferences(context).edit()
            .putBoolean(DESIRED_RUNNING, true)
            .putBoolean(WAITING_FOR_MANUAL_OPEN, true)
            .apply();
    }

    static void markOpenedByUser(Context context) {
        preferences(context).edit().putBoolean(WAITING_FOR_MANUAL_OPEN, false).apply();
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(
            PREFERENCES,
            Context.MODE_PRIVATE
        );
    }
}
