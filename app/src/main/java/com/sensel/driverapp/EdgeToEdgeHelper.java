package com.sensel.driverapp;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * Centralized Edge-to-Edge inset handler for Android 15+ (API 35+).
 * Leaves Android 7-14 (API 24-34) completely unchanged while ensuring that on
 * Android 15/16 (where Edge-to-Edge is mandatory for targetSdkVersion 36):
 * 1. Screen content starts cleanly below the ActionBar/Toolbar and status bar.
 * 2. Bottom UI clears the 3-button / gesture navigation bar and soft keyboard.
 * 3. Status bar and navigation bar icons keep proper visual contrast.
 */
public final class EdgeToEdgeHelper {

    private static final int DEFAULT_STATUS_BAR_DARK = 0xFF194DD2;

    private EdgeToEdgeHelper() {
    }

    /**
     * Registers process-wide activity lifecycle hooks to apply safe system-bar insets.
     */
    public static void install(@NonNull Application application) {
        if (Build.VERSION.SDK_INT < 35) {
            return;
        }
        application.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            }

            @Override
            public void onActivityPostCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
                apply(activity);
            }

            @Override
            public void onActivityStarted(@NonNull Activity activity) {
                apply(activity);
            }

            @Override
            public void onActivityResumed(@NonNull Activity activity) {
            }

            @Override
            public void onActivityPaused(@NonNull Activity activity) {
            }

            @Override
            public void onActivityStopped(@NonNull Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(@NonNull Activity activity) {
            }
        });
    }

    /**
     * Applies edge-to-edge safe padding and status bar styling to an Activity once.
     */
    public static void apply(@Nullable Activity activity) {
        if (activity == null || Build.VERSION.SDK_INT < 35) {
            return;
        }
        Window window = activity.getWindow();
        if (window == null) {
            return;
        }
        View decorView = window.getDecorView();
        if (Boolean.TRUE.equals(decorView.getTag(R.id.tag_edge_to_edge_applied))) {
            return;
        }
        View contentView = activity.findViewById(android.R.id.content);
        if (contentView == null) {
            return;
        }
        decorView.setTag(R.id.tag_edge_to_edge_applied, Boolean.TRUE);

        final View actionBarContainer = activity.findViewById(androidx.appcompat.R.id.action_bar_container);
        final View actionBarRoot = activity.findViewById(androidx.appcompat.R.id.action_bar_root);
        final boolean hasDarkHeader = actionBarContainer != null || activity instanceof Driver_Incentives;
        final boolean isDarkMaterialTheme = activity instanceof JourneyPlanner
                || activity instanceof ParkingSpotSelect
                || activity instanceof ActivityRoutePlayback;

        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(window, decorView);
        controller.setAppearanceLightStatusBars(!hasDarkHeader && !isDarkMaterialTheme);
        controller.setAppearanceLightNavigationBars(!isDarkMaterialTheme);

        final int statusBarColor = hasDarkHeader
                ? resolveThemeColor(activity, androidx.appcompat.R.attr.colorPrimaryDark, DEFAULT_STATUS_BAR_DARK)
                : Color.TRANSPARENT;

        final int baseLeft = contentView.getPaddingLeft();
        final int baseTop = contentView.getPaddingTop();
        final int baseRight = contentView.getPaddingRight();
        final int baseBottom = contentView.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(contentView, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());

            v.setPadding(
                    baseLeft + bars.left,
                    baseTop + bars.top,
                    baseRight + bars.right,
                    baseBottom + Math.max(bars.bottom, ime.bottom)
            );

            if (hasDarkHeader) {
                updateStatusBarBackdrop(decorView, actionBarContainer, actionBarRoot, statusBarColor);
            }
            return windowInsets;
        });

        if (hasDarkHeader) {
            View observed = actionBarContainer != null ? actionBarContainer : actionBarRoot;
            if (observed != null) {
                observed.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        updateStatusBarBackdrop(decorView, actionBarContainer, actionBarRoot, statusBarColor));
            }
            decorView.post(() -> updateStatusBarBackdrop(decorView, actionBarContainer, actionBarRoot, statusBarColor));
        }
        ViewCompat.requestApplyInsets(contentView);
    }

    /**
     * Pads a BottomSheetDialog cleanly above the 3-button / gesture navigation bar on Android 15+.
     */
    public static void applyToBottomSheet(@Nullable Dialog dialog) {
        if (dialog == null || Build.VERSION.SDK_INT < 35) {
            return;
        }
        View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) {
            sheet = dialog.findViewById(android.R.id.content);
        }
        if (sheet == null) {
            return;
        }
        final int baseLeft = sheet.getPaddingLeft();
        final int baseTop = sheet.getPaddingTop();
        final int baseRight = sheet.getPaddingRight();
        final int baseBottom = sheet.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(sheet, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(
                    baseLeft + bars.left,
                    baseTop,
                    baseRight + bars.right,
                    baseBottom + Math.max(bars.bottom, ime.bottom)
            );
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(sheet);
    }

    private static void updateStatusBarBackdrop(
            @NonNull View decorView,
            @Nullable View actionBarContainer,
            @Nullable View actionBarRoot,
            int statusBarColor) {
        if (!(decorView instanceof ViewGroup)) {
            return;
        }
        WindowInsetsCompat rootInsets = ViewCompat.getRootWindowInsets(decorView);
        if (rootInsets == null) {
            return;
        }
        int statusTop = rootInsets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
        int topGap = 0;
        if (actionBarContainer != null && actionBarContainer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            topGap = ((ViewGroup.MarginLayoutParams) actionBarContainer.getLayoutParams()).topMargin;
        } else if (actionBarRoot != null) {
            topGap = actionBarRoot.getPaddingTop();
        }
        int backdropHeight = Math.min(statusTop, topGap);
        View backdrop = decorView.findViewById(R.id.edge_to_edge_status_bar_bg);
        if (backdropHeight <= 0) {
            if (backdrop != null) {
                backdrop.setVisibility(View.GONE);
            }
            return;
        }
        if (backdrop == null) {
            backdrop = new View(decorView.getContext());
            backdrop.setId(R.id.edge_to_edge_status_bar_bg);
            backdrop.setBackgroundColor(statusBarColor);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, backdropHeight, Gravity.TOP);
            ((ViewGroup) decorView).addView(backdrop, lp);
        } else {
            backdrop.setVisibility(View.VISIBLE);
            ViewGroup.LayoutParams lp = backdrop.getLayoutParams();
            if (lp != null && lp.height != backdropHeight) {
                lp.height = backdropHeight;
                backdrop.setLayoutParams(lp);
            }
        }
    }

    private static int resolveThemeColor(@NonNull Activity activity, int attrResId, int fallbackColor) {
        TypedValue tv = new TypedValue();
        if (activity.getTheme().resolveAttribute(attrResId, tv, true)) {
            if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return tv.data;
            }
            if (tv.resourceId != 0) {
                return activity.getResources().getColor(tv.resourceId, activity.getTheme());
            }
        }
        return fallbackColor;
    }
}
