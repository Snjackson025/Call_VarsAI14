package com.snjackson.callvars;

import android.app.Application;

/** 4.4.3: runs first in every process start (activity, service, boot receiver, WorkManager): moves secrets to encrypted storage. */
public final class CallVarsApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        try { Secrets.init(this); } catch (Throwable t) { Secrets.app = getApplicationContext(); }
        try { KeyGuard.auditAndRepair(this); } catch (Throwable ignored) { }
    }
}
