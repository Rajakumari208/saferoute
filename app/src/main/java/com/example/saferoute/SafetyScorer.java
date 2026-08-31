package com.example.saferoute;

import android.content.Context;
import android.location.Location;
import org.osmdroid.util.GeoPoint;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public class SafetyScorer {

    public static class RouteMetadata {
        public List<GeoPoint> points;
        public double distance; // meters
        public double duration; // seconds

        public RouteMetadata(List<GeoPoint> points, double distance, double duration) {
            this.points = points;
            this.distance = distance;
            this.duration = duration;
        }
    }

    public static class SegmentScoreOffline {
        public double finalScore;
        public double lightingNorm;
        public double crowdNorm;
        public double crimeNorm;

        public SegmentScoreOffline(double finalScore, double lightingNorm, double crowdNorm, double crimeNorm) {
            this.finalScore = finalScore;
            this.lightingNorm = lightingNorm;
            this.crowdNorm = crowdNorm;
            this.crimeNorm = crimeNorm;
        }
    }

    public static class SafeHavenPoint extends GeoPoint {
        private final String type;
        private final String name;
        private final boolean isOpenNow;
        private final String operatingHours;
        private final boolean isWheelchairAccessible;
        private final boolean isVerified;
        private final String emergencyNote;

        public SafeHavenPoint(double latitude, double longitude, String type, String name) {
            this(latitude, longitude, type, name, true, "24/7", true, true, getEmergencyNoteForType(type));
        }

        public SafeHavenPoint(double latitude, double longitude, String type, String name, boolean isOpenNow, String operatingHours, boolean isWheelchairAccessible, boolean isVerified, String emergencyNote) {
            super(latitude, longitude);
            this.type = type != null ? type : "generic";
            this.name = name != null ? name : "Safe Point";
            this.isOpenNow = isOpenNow;
            this.operatingHours = operatingHours != null ? operatingHours : "Standard Hours";
            this.isWheelchairAccessible = isWheelchairAccessible;
            this.isVerified = isVerified;
            this.emergencyNote = emergencyNote != null ? emergencyNote : getEmergencyNoteForType(this.type);
        }

        public SafeHavenPoint(GeoPoint other, String type, String name) {
            this(other.getLatitude(), other.getLongitude(), type, name, true, "24/7", true, true, getEmergencyNoteForType(type));
        }

        public String getType() { return type; }
        public String getName() { return name; }
        public boolean isOpenNow() { return isOpenNow; }
        public String getOperatingHours() { return operatingHours; }
        public boolean isWheelchairAccessible() { return isWheelchairAccessible; }
        public boolean isVerified() { return isVerified; }
        public String getEmergencyNote() { return emergencyNote; }

        public static String getEmergencyNoteForType(String type) {
            if ("police".equalsIgnoreCase(type)) return "🚨 24/7 Law Enforcement & Immediate Physical Refuge";
            if ("hospital".equalsIgnoreCase(type)) return "🏥 24/7 Medical Care & Safe Haven Center";
            if ("pharmacy".equalsIgnoreCase(type)) return "💊 First-Aid Supplies & Daytime Assistance";
            if ("fire_station".equalsIgnoreCase(type)) return "👨‍🚒 24/7 Emergency Personnel Station";
            return "🛡️ Verified Community Shelter Point";
        }
    }

    public static class SafetyScoreResult {
        public int score;
        public double lighting;
        public double crowd;
        public double crime;
        public double roadStructure;
        public boolean insufficientData;
        public double confidence;
        public long dataTimestamp;
        public List<String> reasons;

        public SafetyScoreResult(int score, double lighting, double crowd, double crime, double roadStructure, boolean insufficientData) {
            this.score = score;
            this.lighting = lighting;
            this.crowd = crowd;
            this.crime = crime;
            this.roadStructure = roadStructure;
            this.insufficientData = insufficientData;
            this.confidence = 0.85;
            this.dataTimestamp = System.currentTimeMillis();
            this.reasons = new ArrayList<>();
        }

        public SafetyScoreResult(int score, double lighting, double crowd, double crime, double roadStructure, boolean insufficientData, double confidence, long dataTimestamp, List<String> reasons) {
            this.score = score;
            this.lighting = lighting;
            this.crowd = crowd;
            this.crime = crime;
            this.roadStructure = roadStructure;
            this.insufficientData = insufficientData;
            this.confidence = confidence;
            this.dataTimestamp = dataTimestamp;
            this.reasons = reasons != null ? reasons : new ArrayList<>();
        }
    }

    public SafetyScoreResult scorePoint(Context context, GeoPoint point, List<GeoPoint> safePoints, List<CommunityReport> recentReports) {
        List<GeoPoint> singlePointList = new ArrayList<>();
        singlePointList.add(point);
        singlePointList.add(new GeoPoint(point.getLatitude() + 0.0001, point.getLongitude() + 0.0001));
        RouteMetadata route = new RouteMetadata(singlePointList, 10, 1);
        return calculateScore(route, safePoints, recentReports);
    }

    /**
     * Calculates offline score with backward compatibility.
     */
    public SafetyScoreResult calculateScore(RouteMetadata route, List<GeoPoint> safePoints) {
        return calculateScore(route, safePoints, new ArrayList<>());
    }

    /**
     * Calculates a dynamic safety score (0-100) aligned with backend logic.
     * [OFFLINE FALLBACK] This method is used when the backend routing service is unreachable.
     */
    public SafetyScoreResult calculateScore(RouteMetadata route, List<GeoPoint> safePoints, List<CommunityReport> recentReports) {
        if (route == null || route.points == null || route.points.isEmpty()) {
            return new SafetyScoreResult(-1, 0, 0, 0, 0, true, 0.3, System.currentTimeMillis(), new ArrayList<>());
        }

        // Delegate to standalone SafetyScoreEngine weighted formula
        int baseScore = SafetyScoreEngine.getInstance().computeRouteSafetyScore(route.points, safePoints, safePoints, recentReports);

        // Apply Safe Haven Proximity Bonus to full route score (FIX D)
        double totalBonus = 0.0;
        if (!route.points.isEmpty()) {
            for (GeoPoint p : route.points) {
                totalBonus += calculateSafeHavenBonus(p, safePoints);
            }
            totalBonus = totalBonus / route.points.size(); // Average bonus across route
        }
        
        int score = (int) Math.min(100, baseScore + (totalBonus * 100));

        double sumLighting = 0.0;
        double sumCrowd = 0.0;
        double sumCrime = 0.0;
        double sumRoad = 0.0;
        int ptCount = route.points.size();

        for (GeoPoint p : route.points) {
            SafetyScoreEngine.SegmentSafetyResult res = SafetyScoreEngine.getInstance().computePointScore(p, safePoints, safePoints, recentReports);
            sumLighting += res.lightingScore;
            sumCrowd += res.crowdScore;
            sumCrime += (100.0 - res.crimeScore);
            double roadScore = (res.emergencyAccessScore + res.safePlacesScore) / 2.0;
            sumRoad += roadScore;
        }

        double avgLighting = (sumLighting / ptCount) / 100.0;
        double avgCrowd = (sumCrowd / ptCount) / 100.0;
        double avgCrime = (sumCrime / ptCount) / 100.0;
        double avgRoad = (sumRoad / ptCount) / 100.0;

        // Calculate confidence for live query
        double confidence = 0.85;
        if (recentReports == null || recentReports.isEmpty()) {
            confidence -= 0.05;
        }
        if (safePoints != null && safePoints.size() > 5) {
            confidence += 0.05;
        }
        confidence = Math.max(0.3, Math.min(0.98, confidence));

        // Generate explainable reasons list
        List<String> reasons = new ArrayList<>();
        if (avgLighting > 0.7) reasons.add("• Better lighting on segments");
        else if (avgLighting < 0.4) reasons.add("• Poorly-lit segments detected");
        if (avgCrowd > 0.7) reasons.add("• High pedestrian activity");
        if (1.0 - avgCrime > 0.7) reasons.add("• Fewer recent incidents");
        if (safePoints != null && !safePoints.isEmpty()) {
            reasons.add("• Near verified safe havens");
        }

        return new SafetyScoreResult(score, avgLighting, avgCrowd, avgCrime, avgRoad, false, confidence, System.currentTimeMillis(), reasons);
    }

    public List<SegmentScoreOffline> calculateSegmentsOffline(List<GeoPoint> points, List<GeoPoint> safePoints, List<CommunityReport> recentReports) {
        List<SegmentScoreOffline> results = new ArrayList<>();
        if (points == null || points.isEmpty()) return results;

        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        boolean isNight = (hour >= 20 || hour <= 6);

        // Weights summing to 1.0
        double wLighting = isNight ? 0.35 : 0.15;
        double wCrowd = isNight ? 0.20 : 0.40;
        double wRoad = isNight ? 0.15 : 0.20;
        double wCrime = isNight ? 0.30 : 0.25;

        int step = Math.max(1, points.size() / 15);
        for (int i = 0; i < points.size(); i += step) {
            GeoPoint rp = points.get(i);

            // 1. Lighting factor (Normalized to 0.0-1.0 range FIX C)
            double lightingMin = wLighting * (isNight ? 0.2 : 1.0);
            double lightingRaw = isNight ? 2.0 : 10.0;
            for (GeoPoint sp : safePoints) {
                double distVal = distance(rp.getLatitude(), rp.getLongitude(), sp.getLatitude(), sp.getLongitude());
                if (distVal < 200) {
                    lightingRaw += 2.0;
                }
            }
            double lightingNorm = isNight ? Math.min(1.0, (lightingRaw - 2.0) / 8.0) : 1.0;

            // 2. Crowd factor (Normalized to 0.0-1.0 range FIX C)
            double crowdRaw = isNight ? 1.0 : 6.0;
            for (GeoPoint sp : safePoints) {
                double distVal = distance(rp.getLatitude(), rp.getLongitude(), sp.getLatitude(), sp.getLongitude());
                if (distVal < 250) {
                    crowdRaw += 1.5;
                }
            }
            double crowdNorm = isNight ? Math.min(1.0, (crowdRaw - 1.0) / 9.0) : Math.min(1.0, (crowdRaw - 6.0) / 4.0);

            // 3. Crime factor
            double crimeRaw = 0.0;
            if (recentReports != null) {
                long now = System.currentTimeMillis();
                for (CommunityReport report : recentReports) {
                    double distVal = distance(rp.getLatitude(), rp.getLongitude(),
                            report.getLocation().getLatitude(), report.getLocation().getLongitude());
                    if (distVal < 200) {
                        long ageMs = now - report.getCreatedAt().toDate().getTime();
                        double ageHours = ageMs / (3600000.0);
                        double decay = Math.max(0.0, 1.0 - (ageHours / 48.0));

                        if ("incident".equals(report.getType())) {
                            crimeRaw += 8.0 * decay;
                        } else if ("hazard".equals(report.getType())) {
                            crimeRaw += 4.0 * decay;
                        } else if ("safe_passage".equals(report.getType())) {
                            crimeRaw -= 5.0 * decay;
                        }
                    }
                }
            }
            double crimeNorm = Math.max(-0.5, Math.min(1.0, crimeRaw / 16.0));

            // Invert crime norm to represent safety (0.0 = high risk, 1.0 = zero risk)
            double crimeSafety = Math.max(0.0, Math.min(1.0, 1.0 - crimeNorm));
            double rsNorm = 0.5; // Neutral road safety value for live calculation (FIX C: was 0.8 floor)

            // Segment score formula with weights summing to 1.0
            double rawFinalScore = (wLighting * lightingNorm) + (wCrowd * crowdNorm) + (wRoad * rsNorm) + (wCrime * crimeSafety);
            
            // Normalize sum to 0-1 range (FIX C: theory min was wRoad*0.5 + wCrime*0 + wLighting*0 + wCrowd*0)
            // Weight wRoad is 0.15-0.20. Theoretical floor is now ~0.1.
            double finalScore = Math.max(0.0, (rawFinalScore - 0.1) / 0.9);

            // Safe Haven Proximity Bonus per segment (FIX D: extracted to reusable method)
            double safeHavenBonus = calculateSafeHavenBonus(rp, safePoints);

            finalScore += safeHavenBonus;
            double finalScoreClamped = Math.max(0.0, Math.min(1.0, finalScore));

            results.add(new SegmentScoreOffline(finalScoreClamped, lightingNorm, crowdNorm, crimeNorm));
        }

        return results;
    }

    private double calculateSafeHavenBonus(GeoPoint point, List<GeoPoint> safePoints) {
        double safeHavenBonus = 0.0;
        if (safePoints != null) {
            for (GeoPoint sp : safePoints) {
                double distVal = distance(point.getLatitude(), point.getLongitude(), sp.getLatitude(), sp.getLongitude());
                if (distVal < 200) { // within 200m
                    String type = "generic";
                    if (sp instanceof SafeHavenPoint) {
                        type = ((SafeHavenPoint) sp).getType();
                    }
                    if ("police".equals(type)) {
                        safeHavenBonus += 0.08;
                    } else if ("hospital".equals(type)) {
                        safeHavenBonus += 0.07;
                    } else {
                        safeHavenBonus += 0.05;
                    }
                }
            }
        }
        return Math.min(0.15, safeHavenBonus);
    }

    /**
     * Calculates score from Room local cached segments and community reports.
     * [OFFLINE FALLBACK] Core logic for offline mode using locally cached safety packs.
     */
    public SafetyScoreResult calculateScoreOfflineRoom(Context context, RouteMetadata route) {
        SafetyCacheDb cacheDb = SafetyCacheDb.getInstance(context);
        List<CachedRoadSegment> cachedSegments = cacheDb.cachedRoadSegmentDao().getAll();

        if (cachedSegments.isEmpty()) {
            // When Room database has no data, return score = -1, insufficientData = true
            return new SafetyScoreResult(-1, 0, 0, 0, 0, true, 0.3, System.currentTimeMillis(), new ArrayList<>());
        }

        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        boolean isNight = (hour >= 20 || hour <= 6);

        List<Double> segmentScores = new ArrayList<>();
        double sumLighting = 0.0;
        double sumCrowd = 0.0;
        double sumCrime = 0.0;
        double sumRoad = 0.0;
        int matchedCount = 0;
        int step = Math.max(1, route.points.size() / 15);

        for (int i = 0; i < route.points.size(); i += step) {
            GeoPoint rp = route.points.get(i);
            CachedRoadSegment nearest = findNearestCachedSegment(rp, cachedSegments, 120); // 120m search tolerance
            if (nearest != null) {
                segmentScores.add(isNight ? nearest.nightScore : nearest.dayScore);
                sumLighting += isNight ? nearest.nightLighting : nearest.dayLighting;
                sumCrowd += isNight ? nearest.nightCrowd : nearest.dayCrowd;
                sumCrime += isNight ? nearest.nightCrime : nearest.dayCrime;
                sumRoad += isNight ? nearest.nightRoadStructure : nearest.dayRoadStructure;
                matchedCount++;
            } else {
                segmentScores.add(0.5); // moderate default fallback
                sumLighting += 0.5;
                sumCrowd += 0.5;
                sumCrime += 0.5;
                sumRoad += 0.5;
            }
        }

        if (segmentScores.isEmpty() || matchedCount == 0) {
            return new SafetyScoreResult(-1, 0, 0, 0, 0, true, 0.3, System.currentTimeMillis(), new ArrayList<>());
        }

        double minScore = 1.0;
        double sumScore = 0.0;
        int dangerCount = 0;

        for (double s : segmentScores) {
            if (s < minScore) minScore = s;
            sumScore += s;
            if (s < 0.4) dangerCount++;
        }

        double avgScore = sumScore / segmentScores.size();
        double aggregate = (minScore * 0.6) + (avgScore * 0.4);

        if (((double) dangerCount / segmentScores.size()) > 0.2) {
            aggregate *= 0.8;
        }

        int score = Math.max(0, Math.min(100, (int) Math.round(aggregate * 100)));
        double avgLighting = sumLighting / segmentScores.size();
        double avgCrowd = sumCrowd / segmentScores.size();
        double avgCrime = sumCrime / segmentScores.size();
        double avgRoad = sumRoad / segmentScores.size();

        // Calculate offline Room confidence with decay
        double matchedRatio = (double) matchedCount / segmentScores.size();
        long lastSync = getLastSyncedTimestamp(context);
        double freshnessPenalty = 0.0;
        if (lastSync > 0) {
            long ageMs = System.currentTimeMillis() - lastSync;
            double ageMins = ageMs / 60000.0;
            if (ageMins > 30) {
                freshnessPenalty = Math.min(0.35, (ageMins - 30) * 0.005);
            }
        } else {
            freshnessPenalty = 0.30;
        }
        double confidence = Math.max(0.30, 0.65 + (0.15 * matchedRatio) - freshnessPenalty);

        List<String> reasons = new ArrayList<>();
        if (avgLighting > 0.7) reasons.add("• Cached: Well-lit segments");
        if (avgCrowd > 0.7) reasons.add("• Cached: Active pedestrian zones");
        if (1.0 - avgCrime > 0.7) reasons.add("• Cached: Low crime areas");
        reasons.add("• Offline Safety Estimate");

        return new SafetyScoreResult(score, avgLighting, avgCrowd, avgCrime, avgRoad, false, confidence, lastSync, reasons);
    }

    private CachedRoadSegment findNearestCachedSegment(GeoPoint point, List<CachedRoadSegment> cachedSegments, double maxDistanceMeters) {
        CachedRoadSegment nearest = null;
        double minDistance = maxDistanceMeters;
        for (CachedRoadSegment seg : cachedSegments) {
            List<GeoPoint> segPoints = seg.getPoints();
            for (GeoPoint sp : segPoints) {
                double distVal = distance(point.getLatitude(), point.getLongitude(), sp.getLatitude(), sp.getLongitude());
                if (distVal < minDistance) {
                    minDistance = distVal;
                    nearest = seg;
                }
            }
        }
        return nearest;
    }

    public long getLastSyncedTimestamp(Context context) {
        try {
            return SafetyCacheDb.getInstance(context).cachedRoadSegmentDao().getMaxLastSyncedAt();
        } catch (Exception e) {
            return 0;
        }
    }

    private static double distance(double lat1, double lon1, double lat2, double lon2) {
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
