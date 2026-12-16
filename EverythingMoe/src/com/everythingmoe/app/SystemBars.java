package com.everythingmoe.app;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/**
 * Keeps the app correct under both Android navigation styles: the three-button
 * navigation bar and gesture navigation. Both are driven by the same insets, so the
 * layouts stay out of the system bars in either mode, and back works from the nav bar
 * button, the gesture edge swipe and predictive back alike.
 */
final class SystemBars implements View.OnApplyWindowInsetsListener {

    private final Activity activity;
    private final View root;
    private boolean immersive;
    private int padTop;
    private int padBottom;
    private int padLeft;
    private int padRight;

    private boolean edgeToEdge;
    private Runnable onInsetsChanged;

    private SystemBars(Activity activity, View root, boolean edgeToEdge) {
        this.activity = activity;
        this.root = root;
        this.edgeToEdge = edgeToEdge;
    }

    static SystemBars install(Activity activity, View root) {
        return install(activity, root, false);
    }

    /**
     * With edgeToEdge the status bar turns transparent and the content runs up behind
     * it, so a full bleed page reaches the top of the screen instead of sitting under
     * a solid strip. The status bar icons flip between light and dark per page.
     */
    static SystemBars install(Activity activity, View root, boolean edgeToEdge) {
        SystemBars bars = new SystemBars(activity, root, edgeToEdge);
        Window window = activity.getWindow();
        if (!edgeToEdge) {
            window.setStatusBarColor(Ui.BG);
        } else {
            window.setStatusBarColor(android.graphics.Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false);
            } else {
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                window.getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
            }
        }
        bars.applyThemeChrome();
        requestHighRefresh(window, root);
        installBack(activity);
        root.setOnApplyWindowInsetsListener(bars);
        root.requestApplyInsets();
        return bars;
    }

    /**
     * One back handler for every screen: with predictive back opted in, a classic
     * onBackPressed() only runs when an OnBackInvokedCallback sends it there.
     */
    @SuppressWarnings("deprecation")
    private static void installBack(final Activity activity) {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                        new android.window.OnBackInvokedCallback() {
                            @Override
                            public void onBackInvoked() {
                                activity.onBackPressed();
                            }
                        });
            } catch (RuntimeException ignored) {
            }
        }
    }

    /**
     * The screen's own pace. A 120 Hz panel is asked for 120 for this window, so the
     * system does not settle the app on the idle 60 and a drag is drawn at the rate
     * the finger is moving rather than every other frame.
     */
    private static void requestHighRefresh(Window window, View root) {
        if (Build.VERSION.SDK_INT >= 35) {
            try {
                root.setRequestedFrameRate(120f);
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** Switches between a transparent bar with the page behind it and a solid one. */
    void setEdgeToEdge(boolean value) {
        if (edgeToEdge == value) {
            return;
        }
        edgeToEdge = value;
        Window window = activity.getWindow();
        View decor = window.getDecorView();
        if (value) {
            window.setStatusBarColor(android.graphics.Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false);
            } else {
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
            }
        } else {
            window.setStatusBarColor(Ui.BG);
            if (Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(true);
            } else {
                decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                        & ~View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
            }
            setStatusIconsDark(false);
        }
        applyPadding();
    }

    /** The status bar height in pixels, 0 while fullscreen video hides the bars. */
    int statusBarInset() {
        return immersive ? 0 : padTop;
    }

    /** Lets the browser resize its glass band when the insets arrive or change. */
    void setOnInsetsChanged(Runnable callback) {
        onInsetsChanged = callback;
    }

    /**
     * Both bars follow the theme: dark icons on the light glass theme, light icons on
     * Midnight. It is set every time, because a screen rebuilt by a theme change keeps
     * the window it already had.
     */
    private void applyThemeChrome() {
        boolean darkIcons = Ui.light;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = activity.getWindow().getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(darkIcons ? mask : 0, mask);
            }
        } else if (Build.VERSION.SDK_INT >= 26) {
            View decor = activity.getWindow().getDecorView();
            int flags = decor.getSystemUiVisibility()
                    & ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            if (darkIcons) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            decor.setSystemUiVisibility(flags);
        } else {
            View decor = activity.getWindow().getDecorView();
            int flags = decor.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (darkIcons) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    /** Light icons for a dark page, dark icons for a light one. */
    void setStatusIconsDark(boolean darkIcons) {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = activity.getWindow().getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                controller.setSystemBarsAppearance(darkIcons ? mask : 0, mask);
            }
        } else {
            View decor = activity.getWindow().getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (darkIcons) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    /** 0 = three-button bar, 1 = two-button bar, 2 = gesture navigation. */
    static int navigationMode(Context context) {
        try {
            return Settings.Secure.getInt(context.getContentResolver(), "navigation_mode", 0);
        } catch (Exception e) {
            return 0;
        }
    }

    static boolean isGestureNavigation(Context context) {
        return navigationMode(context) == 2;
    }

    static String navigationModeLabel(Context context) {
        if (Build.VERSION.SDK_INT >= 29 && isGestureNavigation(context)) {
            return "gesture navigation";
        }
        int mode = navigationMode(context);
        if (mode == 2) {
            return "gesture navigation";
        }
        if (mode == 1) {
            return "two-button navigation";
        }
        return "three-button navigation";
    }

    @Override
    public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
        int top;
        int bottom;
        int left;
        int right;
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            top = bars.top;
            bottom = bars.bottom;
            left = bars.left;
            right = bars.right;
        } else {
            top = insets.getSystemWindowInsetTop();
            bottom = insets.getSystemWindowInsetBottom();
            left = insets.getSystemWindowInsetLeft();
            right = insets.getSystemWindowInsetRight();
        }
        padTop = top;
        padBottom = bottom;
        padLeft = left;
        padRight = right;
        applyPadding();
        return insets;
    }

    /** Fullscreen video: hide the bars entirely, whatever the navigation style is. */
    void setImmersive(boolean value) {
        if (immersive == value) {
            return;
        }
        immersive = value;
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = activity.getWindow().getInsetsController();
            if (controller != null) {
                if (value) {
                    controller.hide(WindowInsets.Type.systemBars());
                    controller.setSystemBarsBehavior(
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                } else {
                    controller.show(WindowInsets.Type.systemBars());
                }
            }
        } else {
            if (value) {
                activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                activity.getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            } else {
                activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                activity.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            }
        }
        applyPadding();
    }

    private void applyPadding() {
        if (immersive) {
            root.setPadding(0, 0, 0, 0);
        } else if (edgeToEdge) {
            // The top inset is left unfilled so the page draws behind the status bar.
            root.setPadding(padLeft, 0, padRight, padBottom);
        } else {
            root.setPadding(padLeft, padTop, padRight, padBottom);
        }
        if (onInsetsChanged != null) {
            onInsetsChanged.run();
        }
    }
}