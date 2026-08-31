package com.example.saferoute;

import android.content.Context;
import java.util.List;

public class TripLogSeeder {

    public static void seedIfEmpty(SafetyCacheDb db) {
        seedIfEmpty(db, null);
    }

    public static void seedIfEmpty(SafetyCacheDb db, Context context) {
        if (db == null) return;
        try {
            List<TripLog> existing = db.tripLogDao().getAll();
            if (existing != null && !existing.isEmpty()) {
                return;
            }

            TripLog trip1 = new TripLog("Today, 8:30 PM", "Anna Nagar West", "T. Nagar Bus Terminus", 18, false);
            trip1.safetyScore = 88;
            trip1.riskSummary = "Safest route chosen · 0 high-risk zones";
            trip1.nearbyAlerts = "Well-lit arterial route via Anna Salai";
            trip1.highRiskSegmentsPassed = 0;
            trip1.checkInTriggered = false;
            trip1.distanceKm = 6.8;
            trip1.routeUsed = "Safest Route ⭐";
            db.tripLogDao().insert(trip1);

            TripLog trip2 = new TripLog("Yesterday, 9:15 PM", "Marina Beach", "Adyar Signal", 24, false);
            trip2.safetyScore = 92;
            trip2.riskSummary = "High lighting & crowd coverage";
            trip2.nearbyAlerts = "Monitored safe haven zone";
            trip2.highRiskSegmentsPassed = 0;
            trip2.checkInTriggered = false;
            trip2.distanceKm = 9.2;
            trip2.routeUsed = "Safest Route ⭐";
            db.tripLogDao().insert(trip2);

            TripLog trip3 = new TripLog("14 Aug, 10:45 PM", "Guindy Metro", "Velachery Main Rd", 15, false);
            trip3.safetyScore = 78;
            trip3.riskSummary = "Moderate lighting near underpass";
            trip3.nearbyAlerts = "Caution advised near underpass segment";
            trip3.highRiskSegmentsPassed = 1;
            trip3.checkInTriggered = false;
            trip3.distanceKm = 8.5;
            trip3.routeUsed = "Route 2";
            db.tripLogDao().insert(trip3);
        } catch (Exception e) {
            // Ignore seeding errors
        }
    }
}
