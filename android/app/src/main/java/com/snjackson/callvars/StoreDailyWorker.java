package com.snjackson.callvars;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

/** 4.0: WorkManager job for the store agent's daily cycle; runs the 9 steps, posts the report, books tomorrow's run. */
public final class StoreDailyWorker extends Worker {
    public StoreDailyWorker(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    @NonNull @Override public Result doWork() {
        Context c = getApplicationContext();
        try {
            StoreCycle.Report r = StoreCycle.run(c, null);
            StorePolicy.notify(c, 8001, "Daily store report" + (r.practice ? " (practice)" : ""),
                    r.headline + (r.approvals > 0 ? "\n" + r.approvals + " approval(s) waiting for you." : ""), "report");
        } catch (Exception e) {
            StorePolicy.log(c, StoreAgent.activeId(c), "cycle", "daily cycle", "", false, String.valueOf(e.getMessage()));
        } finally {
            StoreCycle.schedule(c);
        }
        return Result.success();
    }
}
