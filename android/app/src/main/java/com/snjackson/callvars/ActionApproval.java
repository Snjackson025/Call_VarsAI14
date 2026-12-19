package com.snjackson.callvars;

import android.app.Activity;
import android.app.AlertDialog;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * One-tap Permission Gate / Approval Card for external & sensitive agent actions.
 * Instead of refusing ("I can't do that"), CallVars pops an Allow / Allow for this session / Deny
 * card right on screen and executes immediately once the user approves.
 */
final class ActionApproval {
    enum Decision { ALLOW, ALLOW_SESSION, DENY }

    interface PromptHandler {
        Decision prompt(String category, String title, String summary, String details);
    }

    private final Map<String, Boolean> sessionAllowed = new ConcurrentHashMap<>();
    private final PromptHandler handler;

    ActionApproval(Activity activity) {
        this((category, title, summary, details) -> showAndroidDialog(activity, title, summary, details));
    }

    ActionApproval(PromptHandler handler) {
        this.handler = handler;
    }

    boolean isSessionAllowed(String category) {
        return Boolean.TRUE.equals(sessionAllowed.get(norm(category)));
    }

    void resetSession() {
        sessionAllowed.clear();
    }

    /**
     * Synchronous from any worker thread: returns true if already session-approved or if the user
     * taps Allow / Allow for this session; returns false if denied or timed out.
     */
    boolean request(String category, String title, String summary, String details) {
        String key = norm(category);
        if (Boolean.TRUE.equals(sessionAllowed.get(key))) return true;
        Decision d = handler.prompt(key, title, summary, details);
        if (d == Decision.ALLOW_SESSION) {
            sessionAllowed.put(key, Boolean.TRUE);
            return true;
        }
        return d == Decision.ALLOW;
    }

    private static String norm(String category) {
        return category == null ? "general" : category.trim().toLowerCase(Locale.ROOT);
    }

    private static Decision showAndroidDialog(Activity a, String title, String summary, String details) {
        if (a == null || a.isFinishing()) return Decision.DENY;
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Decision> out = new AtomicReference<>(Decision.DENY);
        StringBuilder msg = new StringBuilder();
        if (summary != null && !summary.trim().isEmpty()) msg.append(summary.trim());
        if (details != null && !details.trim().isEmpty()) {
            if (msg.length() > 0) msg.append("\n\n");
            msg.append(details.trim());
        }
        a.runOnUiThread(() -> {
            try {
                new AlertDialog.Builder(a)
                        .setTitle("\uD83D\uDD10 Permission Request: " + (title == null ? "Confirm Action" : title))
                        .setMessage(msg.toString())
                        .setCancelable(false)
                        .setPositiveButton("\u2705 Allow", (d, w) -> {
                            out.set(Decision.ALLOW);
                            latch.countDown();
                        })
                        .setNeutralButton("\uD83D\uDD13 Allow for this session", (d, w) -> {
                            out.set(Decision.ALLOW_SESSION);
                            latch.countDown();
                        })
                        .setNegativeButton("\u2716 Deny", (d, w) -> {
                            out.set(Decision.DENY);
                            latch.countDown();
                        })
                        .show();
            } catch (Exception e) {
                latch.countDown();
            }
        });
        try {
            latch.await(120, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return out.get();
    }
}
