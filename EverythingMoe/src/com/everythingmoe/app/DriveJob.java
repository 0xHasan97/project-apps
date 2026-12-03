package com.everythingmoe.app;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Periodic upload to the connected Google Drive account. */
public final class DriveJob extends JobService {

    @Override
    public boolean onStartJob(final JobParameters params) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                DriveSync.saveNow(getApplicationContext());
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
