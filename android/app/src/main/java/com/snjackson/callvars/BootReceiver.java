package com.snjackson.callvars;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * After a reboot, brings Always listening back only if the user turned it on. Android 11+ won't let a service started
 * from boot use the microphone (and Android 14+ refuses to start it at all), so there we post "Tap to resume
 * listening" instead; one tap opens the app and resumes.
 */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        try { DailyReport.arm(c); } catch (Exception ignored) { }   // v4.9.32: re-arm the Daily Report alarm after reboot/update
        if (!ListenService.enabled(c) || !ListenService.micAllowed(c)) return;
        if (Build.VERSION.SDK_INT >= 30) { ListenService.postResume(c); return; }
        ListenService.start(c);
    }
}
