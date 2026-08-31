package com.example.saferoute;

import org.junit.Test;
import org.osmdroid.util.GeoPoint;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class ExampleUnitTest {

    @Test
    public void testDynamicSubFactorsForDifferentDestinations() {
        SafetyScorer scorer = new SafetyScorer();

        // Safe Haven/POI list containing a point at Destination A (13.0827, 80.2707)
        List<GeoPoint> safeHavenPoints = new ArrayList<>();
        safeHavenPoints.add(new GeoPoint(13.0827, 80.2707));

        // Community reports containing a crime report close to Destination B (13.1500, 80.2000)
        List<CommunityReport> reports = new ArrayList<>();
        reports.add(new CommunityReport("rep-1", "user-1", new com.google.firebase.firestore.GeoPoint(13.1500, 80.2000), "incident", "High crime area", new com.google.firebase.Timestamp(new java.util.Date())));

        // Destination A: close to safe POI, far from crime
        GeoPoint destA = new GeoPoint(13.0827, 80.2707);
        SafetyScorer.SafetyScoreResult resA = scorer.scorePoint(null, destA, safeHavenPoints, reports);

        // Destination B: close to crime, far from safe POI
        GeoPoint destB = new GeoPoint(13.1500, 80.2000);
        SafetyScorer.SafetyScoreResult resB = scorer.scorePoint(null, destB, safeHavenPoints, reports);

        // Print factors side-by-side for comparison
        System.out.println("--- DESTINATION A (SAFE LOCATION) ---");
        System.out.println("Overall Score: " + resA.score + "%");
        System.out.println("💡 Street Lighting Quality: " + (resA.lighting * 100) + "%");
        System.out.println("👥 Crowd Density: " + (resA.crowd * 100) + "%");
        System.out.println("🛡 Crime History & Incidents (Safety %): " + ((1.0 - resA.crime) * 100) + "%");
        System.out.println("♿ Infrastructure & Road Safety: " + (resA.roadStructure * 100) + "%");

        System.out.println("\n--- DESTINATION B (RISKY LOCATION) ---");
        System.out.println("Overall Score: " + resB.score + "%");
        System.out.println("💡 Street Lighting Quality: " + (resB.lighting * 100) + "%");
        System.out.println("👥 Crowd Density: " + (resB.crowd * 100) + "%");
        System.out.println("🛡 Crime History & Incidents (Safety %): " + ((1.0 - resB.crime) * 100) + "%");
        System.out.println("♿ Infrastructure & Road Safety: " + (resB.roadStructure * 100) + "%");

        // Verify that values are different
        assertNotEquals(resA.score, resB.score);
        assertNotEquals(resA.crime, resB.crime);
        assertNotEquals(resA.roadStructure, resB.roadStructure);
    }
}