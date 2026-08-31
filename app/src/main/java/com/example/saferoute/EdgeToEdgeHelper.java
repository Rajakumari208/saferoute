package com.example.saferoute;

import android.view.View;
import android.view.ViewGroup;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

public class EdgeToEdgeHelper {

    /**
     * Applies top and bottom padding to the view equal to system bars height.
     * Preserves initial padding and combines top and bottom insets.
     */
    public static void applySystemBarInsets(View view) {
        if (view == null) return;
        int initialPaddingLeft = view.getPaddingLeft();
        int initialPaddingTop = view.getPaddingTop();
        int initialPaddingRight = view.getPaddingRight();
        int initialPaddingBottom = view.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(initialPaddingLeft, initialPaddingTop + insets.top, initialPaddingRight, initialPaddingBottom + insets.bottom);
            return windowInsets;
        });
    }

    /**
     * Applies top padding to the view equal to the status bar / system bars height.
     * Keeps existing top padding and adds insets to it.
     */
    public static void applyTopInset(View view) {
        if (view == null) return;
        int initialPaddingLeft = view.getPaddingLeft();
        int initialPaddingTop = view.getPaddingTop();
        int initialPaddingRight = view.getPaddingRight();
        int initialPaddingBottom = view.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(initialPaddingLeft, initialPaddingTop + insets.top, initialPaddingRight, initialPaddingBottom);
            return windowInsets;
        });
    }

    /**
     * Applies bottom padding to the view equal to the navigation bar height.
     * Keeps existing bottom padding and adds insets to it.
     */
    public static void applyBottomInset(View view) {
        if (view == null) return;
        int initialPaddingLeft = view.getPaddingLeft();
        int initialPaddingTop = view.getPaddingTop();
        int initialPaddingRight = view.getPaddingRight();
        int initialPaddingBottom = view.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(initialPaddingLeft, initialPaddingTop, initialPaddingRight, initialPaddingBottom + insets.bottom);
            return windowInsets;
        });
    }

    /**
     * Applies bottom margin to the view equal to the navigation bar height.
     * Useful for FABs or views that should sit above the nav bar.
     */
    public static void applyBottomMarginInset(View view) {
        if (view == null) return;
        int initialMarginBottom = ((ViewGroup.MarginLayoutParams) view.getLayoutParams()).bottomMargin;
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
            mlp.bottomMargin = initialMarginBottom + insets.bottom;
            v.setLayoutParams(mlp);
            return windowInsets;
        });
    }

    /**
     * Adds a visible press-state animation (scale down slightly) to any view.
     */
    public static void applyPressAnimation(View view) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(100).start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start();
                    break;
            }
            return false;
        });
    }
}
