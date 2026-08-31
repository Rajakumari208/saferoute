package com.example.saferoute;

import android.location.Location;
import org.osmdroid.util.GeoPoint;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SafetyScoreEngine: Implements deterministic, weighted safety scoring per segment and route.
 * 
 * [OFFLINE FALLBACK] This engine is used only when the backend is unreachable or for local 
 * heatmap generation in offline mode. The backend heatmap and routing endpoints should 
 * always be preferred for live analysis.
 * 
 * Formula:
 * SafetyScore = 0.30 * CrimeScore 
 *             + 0.20 * LightingScore 
 *             + 0.15 * CrowdScore 
 *             + 0.15 * EmergencyAccessScore 
 *             + 0.10 * SafePlacesScore 
 *             + 0.10 * TimeOfDayScore
 * 
 * Each sub-score is normalized from 0 to 100.
 */
public class SafetyScoreEngine {

    public static class CacheEntry {
        public SegmentSafetyResult result;
        public long createdAtMs;
        public CacheEntry(SegmentSafetyResult result, long createdAtMs) {
            this.result = result;
            this.createdAtMs = createdAtMs;
        }
    }

    private static final long CACHE_TTL_MS = 30 * 60 * 1000L; // 30-minute TTL
    private static SafetyScoreEngine instance;
    private final Map<String, CacheEntry> segmentScoreCache = new ConcurrentHashMap<>();

    private SafetyScoreEngine() {}

    public static synchronized SafetyScoreEngine getInstance() {
        if (instance == null) {
            instance = new SafetyScoreEngine();
        }
        return instance;
    }

    public void clearCache() {
        segmentScoreCache.clear();
    }

    public static class SegmentSafetyResult {
        public double totalScore;
        public double crimeScore;
        public double lightingScore;
        public double crowdScore;
        public double emergencyAccessScore;
        public double safePlacesScore;
        public double timeOfDayScore;
        public double confidence;
        public long dataTimestamp;
        public String sourcesSummary;
        public boolean isFallbackData;

        public SegmentSafetyResult(double totalScore, double crimeScore, double lightingScore,
                                 double crowdScore, double emergencyAccessScore,
                                 double safePlacesScore, double timeOfDayScore) {
            this(totalScore, crimeScore, lightingScore, crowdScore, emergencyAccessScore, safePlacesScore, timeOfDayScore, 0.85, System.currentTimeMillis(), "Calculated via 6-factor engine", false);
        }

        public SegmentSafetyResult(double totalScore, double crimeScore, double lightingScore,
                                 double crowdScore, double emergencyAccessScore,
                                 double safePlacesScore, double timeOfDayScore,
                                 double confidence, long dataTimestamp, String sourcesSummary, boolean isFallbackData) {
            this.totalScore = Math.max(0.0, Math.min(100.0, totalScore));
            this.crimeScore = crimeScore;
            this.lightingScore = lightingScore;
            this.crowdScore = crowdScore;
            this.emergencyAccessScore = emergencyAccessScore;
            this.safePlacesScore = safePlacesScore;
            this.timeOfDayScore = timeOfDayScore;
            this.confidence = Math.max(0.20, Math.min(1.0, confidence));
            this.dataTimestamp = dataTimestamp;
            this.sourcesSummary = sourcesSummary != null ? sourcesSummary : "SafeRoute Scoring Engine";
            this.isFallbackData = isFallbackData;
        }
    }

    /**
     * Compute Safety Score for a single geographic point/cell.
     */
    public SegmentSafetyResult computePointScore(GeoPoint point, List<GeoPoint> emergencyPoiList, List<GeoPoint> safePlacesList, List<CommunityReport> incidentReports) {
        if (point == null) {
            return new SegmentSafetyResult(70.0, 70.0, 70.0, 70.0, 70.0, 70.0, 70.0);
        }

        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        double cellLat = Math.round(point.getLatitude() * 200.0) / 200.0;
        double cellLon = Math.round(point.getLongitude() * 200.0) / 200.0;
        String cacheKey = String.format(Locale.US, "%.3f,%.3f_h%d_v1", cellLat, cellLon, hour);

        CacheEntry cached = segmentScoreCache.get(cacheKey);
        if (cached != null) {
            if (System.currentTimeMillis() - cached.createdAtMs <= CACHE_TTL_MS) {
                return cached.result;
            } else {
                segmentScoreCache.remove(cacheKey); // Evict expired entry
            }
        }

        // 1. CrimeScore (Weight: 0.30)
        // Blends Greater Chennai Police district/zone baseline statistics (data.opencity.in)
        // with live Firestore community incident reports density within 250m buffer.
        Double zoneBaseline = ChennaiZoneCrimeProvider.getInstance().getZoneCrimeBaseline(point);
        double crimeScore = (zoneBaseline != null) ? zoneBaseline : 70.0;

        if (incidentReports != null && !incidentReports.isEmpty()) {
            int count = 0;
            for (CommunityReport report : incidentReports) {
                if (report != null && report.getLocation() != null) {
                    double distVal = distance(point.getLatitude(), point.getLongitude(), report.getLocation().getLatitude(), report.getLocation().getLongitude());
                    if (distVal <= 250.0) { // 250m buffer
                        count++;
                    }
                }
            }
            if (count > 0) {
                crimeScore = Math.max(10.0, crimeScore - (count * 18.0));
            }
        }

        // 2. LightingScore (Weight: 0.20)
        // Daytime = 100.0, Nighttime default = 60.0 adjusted by nearby safe places and hazards
        boolean isDaylight = (hour >= 6 && hour < 19);
        double lightingScore = isDaylight ? 100.0 : 60.0;
        if (!isDaylight) {
            // Nighttime: increase score if near well-lit safe places (e.g. shops, hospitals, police)
            if (safePlacesList != null && !safePlacesList.isEmpty()) {
                double minDistanceM = Double.MAX_VALUE;
                for (GeoPoint sp : safePlacesList) {
                    if (sp != null) {
                        double d = distance(point.getLatitude(), point.getLongitude(), sp.getLatitude(), sp.getLongitude());
                        if (d < minDistanceM) {
                            minDistanceM = d;
                        }
                    }
                }
                if (minDistanceM <= 300.0) {
                    lightingScore += 30.0 * (1.0 - (minDistanceM / 300.0));
                }
            }
            // Decrease score if there are nearby community reports highlighting lighting hazards
            if (incidentReports != null) {
                for (CommunityReport report : incidentReports) {
                    if (report != null && report.getLocation() != null) {
                        double d = distance(point.getLatitude(), point.getLongitude(), report.getLocation().getLatitude(), report.getLocation().getLongitude());
                        if (d <= 200.0 && "hazard".equals(report.getType())) {
                            String desc = report.getDescription() != null ? report.getDescription().toLowerCase() : "";
                            if (desc.contains("light") || desc.contains("dark") || desc.contains("lamp") || desc.contains("bulb") || desc.contains("visibility")) {
                                lightingScore = Math.max(10.0, lightingScore - 30.0);
                            }
                        }
                    }
                }
            }
        } else {
            // Even in daytime, let's vary it slightly based on safe places to reflect infrastructure quality
            if (safePlacesList != null && !safePlacesList.isEmpty()) {
                int countNear = 0;
                for (GeoPoint sp : safePlacesList) {
                    if (sp != null && distance(point.getLatitude(), point.getLongitude(), sp.getLatitude(), sp.getLongitude()) <= 300.0) {
                        countNear++;
                    }
                }
                lightingScore = 90.0 + Math.min(10.0, countNear * 2.0);
            }
        }

        // 3. CrowdScore (Weight: 0.15)
        // Time-of-day base adjusted by local POI (safe places) density as proxy for foot-traffic
        double baseCrowd = getCrowdScore();
        int activePoisNear = 0;
        if (safePlacesList != null) {
            for (GeoPoint sp : safePlacesList) {
                if (sp != null && distance(point.getLatitude(), point.getLongitude(), sp.getLatitude(), sp.getLongitude()) <= 300.0) {
                    activePoisNear++;
                }
            }
        }
        double crowdAdj = -20.0 + Math.min(40.0, activePoisNear * 8.0);
        double crowdScore = Math.max(10.0, Math.min(100.0, baseCrowd + crowdAdj));

        // 4. EmergencyAccessScore (Weight: 0.15)
        // Distance decay function to nearest police/hospital: 100 at 0m down to 0 at 2km (2000m)
        double emergencyAccessScore = 30.0; // fallback if POIs unavailable
        if (emergencyPoiList != null && !emergencyPoiList.isEmpty()) {
            double minDistanceMeters = Double.MAX_VALUE;
            for (GeoPoint poi : emergencyPoiList) {
                if (poi != null) {
                    double distVal = distance(point.getLatitude(), point.getLongitude(), poi.getLatitude(), poi.getLongitude());
                    if (distVal < minDistanceMeters) {
                        minDistanceMeters = distVal;
                    }
                }
            }
            if (minDistanceMeters <= 2000.0) {
                emergencyAccessScore = 100.0 * (1.0 - (minDistanceMeters / 2000.0));
            } else {
                emergencyAccessScore = 0.0;
            }
        }

        // 5. SafePlacesScore (Weight: 0.10)
        // Count of safe places (shops, public buildings, monuments) within 300m buffer
        double safePlacesScore = 40.0;
        if (safePlacesList != null && !safePlacesList.isEmpty()) {
            int safeCount = 0;
            for (GeoPoint sp : safePlacesList) {
                if (sp != null) {
                    double distVal = distance(point.getLatitude(), point.getLongitude(), sp.getLatitude(), sp.getLongitude());
                    if (distVal <= 300.0) {
                        safeCount++;
                    }
                }
            }
            safePlacesScore = Math.min(100.0, safeCount * 25.0);
        }

        // 6. TimeOfDayScore (Weight: 0.10)
        // Time of day lookup table
        double timeOfDayScore = getTimeOfDayScore();

        // Weighted sum calculation:
        // 0.30*Crime + 0.20*Lighting + 0.15*Crowd + 0.15*Emergency + 0.10*SafePlaces + 0.10*TimeOfDay
        double totalScore = (0.30 * crimeScore)
                          + (0.20 * lightingScore)
                          + (0.15 * crowdScore)
                          + (0.15 * emergencyAccessScore)
                          + (0.10 * safePlacesScore)
                          + (0.10 * timeOfDayScore);

        totalScore = Math.max(0.0, Math.min(100.0, totalScore));
        SegmentSafetyResult res = new SegmentSafetyResult(totalScore, crimeScore, lightingScore, crowdScore, emergencyAccessScore, safePlacesScore, timeOfDayScore);
        segmentScoreCache.put(cacheKey, new CacheEntry(res, System.currentTimeMillis()));

        return res;
    }

    /**
     * Compute distance-weighted average safety score for an entire route.
     */
    public int computeRouteSafetyScore(List<GeoPoint> routePoints, List<GeoPoint> emergencyPoiList, List<GeoPoint> safePlacesList, List<CommunityReport> incidentReports) {
        if (routePoints == null || routePoints.size() < 2) {
            return 75; // Default neutral score
        }

        double totalWeightedScore = 0.0;
        double totalDistance = 0.0;

        for (int i = 0; i < routePoints.size() - 1; i++) {
            GeoPoint p1 = routePoints.get(i);
            GeoPoint p2 = routePoints.get(i + 1);

            double segDist = Math.max(1.0, distance(p1.getLatitude(), p1.getLongitude(), p2.getLatitude(), p2.getLongitude()));

            GeoPoint midPoint = new GeoPoint((p1.getLatitude() + p2.getLatitude()) / 2.0, (p1.getLongitude() + p2.getLongitude()) / 2.0);
            SegmentSafetyResult result = computePointScore(midPoint, emergencyPoiList, safePlacesList, incidentReports);

            totalWeightedScore += (result.totalScore * segDist);
            totalDistance += segDist;
        }

        if (totalDistance <= 0) return 75;
        double finalScore = totalWeightedScore / totalDistance;
        return (int) Math.round(Math.max(0.0, Math.min(100.0, finalScore)));
    }

    /**
     * Time-of-day score lookup:
     * - 06:00 - 20:00: 90 (Daylight & high ambient activity)
     * - 20:00 - 22:00: 60 (Evening / dusk transition)
     * - 22:00 - 06:00: 30 (Late night hours with lower visibility and reduced presence)
     */
    public static double getTimeOfDayScore() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hour >= 6 && hour < 20) {
            return 90.0;
        } else if (hour >= 20 && hour < 22) {
            return 60.0;
        } else {
            return 30.0;
        }
    }

    /**
     * CrowdScore proxy based on time of day.
     */
    public static double getCrowdScore() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hour >= 8 && hour < 19) {
            return 85.0; // Daytime high foot-traffic
        } else if (hour >= 19 && hour < 22) {
            return 60.0; // Evening moderate foot-traffic
        } else if (hour >= 6 && hour < 8) {
            return 70.0; // Early morning
        } else {
            return 35.0; // Late night low foot-traffic
        }
    }

    public static double distance(double lat1, double lon1, double lat2, double lon2) {
        final int R = 6371000; // Earth radius in meters
        double latDistance = Math.toRadians(lat2 - lat1);
        double lonDistance = Math.toRadians(lon2 - lon1);
        double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return R * c;
    }
}
