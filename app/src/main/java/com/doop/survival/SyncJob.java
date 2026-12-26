package com.doop.survival;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;

/** 정해진 간격으로 저장소의 최신 내용을 받아와 위젯을 다시 그린다. */
public class SyncJob extends JobService {
    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context app = getApplicationContext();
        new Thread(() -> {
            try {
                Content.sync(app);
                CardWidget.refresh(app);
            } catch (Exception ignored) {
            }
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
