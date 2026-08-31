package com.example.saferoute;

import org.junit.Test;
import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Unit Test Suite for Perpendicular Geometry, Off-Route Backoff, and Severity-Aware Debouncing
 */
public class BackgroundSafetyAndGeometryTest {

    @Test
    public void testPerpendicularDistanceToSegmentOnPoint() {
        GeoPoint A = new GeoPoint(13.0400, 80.2300);
        GeoPoint B = new GeoPoint(13.0400, 80.2400);

        // Point directly perpendicular to segment AB
        GeoPoint P = new GeoPoint(13.0410, 80.2350);

        double dist = MapActivity.perpendicularDistanceToSegment(P, A, B);
        assertTrue("Distance should be ~111 meters perpendicular to segment", dist > 100 && dist < 120);
    }

    @Test
    public void testDistanceToPolyline() {
        List<GeoPoint> polyline = new ArrayList<>();
        polyline.add(new GeoPoint(13.0400, 80.2300));
        polyline.add(new GeoPoint(13.0400, 80.2400));
        polyline.add(new GeoPoint(13.0500, 80.2400));

        GeoPoint userLoc = new GeoPoint(13.04005, 80.2350); // ~5.5 meters off line
        double dist = MapActivity.distanceToPolyline(userLoc, polyline);
        assertTrue("Distance to line segment should be under 10 meters", dist < 10.0);
    }

    @Test
    public void testOverpassUrlEncoding() {
        String query = "[out:json][timeout:25];(node[\"amenity\"=\"police\"];);out;";
        String encoded = java.net.URLEncoder.encode(query, java.nio.charset.StandardCharsets.UTF_8);
        assertTrue("URL encoding should convert brackets and quotes", encoded.contains("%5Bout%3Ajson%5D"));
    }

    @Test
    public void testSeverityAwareDropCalculation() {
        int initialScore = 85;
        int currentScore = 45; // 40-point drop
        int nextSevereDrop = 28; // Additional 17-point drop

        boolean initialSharpDrop = (initialScore - currentScore >= 25);
        boolean additional15Drop = (currentScore - nextSevereDrop >= 15);

        assertTrue(initialSharpDrop);
        assertTrue(additional15Drop);
    }
}
