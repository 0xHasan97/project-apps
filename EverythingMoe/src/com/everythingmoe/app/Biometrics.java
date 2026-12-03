package com.everythingmoe.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.fingerprint.FingerprintManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;

/**
 * The phone's own fingerprint sheet, and the check that it is there to show at all.
 * Nothing about the fingerprint is stored - the system says yes or no, and the app only
 * hears the answer. A phone without an enrolled fingerprint never offers it.
 */
final class Biometrics {

    private Biometrics() {
    }

    static boolean supported(Context context) {
        // Checked without asking the biometric service: the question is cheap, but the
        // service call is not, and the prompt itself only opens when this is true.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return false;
        }
        try {
            PackageManager pm = context.getPackageManager();
            if (!pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) {
                return false;
            }
            KeyguardManager keyguard = (KeyguardManager) context.getSystemService(
                    Context.KEYGUARD_SERVICE);
            if (keyguard == null || !keyguard.isDeviceSecure()) {
                return false;
            }
            FingerprintManager manager = (FingerprintManager) context.getSystemService(
                    Context.FINGERPRINT_SERVICE);
            return manager != null && manager.isHardwareDetected()
                    && manager.hasEnrolledFingerprints();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** A fingerprint is only part of the lock while the lock itself is on. */
    static boolean inUse(Context context) {
        return Security.usesFingerprint(context);
    }

    static String reason(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return "This Android version has no fingerprint sheet for apps "
                    + "(it arrived in Android 9).";
        }
        if (!context.getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_FINGERPRINT)) {
            return "This phone has no fingerprint reader.";
        }
        KeyguardManager keyguard = (KeyguardManager)
                context.getSystemService(Context.KEYGUARD_SERVICE);
        if (keyguard == null || !keyguard.isDeviceSecure()) {
            return "Set a screen lock on the phone first, and add a fingerprint in "
                    + "the system settings.";
        }
        return "No fingerprint is enrolled on this phone.";
    }

    static void prompt(Activity activity, String title, String subtitle, final Runnable ok,
            final Runnable failed) {
        if (!supported(activity)) {
            new Handler(Looper.getMainLooper()).post(failed);
            return;
        }
        final Handler handler = new Handler(Looper.getMainLooper());
        BiometricPrompt.Builder builder = new BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG
                            | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setDeviceCredentialAllowed(true);
        } else {
            builder.setNegativeButton("Use another way", activity.getMainExecutor(),
                    (dialog, which) -> handler.post(failed));
        }
        BiometricPrompt prompt = builder.build();
        BiometricPrompt.AuthenticationCallback callback =
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(
                            BiometricPrompt.AuthenticationResult result) {
                        handler.post(ok);
                    }

                    @Override
                    public void onAuthenticationError(int code, CharSequence text) {
                        handler.post(failed);
                    }
                };
        try {
            prompt.authenticate(new CancellationSignal(), activity.getMainExecutor(), callback);
        } catch (RuntimeException e) {
            handler.post(failed);
        }
    }
}
