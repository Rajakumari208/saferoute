package com.example.saferoute;

import android.animation.ObjectAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.concurrent.atomic.AtomicBoolean;

public class SplashActivity extends AppCompatActivity {

    private static final String TAG = "SplashActivity";
    private static final long MIN_SPLASH_TIME = 1200; // Minimum splash display time (ms)
    private static final long MAX_SPLASH_TIME = 3000; // Hard fallback timeout (ms)

    private final AtomicBoolean isInitializationComplete = new AtomicBoolean(false);
    private final AtomicBoolean isMinTimeElapsed = new AtomicBoolean(false);
    private final AtomicBoolean hasNavigated = new AtomicBoolean(false);

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        // Start entrance animations
        startEntranceAnimations();

        // Start loading tasks asynchronously
        performInitialization();

        // Min-time timer
        mainHandler.postDelayed(() -> {
            isMinTimeElapsed.set(true);
            checkAndNavigate();
        }, MIN_SPLASH_TIME);

        // Hard timeout fallback so splash screen NEVER hangs
        mainHandler.postDelayed(this::forceNavigate, MAX_SPLASH_TIME);
    }

    private void startEntranceAnimations() {
        View logoHalo = findViewById(R.id.logoHalo);
        View logoContainer = findViewById(R.id.logoContainer);
        View tvAppName = findViewById(R.id.tvAppName);
        View tvTagline = findViewById(R.id.tvTagline);
        View loaderContainer = findViewById(R.id.loaderContainer);

        if (logoContainer != null) {
            logoContainer.setScaleX(0.85f);
            logoContainer.setScaleY(0.85f);
            logoContainer.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(600)
                    .setInterpolator(new OvershootInterpolator())
                    .start();
        }

        if (logoHalo != null) {
            logoHalo.animate()
                    .alpha(1f)
                    .setDuration(800)
                    .start();
        }

        mainHandler.postDelayed(() -> {
            if (tvAppName != null) {
                tvAppName.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(500)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
            }

            if (tvTagline != null) {
                tvTagline.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(500)
                        .setStartDelay(150)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
            }

            if (loaderContainer != null) {
                loaderContainer.animate()
                        .alpha(1f)
                        .setDuration(300)
                        .setStartDelay(300)
                        .withEndAction(this::startDotPulsing)
                        .start();
            }
        }, 300);
    }

    private void startDotPulsing() {
        View[] dots = {findViewById(R.id.dot1), findViewById(R.id.dot2), findViewById(R.id.dot3)};
        for (int i = 0; i < dots.length; i++) {
            View dot = dots[i];
            if (dot == null) continue;
            ObjectAnimator pulse = ObjectAnimator.ofFloat(dot, "alpha", 0.3f, 1.0f);
            pulse.setDuration(600);
            pulse.setRepeatCount(ObjectAnimator.INFINITE);
            pulse.setRepeatMode(ObjectAnimator.REVERSE);
            pulse.setStartDelay(i * 200L);
            pulse.start();
        }
    }

    private void performInitialization() {
        new Thread(() -> {
            try {
                // Initialize local room DB seeder
                TripLogSeeder.seedIfEmpty(SafetyCacheDb.getInstance(getApplicationContext()), getApplicationContext());
            } catch (Exception e) {
                Log.w(TAG, "Initialization background warning", e);
            } finally {
                isInitializationComplete.set(true);
                mainHandler.post(this::checkAndNavigate);
            }
        }).start();
    }

    private void checkAndNavigate() {
        if (hasNavigated.get()) return;
        if (isMinTimeElapsed.get() && isInitializationComplete.get()) {
            navigateNext();
        }
    }

    private void forceNavigate() {
        if (!hasNavigated.get()) {
            Log.w(TAG, "Splash timeout reached, forcing navigation");
            navigateNext();
        }
    }

    private void navigateNext() {
        if (hasNavigated.getAndSet(true)) return;

        Intent intent;
        try {
            FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
            if (currentUser != null) {
                SharedPreferences prefs = getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE);
                boolean onboardingComplete = prefs.getBoolean("onboarding_complete", false);
                if (!onboardingComplete) {
                    intent = new Intent(SplashActivity.this, OnboardingActivity.class);
                } else {
                    intent = new Intent(SplashActivity.this, MainActivity.class);
                }
            } else {
                intent = new Intent(SplashActivity.this, LoginActivity.class);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error checking Auth status on splash, falling back to LoginActivity", e);
            intent = new Intent(SplashActivity.this, LoginActivity.class);
        }

        startActivity(intent);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }
}
