package com.docuvault.lock;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.WindowManager;
import androidx.biometric.BiometricManager;

/**
 * Optional lock using the phone's own fingerprint, face, PIN or pattern. DocuVault asks
 * again after it has been in the background for a minute, so that a quick visit to the
 * camera, file picker or share sheet does not interrupt the user.
 */
public final class AppLock {
    public static final int AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_WEAK
            | BiometricManager.Authenticators.DEVICE_CREDENTIAL;
    private static final long GRACE_MILLIS = 60_000;
    private static int startedActivities;
    private static long backgroundedAt;
    private static boolean unlocked;

    private AppLock() { }

    public static boolean isEnabled(Context context) {
        return context.getSharedPreferences("app_lock", Context.MODE_PRIVATE).getBoolean("enabled", false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences("app_lock", Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply();
    }

    /** False when the phone has no screen lock to check against. */
    public static boolean isAvailable(Context context) {
        return BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS;
    }

    public static void markUnlocked() { unlocked = true; backgroundedAt = 0; }

    /** Hides the app's contents from screenshots and the recent apps list while locking is on. */
    public static void applyPrivacy(Activity activity) {
        if (isEnabled(activity)) activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    public static void install(Application application) {
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(Activity activity) {
                if (startedActivities++ == 0 && backgroundedAt > 0
                        && SystemClock.elapsedRealtime() - backgroundedAt > GRACE_MILLIS) unlocked = false;
                if (!unlocked && isEnabled(activity) && !(activity instanceof LockActivity))
                    activity.startActivity(new Intent(activity, LockActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP));
            }

            @Override public void onActivityStopped(Activity activity) {
                if (--startedActivities == 0 && !activity.isChangingConfigurations())
                    backgroundedAt = SystemClock.elapsedRealtime();
            }

            @Override public void onActivityResumed(Activity activity) { applyPrivacy(activity); }
            @Override public void onActivityCreated(Activity activity, Bundle state) { applyPrivacy(activity); }
            @Override public void onActivityPaused(Activity activity) { }
            @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
            @Override public void onActivityDestroyed(Activity activity) { }
        });
    }
}
