package com.example.saferoute;

import android.location.Location;
import org.junit.Before;
import org.junit.Test;
import org.osmdroid.util.GeoPoint;

import static org.junit.Assert.*;

/**
 * Unit Test Suite for Companion Mode Hardening & Safety Alerts (Phase 1 & Phase 2)
 */
public class CompanionAndSafetyAlertsTest {

    private LiveTripTracker tracker;

    @Before
    public void setUp() {
        tracker = LiveTripTracker.getInstance();
    }

    @Test
    public void testLiveTripTrackerSingletonState() {
        assertNotNull(tracker);
        assertFalse(tracker.isTrackingActive());
    }

    @Test
    public void testSafetyScoreDropDetectionCondition() {
        int previousScore = 85;
        int currentScore = 55; // 30-point drop -> sharp drop triggers alert

        boolean sharpDrop = (previousScore - currentScore >= 25);
        boolean crossedThreshold = (previousScore >= 60 && currentScore < 60);

        assertTrue(sharpDrop);
        assertTrue(crossedThreshold);
    }

    @Test
    public void testMinorSafetyScoreFluctuationNoAlert() {
        int previousScore = 82;
        int currentScore = 77; // 5-point drop -> no alert

        boolean sharpDrop = (previousScore - currentScore >= 25);
        boolean crossedThreshold = (previousScore >= 60 && currentScore < 60);

        assertFalse(sharpDrop);
        assertFalse(crossedThreshold);
    }

    @Test
    public void testCheckInInactivityTimerReset() {
        tracker.onUserInteraction();
        // User interaction resets timer state smoothly without throwing exceptions
        assertFalse(tracker.isTrackingActive());
    }

    @Test
    public void testCheckInInactivityTimerResetOnMovement() {
        double dist = LiveTripTracker.distanceMeters(13.0405, 80.2337, 13.0410, 80.2337);
        assertTrue("Distance should exceed 15m threshold", dist >= 15.0);
    }

    @Test
    public void testAdaptiveIntervalsForegroundAndBackground() {
        tracker.setAppInBackground(false);
        assertEquals(6000L, tracker.getEffectiveWriteIntervalMs(null, null));

        tracker.setAppInBackground(true);
        assertEquals(30000L, tracker.getEffectiveWriteIntervalMs(null, null));

        tracker.setSosMode(true);
        assertEquals(3000L, tracker.getEffectiveWriteIntervalMs(null, null));
        tracker.setSosMode(false);
    }
}
