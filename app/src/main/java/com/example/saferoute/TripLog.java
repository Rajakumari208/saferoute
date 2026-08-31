package com.example.saferoute;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "trip_logs")
public class TripLog {
    @PrimaryKey(autoGenerate = true)
    public int id;
    public String date;
    public String startName;
    public String destName;
    public int durationMinutes;
    public boolean sosTriggered;
    public boolean checkInTriggered;
    public int safetyScore;
    
    // New fields for extended history
    public String nearbyAlerts; // Comma-separated or JSON summary of alert descriptions
    public int highRiskSegmentsPassed;
    public String riskSummary; // "Passed through 2 high-risk zones" etc.
    public double distanceKm;
    public String routeUsed;

    public TripLog() {}

    @androidx.room.Ignore
    public TripLog(String date, String startName, String destName, int durationMinutes, boolean sosTriggered) {
        this.date = date;
        this.startName = startName;
        this.destName = destName;
        this.durationMinutes = durationMinutes;
        this.sosTriggered = sosTriggered;
    }
}
