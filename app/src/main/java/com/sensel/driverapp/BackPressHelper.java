package com.sensel.driverapp;

import android.app.Activity;
import android.os.Build;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Registers Android 13+ (API 33+) OnBackInvokedCallback on plain {@link Activity} subclasses
 * so Android 16 predictive back / swipe-back gestures still execute custom back logic.
 */
public final class BackPressHelper {

    private BackPressHelper() {
    }

    /**
     * Registers a back-invoked callback on API 33+ and returns the token for later unregistration.
     */
    @Nullable
    public static Object register(@Nullable Activity activity, @NonNull Runnable onBack) {
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return null;
        }
        OnBackInvokedCallback callback = onBack::run;
        activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
        return callback;
    }

    /**
     * Unregisters a previously registered back-invoked callback token on API 33+.
     */
    public static void unregister(@Nullable Activity activity, @Nullable Object token) {
        if (activity == null || token == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }
        if (token instanceof OnBackInvokedCallback) {
            activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                    (OnBackInvokedCallback) token);
        }
    }
}
