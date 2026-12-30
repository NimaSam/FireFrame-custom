package com.fireframe.home;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Android defers this daily network task while the TV sleeps. */
public final class IranGuideJob extends JobService {
    private volatile boolean stopped;
    @Override public boolean onStartJob(JobParameters params) {
        stopped = false;
        new Thread(() -> {
            boolean ok = IranGuide.refresh(getApplicationContext());
            if (!stopped) jobFinished(params, !ok);
        }, "Daily Iran guide job").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) { stopped = true; return true; }
}
