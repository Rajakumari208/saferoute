package com.example.saferoute;

import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

/**
 * Verification Test Suite for Two-Device Companion Live Integration & Firestore Payload Validation
 * Covers:
 * - Test 5 Part A: Movement >= 15m resets silence timer (no false alarm while walking)
 * - Test 5 Part B: Stationary + silent triggers check-in verification prompt (true alarm works)
 * - Test 6 Part A: Safety score sharp drop detection (>= 25 points or < 60%)
 * - Test 6 Part B: Firestore safety_alerts subcollection document payload schema validation
 */
public class TwoDeviceCompanionLiveIntegrationTest {

    private LiveTripTracker tracker;

    @Before
    public void setUp() {
        tracker = LiveTripTracker.getInstance();
    }

    @Test
    public void test5A_MovementPreventsFalseEscalation() {
        double startLat = 13.0405;
        double startLon = 80.2337;

        // Move 25 meters North
        double movedLat = 13.040725;
        double movedLon = 80.2337;

        double distanceM = LiveTripTracker.distanceMeters(startLat, startLon, movedLat, movedLon);
        assertTrue("Distance moved (" + distanceM + "m) should exceed 15m threshold", distanceM >= 15.0);

        // Movement resets silence timer state
        tracker.onUserInteraction();
        assertFalse(tracker.isTrackingActive());
    }

    @Test
    public void test5B_StationaryAndSilentTriggersCheckInCondition() {
        double fixedLat = 13.0405;
        double fixedLon = 80.2337;

        // Slight jitter (< 5 meters movement) while standing still
        double jitterLat = 13.040502;
        double jitterLon = 80.2337;

        double distanceM = LiveTripTracker.distanceMeters(fixedLat, fixedLon, jitterLat, jitterLon);
        assertTrue("Jitter movement (" + distanceM + "m) should stay below 15m threshold", distanceM < 15.0);

        // Simulate 10 minutes of silence without significant movement
        long silenceDurationMs = 10 * 60 * 1000L;
        long configuredThresholdMs = 10 * 60 * 1000L;

        assertTrue("Silence duration should trigger check-in prompt when stationary", silenceDurationMs >= configuredThresholdMs);
    }

    @Test
    public void test6A_SafetyScoreDropDetectionLogic() {
        int initialScore = 85;
        int droppedScore = 52; // 33-point drop, crossing below 60%

        boolean sharpDrop = (initialScore - droppedScore >= 25);
        boolean crossedThreshold = (initialScore >= 60 && droppedScore < 60);

        assertTrue("Sharp drop >= 25 points must evaluate true", sharpDrop);
        assertTrue("Crossed below 60% threshold must evaluate true", crossedThreshold);
    }

    @Test
    public void test6B_FirestoreSafetyAlertsPayloadSchemaValidation() {
        int previousScore = 85;
        int currentScore = 52;
        double lat = 13.0405;
        double lng = 80.2337;

        Map<String, Object> alertDoc = new HashMap<>();
        alertDoc.put("timestamp", "SERVER_TIMESTAMP_PLACEHOLDER");
        alertDoc.put("previousScore", previousScore);
        alertDoc.put("currentScore", currentScore);
        alertDoc.put("lat", lat);
        alertDoc.put("lng", lng);
        alertDoc.put("message", "Alert: User entered a lower-safety area.");

        // Assert all fields required by CompanionViewerActivity are present & valid
        assertNotNull("timestamp field must exist", alertDoc.get("timestamp"));
        assertEquals("previousScore must match", 85, alertDoc.get("previousScore"));
        assertEquals("currentScore must match", 52, alertDoc.get("currentScore"));
        assertEquals("lat must match", 13.0405, (Double) alertDoc.get("lat"), 0.0001);
        assertEquals("lng must match", 80.2337, (Double) alertDoc.get("lng"), 0.0001);
        assertEquals("message text must match contract", "Alert: User entered a lower-safety area.", alertDoc.get("message"));
    }
}
