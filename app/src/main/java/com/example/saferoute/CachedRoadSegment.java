package com.example.saferoute;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.List;

@Entity(tableName = "cached_road_segments")
public class CachedRoadSegment {
    @PrimaryKey
    public int id;
    public String hasSidewalk;
    public double isolationScore;
    public double nightLightRadiance;

    // Day Profile
    public double dayScore;
    public double dayLighting;
    public double dayCrowd;
    public double dayCrime;
    public double dayRoadStructure;

    // Night Profile
    public double nightScore;
    public double nightLighting;
    public double nightCrowd;
    public double nightCrime;
    public double nightRoadStructure;

    // Semicolon-separated longitude,latitude pairs: "lon1,lat1;lon2,lat2;..."
    public String coordsString;
    public long lastSyncedAt;

    public CachedRoadSegment() {}

    public List<GeoPoint> getPoints() {
        List<GeoPoint> points = new ArrayList<>();
        if (coordsString == null || coordsString.trim().isEmpty()) return points;
        try {
            String[] pairs = coordsString.split(";");
            for (String pair : pairs) {
                String[] parts = pair.split(",");
                if (parts.length >= 2) {
                    double lon = Double.parseDouble(parts[0]);
                    double lat = Double.parseDouble(parts[1]);
                    points.add(new GeoPoint(lat, lon));
                }
            }
        } catch (Exception ignored) {}
        return points;
    }

    public void setPoints(List<GeoPoint> points) {
        if (points == null || points.isEmpty()) {
            this.coordsString = "";
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < points.size(); i++) {
            GeoPoint gp = points.get(i);
            sb.append(gp.getLongitude()).append(",").append(gp.getLatitude());
            if (i < points.size() - 1) sb.append(";");
        }
        this.coordsString = sb.toString();
    }
}
