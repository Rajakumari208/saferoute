package com.example.saferoute;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "cached_circle_reports")
public class CachedCircleReport {
    @PrimaryKey
    @NonNull
    public String reportId;
    public String uid;
    public double latitude;
    public double longitude;
    public String type;
    public String description;
    public long createdAt;
    public int confirmedCount;
    public String photoUrl;

    public CachedCircleReport() {
        this.reportId = "";
    }
}
