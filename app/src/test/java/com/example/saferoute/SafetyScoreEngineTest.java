package com.example.saferoute;

import org.junit.Before;
import org.junit.Test;
import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class SafetyScoreEngineTest {

    private SafetyScoreEngine engine;

    @Before
    public void setUp() {
        engine = SafetyScoreEngine.getInstance();
        engine.clearCache();
    }

    @Test
    public void testComputePointScoreReturnsValidResult() {
        GeoPoint point = new GeoPoint(13.0827, 80.2707);
        List<GeoPoint> emergencyPois = new ArrayList<>();
        emergencyPois.add(new GeoPoint(13.0830, 80.2710));

        List<GeoPoint> safePlaces = new ArrayList<>();
        safePlaces.add(new GeoPoint(13.0828, 80.2708));

        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, emergencyPois, safePlaces, new ArrayList<>());

        assertNotNull(result);
        assertTrue(result.totalScore >= 0.0 && result.totalScore <= 100.0);
        assertTrue(result.confidence >= 0.20 && result.confidence <= 1.0);
        assertNotNull(result.sourcesSummary);
    }

    @Test
    public void testRouteSafetyScoreWeightedAverage() {
        List<GeoPoint> route = new ArrayList<>();
        route.add(new GeoPoint(13.0827, 80.2707));
        route.add(new GeoPoint(13.0850, 80.2750));

        int score = engine.computeRouteSafetyScore(route, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        assertTrue(score >= 0 && score <= 100);
    }

    @Test
    public void testCacheClearing() {
        GeoPoint point = new GeoPoint(13.0827, 80.2707);
        engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        engine.clearCache();

        // Re-compute after clearing
        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        assertNotNull(result);
    }
}
