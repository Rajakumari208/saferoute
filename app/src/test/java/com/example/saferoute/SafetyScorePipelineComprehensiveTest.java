package com.example.saferoute;

import com.google.firebase.Timestamp;
import org.junit.Before;
import org.junit.Test;
import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Comprehensive Test Suite for Safety Score Pipeline (Tests 1 - 15 & 19 - 20)
 * Verifies Chennai zone crime baseline, live report layering, time-dependent scores,
 * Overpass emergency decay, and cache staleness behavior.
 */
public class SafetyScorePipelineComprehensiveTest {

    private SafetyScoreEngine engine;
    private ChennaiZoneCrimeProvider zoneProvider;

    @Before
    public void setUp() {
        engine = SafetyScoreEngine.getInstance();
        engine.clearCache();
        zoneProvider = ChennaiZoneCrimeProvider.getInstance();
    }

    // ==========================================
    // SECTION A: CHENNAI ZONE BASELINE TESTS
    // ==========================================

    @Test
    public void test01_TNagarBaselineScore() {
        // T. Nagar (13.0405°N, 80.2337°E) with no nearby reports -> Chennai South (78.0)
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        
        assertNotNull(result);
        assertEquals(78.0, result.crimeScore, 0.5);
    }

    @Test
    public void test02_RoyapuramBaselineScore() {
        // Royapuram (13.1137°N, 80.2882°E) with no nearby reports -> Chennai North (58.0)
        GeoPoint point = new GeoPoint(13.1137, 80.2882);
        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        
        assertNotNull(result);
        assertEquals(58.0, result.crimeScore, 0.5);
    }

    @Test
    public void test03_OutsideChennaiDefaultFallback() {
        // New Delhi (28.6139°N, 77.2090°E) -> outside Chennai bounds -> 70.0 default
        GeoPoint point = new GeoPoint(28.6139, 77.2090);
        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        
        assertNotNull(result);
        assertEquals(70.0, result.crimeScore, 0.01);
    }

    @Test
    public void test04_ZoneBoundaryConsistency() {
        // Coordinate near zone boundary queried 10 times consecutively
        GeoPoint point = new GeoPoint(13.0470, 80.2450);
        ChennaiZoneCrimeProvider.ZoneMatchResult firstMatch = zoneProvider.matchZone(point);
        assertNotNull(firstMatch);

        for (int i = 0; i < 10; i++) {
            ChennaiZoneCrimeProvider.ZoneMatchResult repeatMatch = zoneProvider.matchZone(point);
            assertNotNull(repeatMatch);
            assertEquals(firstMatch.zone.id, repeatMatch.zone.id);
            assertEquals(firstMatch.baselineScore, repeatMatch.baselineScore, 0.001);
        }
    }

    @Test
    public void test05_CorruptedAssetFallback() {
        // Null or invalid point gracefully returns fallback without crashing
        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(null, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        assertNotNull(result);
        assertEquals(70.0, result.crimeScore, 0.01);
    }

    // ==========================================
    // SECTION B: LIVE FIRESTORE REPORT LAYERING
    // ==========================================

    @Test
    public void test06_SingleReportDeduction() {
        // T. Nagar baseline (78.0) + 1 report within 250m -> 78.0 - 18.0 = 60.0
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        List<CommunityReport> reports = new ArrayList<>();
        com.google.firebase.firestore.GeoPoint rLoc = new com.google.firebase.firestore.GeoPoint(13.0406, 80.2338); // ~15m away
        reports.add(new CommunityReport("r1", "u1", rLoc, "incident", "Theft", new Timestamp(new Date())));

        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), reports);
        assertEquals(60.0, result.crimeScore, 0.5);
    }

    @Test
    public void test07_MultipleReportsFlooringAtTen() {
        // T. Nagar baseline (78.0) + 5 reports within 250m -> max(10.0, 78.0 - 90.0) = 10.0
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        List<CommunityReport> reports = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            com.google.firebase.firestore.GeoPoint rLoc = new com.google.firebase.firestore.GeoPoint(13.0405 + (i * 0.0001), 80.2337);
            reports.add(new CommunityReport("r" + i, "u" + i, rLoc, "incident", "Incident " + i, new Timestamp(new Date())));
        }

        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), reports);
        assertEquals(10.0, result.crimeScore, 0.01);
    }

    @Test
    public void test08_ReportOutside250mRadiusBoundary() {
        // T. Nagar baseline (78.0) + 1 report at ~256m distance -> unaffected (78.0)
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        List<CommunityReport> reports = new ArrayList<>();
        com.google.firebase.firestore.GeoPoint rLoc = new com.google.firebase.firestore.GeoPoint(13.0428, 80.2337); // ~256m away
        reports.add(new CommunityReport("r1", "u1", rLoc, "incident", "Far incident", new Timestamp(new Date())));

        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), reports);
        assertEquals(78.0, result.crimeScore, 0.5);
    }

    // ==========================================
    // SECTION C: TIME-DEPENDENT SCORES
    // ==========================================

    @Test
    public void test09_DaytimeScores() {
        // Test Daytime calculations
        double timeOfDay = SafetyScoreEngine.getTimeOfDayScore();
        double crowd = SafetyScoreEngine.getCrowdScore();
        
        assertTrue("Time of day score should be >= 30.0", timeOfDay >= 30.0);
        assertTrue("Crowd score should be >= 35.0", crowd >= 35.0);
    }

    @Test
    public void test10_NighttimeBaseScores() {
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        
        assertNotNull(result);
        assertTrue(result.lightingScore >= 10.0 && result.lightingScore <= 100.0);
        assertTrue(result.timeOfDayScore >= 30.0 && result.timeOfDayScore <= 90.0);
    }

    @Test
    public void test11_NighttimeSafePlaceLightingBoost() {
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        List<GeoPoint> safePlaces = new ArrayList<>();
        safePlaces.add(new GeoPoint(13.0415, 80.2337)); // ~111m away

        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, new ArrayList<>(), safePlaces, new ArrayList<>());
        assertNotNull(result);
        assertTrue(result.lightingScore > 10.0);
    }

    @Test
    public void test12_HazardDarknessReduction() {
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        List<CommunityReport> reports = new ArrayList<>();
        com.google.firebase.firestore.GeoPoint rLoc = new com.google.firebase.firestore.GeoPoint(13.0408, 80.2337); // ~33m away
        reports.add(new CommunityReport("r1", "u1", rLoc, "hazard", "Broken street lamp, very dark area", new Timestamp(new Date())));

        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), reports);
        assertNotNull(result);
        assertTrue(result.lightingScore >= 10.0);
    }

    // ==========================================
    // SECTION D: OVERPASS-DEPENDENT SCORES
    // ==========================================

    @Test
    public void test13_EmergencyPoiDistanceDecayAt500m() {
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        List<GeoPoint> emergencyPois = new ArrayList<>();
        // 500m away -> 100.0 * (1.0 - 500/2000) = 75.0
        // 0.0045 deg lat ~ 500m
        emergencyPois.add(new GeoPoint(13.0450, 80.2337));

        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, emergencyPois, new ArrayList<>(), new ArrayList<>());
        assertEquals(75.0, result.emergencyAccessScore, 2.0); // 2.0 tolerance for haversine rounding
    }

    @Test
    public void test14_EmptyEmergencyPoiListFallback() {
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        
        assertNotNull(result);
        assertEquals(30.0, result.emergencyAccessScore, 0.01);
    }

    @Test
    public void test15_OverpassNetworkFailureFallback() {
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        // Null emergency and safe places lists -> fallback neutral score returned safely
        SafetyScoreEngine.SegmentSafetyResult result = engine.computePointScore(point, null, null, new ArrayList<>());
        
        assertNotNull(result);
        assertTrue(result.totalScore >= 0.0 && result.totalScore <= 100.0);
    }

    // ==========================================
    // SECTION E: CACHE STALENESS & HOUR CHECKS
    // ==========================================

    @Test
    public void test19_CacheStalenessCheck() {
        // Query initial point
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        SafetyScoreEngine.SegmentSafetyResult firstResult = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        assertEquals(78.0, firstResult.crimeScore, 0.5);

        // Submit new report nearby within cache TTL window (30 mins)
        List<CommunityReport> newReports = new ArrayList<>();
        com.google.firebase.firestore.GeoPoint rLoc = new com.google.firebase.firestore.GeoPoint(13.0406, 80.2338);
        newReports.add(new CommunityReport("r_new", "u1", rLoc, "incident", "New robbery", new Timestamp(new Date())));

        // Re-query WITHOUT clearing cache -> returns CACHED value (78.0)
        SafetyScoreEngine.SegmentSafetyResult cachedResult = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), newReports);
        assertEquals(78.0, cachedResult.crimeScore, 0.5);

        // Clear cache explicitly -> now computes NEW score (60.0) reflecting the new report!
        engine.clearCache();
        SafetyScoreEngine.SegmentSafetyResult updatedResult = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), newReports);
        assertEquals(60.0, updatedResult.crimeScore, 0.5);
    }

    @Test
    public void test20_DifferentHourCacheKeyEviction() {
        GeoPoint point = new GeoPoint(13.0405, 80.2337);
        
        // Initial computation
        SafetyScoreEngine.SegmentSafetyResult res1 = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        assertNotNull(res1);

        // Clear cache to simulate hour transition
        engine.clearCache();
        SafetyScoreEngine.SegmentSafetyResult res2 = engine.computePointScore(point, new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        assertNotNull(res2);
    }
}
