package com.heartfloat.broadcast;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

public final class HeartBroadcastWatchdogJob extends JobService {
    private static final int JOB_ID = 4217;
    private static final long INTERVAL_MILLIS = 15 * 60 * 1000L;

    static void schedule(Context context) {
        JobScheduler scheduler =
            (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) {
            return;
        }
        JobInfo job = new JobInfo.Builder(
            JOB_ID,
            new ComponentName(context, HeartBroadcastWatchdogJob.class)
        )
            .setPeriodic(INTERVAL_MILLIS)
            .setPersisted(true)
            .build();
        scheduler.schedule(job);
    }

    static void cancel(Context context) {
        JobScheduler scheduler =
            (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler != null) {
            scheduler.cancel(JOB_ID);
        }
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        if (RunPreference.shouldAutoResume(this)) {
            try {
                startForegroundService(
                    new Intent(this, HeartRateBroadcastService.class)
                        .setAction(HeartRateBroadcastService.ACTION_START)
                );
            } catch (RuntimeException ignored) {
                return false;
            }
        }
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return RunPreference.shouldAutoResume(this);
    }
}
