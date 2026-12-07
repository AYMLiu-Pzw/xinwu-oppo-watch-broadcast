package com.heartfloat.broadcast;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class BootRestartReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
            && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        if (!RunPreference.shouldAutoResume(context)) {
            return;
        }
        try {
            context.startForegroundService(
                new Intent(context, HeartRateBroadcastService.class)
                    .setAction(HeartRateBroadcastService.ACTION_START)
            );
        } catch (RuntimeException ignored) {
            // The next foreground launch or watchdog run can try again.
        }
    }
}
