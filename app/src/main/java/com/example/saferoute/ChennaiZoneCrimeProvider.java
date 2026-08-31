package com.example.saferoute;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.util.GeoPoint;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * ChennaiZoneCrimeProvider: Provides district/zone-level baseline crime safety scores
 * for Greater Chennai Metropolitan area based on OpenCity (data.opencity.in) police statistics.
 * 
 * Maps a GeoPoint to the nearest Chennai police zone centroid and returns a normalized
 * baseline safety score (0.0 - 100.0). Returns null for points outside Chennai bounds.
 */
public class ChennaiZoneCrimeProvider {

    private static final String TAG = "ChennaiZoneCrime";
    private static final String ASSET_FILE_NAME = "chennai_zone_crime_stats.json";

    private static ChennaiZoneCrimeProvider INSTANCE;

    // Bounds for Greater Chennai Metropolitan Area
    private static final double MIN_LAT = 12.75;
    private static final double MAX_LAT = 13.35;
    private static final double MIN_LON = 79.95;
    private static final double MAX_LON = 80.38;

    public static class PoliceZone {
        public String id;
        public String name;
        public double centroidLat;
        public double centroidLon;
        public double maxRadiusKm;
        public int annualIpcCrimes;
        public int annualWomenCrimes;
        public double safetyBaselineScore;

        public PoliceZone(String id, String name, double centroidLat, double centroidLon,
                          double maxRadiusKm, int annualIpcCrimes, int annualWomenCrimes, double safetyBaselineScore) {
            this.id = id;
            this.name = name;
            this.centroidLat = centroidLat;
            this.centroidLon = centroidLon;
            this.maxRadiusKm = maxRadiusKm;
            this.annualIpcCrimes = annualIpcCrimes;
            this.annualWomenCrimes = annualWomenCrimes;
            this.safetyBaselineScore = safetyBaselineScore;
        }
    }

    public static class ZoneMatchResult {
        public PoliceZone zone;
        public double distanceKm;
        public double baselineScore;

        public ZoneMatchResult(PoliceZone zone, double distanceKm, double baselineScore) {
            this.zone = zone;
            this.distanceKm = distanceKm;
            this.baselineScore = baselineScore;
        }
    }

    private final List<PoliceZone> loadedZones = new ArrayList<>();
    private boolean isInitialized = false;

    private ChennaiZoneCrimeProvider() {
        // Hardcoded default fallback zones in case assets cannot be accessed without Context
        populateFallbackZones();
    }

    public static synchronized ChennaiZoneCrimeProvider getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new ChennaiZoneCrimeProvider();
        }
        return INSTANCE;
    }

    /**
     * Initializes dataset from Android Asset Manager if available.
     */
    public synchronized void init(Context context) {
        if (isInitialized || context == null) return;
        try {
            InputStream is = context.getAssets().open(ASSET_FILE_NAME);
            byte[] buffer = new byte[is.available()];
            int read = is.read(buffer);
            is.close();

            if (read > 0) {
                String jsonStr = new String(buffer, StandardCharsets.UTF_8);
                parseJson(jsonStr);
                isInitialized = true;
                Log.d(TAG, "Successfully loaded Chennai zone crime dataset from assets (" + loadedZones.size() + " zones)");
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to load asset " + ASSET_FILE_NAME + ", using default zone baselines", e);
        }
    }

    private void parseJson(String jsonStr) {
        try {
            JSONObject root = new JSONObject(jsonStr);
            JSONArray zonesArray = root.getJSONArray("zones");
            loadedZones.clear();

            for (int i = 0; i < zonesArray.length(); i++) {
                JSONObject obj = zonesArray.getJSONObject(i);
                loadedZones.add(new PoliceZone(
                        obj.getString("zone_id"),
                        obj.getString("zone_name"),
                        obj.getDouble("centroid_lat"),
                        obj.getDouble("centroid_lon"),
                        obj.optDouble("max_radius_km", 10.0),
                        obj.optInt("total_ipc_crimes_annual", 3500),
                        obj.optInt("crimes_against_women_annual", 200),
                        obj.getDouble("normalized_safety_baseline")
                ));
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing zone crime JSON data", e);
            populateFallbackZones();
        }
    }

    private void populateFallbackZones() {
        if (!loadedZones.isEmpty()) return;
        loadedZones.add(new PoliceZone("chennai_south", "Chennai South (Adyar/T. Nagar)", 13.0067, 80.2571, 8.0, 3120, 185, 78.0));
        loadedZones.add(new PoliceZone("chennai_central", "Chennai Central (Anna Nagar/Egmore)", 13.0878, 80.2184, 7.0, 3840, 240, 66.0));
        loadedZones.add(new PoliceZone("chennai_north", "Chennai North (Royapuram/Tondiarpet)", 13.1310, 80.2810, 7.5, 4210, 290, 58.0));
        loadedZones.add(new PoliceZone("chennai_east", "Chennai East (Harbour/George Town)", 13.0839, 80.2885, 5.0, 4580, 310, 54.0));
        loadedZones.add(new PoliceZone("tambaram", "Tambaram Commissionerate", 12.9249, 80.1278, 12.0, 2890, 160, 82.0));
        loadedZones.add(new PoliceZone("avadi", "Avadi Commissionerate", 13.1167, 80.1000, 12.0, 3350, 210, 72.0));
    }

    /**
     * Checks if a point falls within Greater Chennai bounding box.
     */
    public boolean isInChennaiRegion(GeoPoint point) {
        if (point == null) return false;
        double lat = point.getLatitude();
        double lon = point.getLongitude();
        return lat >= MIN_LAT && lat <= MAX_LAT && lon >= MIN_LON && lon <= MAX_LON;
    }

    /**
     * Returns normalized crime baseline safety score (0.0 to 100.0) for a given point.
     * Returns null if point is outside Greater Chennai region.
     */
    public Double getZoneCrimeBaseline(GeoPoint point) {
        ZoneMatchResult match = matchZone(point);
        return match != null ? match.baselineScore : null;
    }

    /**
     * Finds nearest police zone and distance details for debugging and unit tests.
     */
    public ZoneMatchResult matchZone(GeoPoint point) {
        if (!isInChennaiRegion(point)) {
            return null;
        }

        PoliceZone nearestZone = null;
        double minDistanceKm = Double.MAX_VALUE;

        for (PoliceZone zone : loadedZones) {
            double distKm = distanceKm(point.getLatitude(), point.getLongitude(), zone.centroidLat, zone.centroidLon);
            if (distKm < minDistanceKm) {
                minDistanceKm = distKm;
                nearestZone = zone;
            }
        }

        if (nearestZone != null) {
            return new ZoneMatchResult(nearestZone, minDistanceKm, nearestZone.safetyBaselineScore);
        }

        return null;
    }

    private static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        final int R = 6371; // Earth radius in km
        double latDistance = Math.toRadians(lat2 - lat1);
        double lonDistance = Math.toRadians(lon2 - lon1);
        double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return R * c;
    }
}
