package com.everythingmoe.app;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * Watches the activities the app puts on screen and puts the lock back when it has been
 * left alone for long enough. It counts the started activities rather than trusting one
 * of them, so a permission dialog or a chooser does not count as leaving.
 */
final class LockGate implements Application.ActivityLifecycleCallbacks {

    private static boolean showing;

    private int started;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable relock = new Runnable() {
        @Override
        public void run() {
            if (started <= 0) {
                Security.setLocked(true);
            }
        }
    };

    @Override
    public void onActivityStarted(Activity activity) {
        started++;
        handler.removeCallbacks(relock);
        if (activity instanceof LockActivity) {
            showing = true;
            return;
        }
        if (Security.enabled(activity) && Security.locked()) {
            showLock(activity);
        }
    }

    @Override
    public void onActivityStopped(Activity activity) {
        started--;
        if (started > 0 || !Security.enabled(activity) || Security.locked()) {
            return;
        }
        int seconds = Security.delaySeconds(activity);
        if (seconds <= 0) {
            Security.setLocked(true);
        } else {
            handler.postDelayed(relock, seconds * 1000L);
        }
    }

    static void onLockGone() {
        showing = false;
    }

    private void showLock(Activity activity) {
        if (showing) {
            return;
        }
        showing = true;
        try {
            Intent intent = new Intent(activity, LockActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            activity.startActivity(intent);
        } catch (RuntimeException e) {
            showing = false;
        }
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle state) {
    }

    @Override
    public void onActivityResumed(Activity activity) {
        WarpVpn.resume(activity);
    }

    @Override
    public void onActivityPaused(Activity activity) {
    }

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle state) {
    }

    @Override
    public void onActivityDestroyed(Activity activity) {
        if (activity instanceof LockActivity) {
            showing = false;
        }
    }
}
