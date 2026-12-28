package de.xmpp.blabber.services;

import static org.junit.Assert.*;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,36},application=android.app.Application.class)
public class PushSyncJobTest {
    @Test public void anotherPushPreservesTheRunningJobsServiceBinding() {
        Context context=RuntimeEnvironment.getApplication();
        JobScheduler scheduler=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        scheduler.cancelAll();PushSyncJob.schedule(context,false);
        assertEquals(1,scheduler.getAllPendingJobs().size());
        JobInfo original=scheduler.getAllPendingJobs().get(0);
        org.robolectric.android.controller.ServiceController<PushSyncJob> controller=Robolectric.buildService(PushSyncJob.class).create();
        try {
            PushSyncJob job=controller.get();JobParameters parameters=Shadow.newInstanceOf(JobParameters.class);
            assertTrue(job.onStartJob(parameters));assertTrue(PushSyncJob.isRunning());
            PushSyncJob.schedule(context,true);
            assertSame("Replacing an active job cancels its bound call service",original,scheduler.getAllPendingJobs().get(0));
            assertTrue(job.onStopJob(parameters));assertFalse(PushSyncJob.isRunning());
            PushSyncJob.schedule(context,true);
            assertNotSame(original,scheduler.getAllPendingJobs().get(0));
        } finally {controller.destroy();}
    }
}
