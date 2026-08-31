package com.example.saferoute;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

/**
 * Helper to apply high-contrast and large-text adjustments dynamically.
 */
public class AccessibilityStyleHelper {

    private static final String PREF_NAME = "SafeRoutePrefs";
    private static final String KEY_HIGH_CONTRAST = "highContrastEnabled";

    public static void apply(Activity activity) {
        SharedPreferences prefs = activity.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        boolean isEnabled = prefs.getBoolean(KEY_HIGH_CONTRAST, false);
        
        if (isEnabled) {
            applyToViewHierarchy(activity.getWindow().getDecorView().getRootView());
        }
    }

    private static void applyToViewHierarchy(View view) {
        if (view == null) return;

        // Apply scale/contrast to TextView (and buttons/inputs which inherit from TextView)
        if (view instanceof TextView) {
            TextView textView = (TextView) view;
            
            // Increase text size by ~20%
            float currentSize = textView.getTextSize(); // returns pixels
            textView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, currentSize * 1.20f);
            
            // Force Bold for contrast
            textView.setTypeface(textView.getTypeface(), Typeface.BOLD);
            
            // If it's the "muted" gray color, bump it up to white for contrast
            int currentColor = textView.getCurrentTextColor();
            if (String.format("#%06X", (0xFFFFFF & currentColor)).equals("#8B92B8")) {
                textView.setTextColor(android.graphics.Color.parseColor("#F5F7FA")); // off_white_text
            }
        }

        // Upscale touch targets to 48dp minimum height for buttons and text inputs
        if (view instanceof Button || view instanceof EditText || view.getClass().getSimpleName().contains("TextInputLayout") || view.getClass().getSimpleName().contains("TextInputEditText")) {
            float density = view.getContext().getResources().getDisplayMetrics().density;
            int minHeightPx = (int) (48 * density);
            
            view.setMinimumHeight(minHeightPx);
            ViewGroup.LayoutParams lp = view.getLayoutParams();
            if (lp != null && lp.height >= 0 && lp.height < minHeightPx) {
                lp.height = minHeightPx;
                view.setLayoutParams(lp);
            }
        }

        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyToViewHierarchy(group.getChildAt(i));
            }
        }
    }
}
