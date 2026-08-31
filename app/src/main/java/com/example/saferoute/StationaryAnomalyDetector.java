package com.example.saferoute;

import android.location.Location;

/**
 * Detects if a user has been stationary for too long in a low-safety area during navigation.
 */
public class StationaryAnomalyDetector {
    private static final long TIME_THRESHOLD_MS = 4 * 60 * 1000; // 4 minutes
    private static final float DISTANCE_THRESHOLD_METERS = 15f;
    private static final int LOW_SAFETY_THRESHOLD = 60;

    private Location lastFixedLocation;
    private long lastMoveTimestamp;

    public interface AnomalyListener {
        void onAnomalyDetected();
    }

    public StationaryAnomalyDetector() {
        this.lastMoveTimestamp = System.currentTimeMillis();
    }

    /**
     * Checks for a stationary anomaly based on current location and safety score.
     * @param uiBusy True if a nudge/dialog is already visible on screen.
     */
    public void updateLocation(Location currentLocation, int currentSafetyScore, boolean uiBusy, AnomalyListener listener) {
        if (uiBusy) return;

        if (lastFixedLocation == null) {
            lastFixedLocation = currentLocation;
            lastMoveTimestamp = System.currentTimeMillis();
            return;
        }

        float distance = currentLocation.distanceTo(lastFixedLocation);

        if (distance > DISTANCE_THRESHOLD_METERS) {
            // Significant movement detected - reset timer
            lastFixedLocation = currentLocation;
            lastMoveTimestamp = System.currentTimeMillis();
        } else {
            // Stationary - check if duration exceeds threshold in a low-safety zone
            long stationaryDuration = System.currentTimeMillis() - lastMoveTimestamp;
            if (stationaryDuration > TIME_THRESHOLD_MS && currentSafetyScore < LOW_SAFETY_THRESHOLD) {
                listener.onAnomalyDetected();
            }
        }
    }

    /**
     * Resets the detection state after a nudge is dismissed or handled.
     */
    public void dismissNudge() {
        this.lastMoveTimestamp = System.currentTimeMillis();
    }
}
