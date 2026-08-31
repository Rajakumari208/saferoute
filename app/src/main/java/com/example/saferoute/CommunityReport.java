package com.example.saferoute;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.GeoPoint;
import java.util.ArrayList;
import java.util.List;

public class CommunityReport {
    private String reportId;
    private String uid;
    private GeoPoint location;
    private String type; // "incident" | "safe_passage" | "hazard"
    private String description;
    private Timestamp createdAt;
    private int confirmedCount;
    private List<String> confirmedByUids;
    private String photoUrl;

    private double confidence = 0.5;
    private String verificationState = "Submitted";
    private int disputeCount = 0;
    private double distanceM = 0.0;

    public CommunityReport() {
        // Required for Firestore
    }

    public CommunityReport(String reportId, String uid, GeoPoint location, String type, String description, Timestamp createdAt) {
        this.reportId = reportId;
        this.uid = uid;
        this.location = location;
        this.type = type;
        this.description = description;
        this.createdAt = createdAt;
        this.confirmedCount = 0;
        this.confirmedByUids = new ArrayList<>();
        this.photoUrl = null;
    }

    public CommunityReport(String reportId, String uid, GeoPoint location, String type, String description, Timestamp createdAt, String photoUrl) {
        this.reportId = reportId;
        this.uid = uid;
        this.location = location;
        this.type = type;
        this.description = description;
        this.createdAt = createdAt;
        this.confirmedCount = 0;
        this.confirmedByUids = new ArrayList<>();
        this.photoUrl = photoUrl;
    }

    // Getters and Seters
    public String getReportId() { return reportId; }
    public void setReportId(String reportId) { this.reportId = reportId; }
    public String getUid() { return uid; }
    public void setUid(String uid) { this.uid = uid; }
    public GeoPoint getLocation() { return location; }
    public void setLocation(GeoPoint location) { this.location = location; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(Timestamp createdAt) { this.createdAt = createdAt; }
    public int getConfirmedCount() { return confirmedCount; }
    public void setConfirmedCount(int confirmedCount) { this.confirmedCount = confirmedCount; }
    public List<String> getConfirmedByUids() { return confirmedByUids; }
    public void setConfirmedByUids(List<String> confirmedByUids) { this.confirmedByUids = confirmedByUids; }
    public String getPhotoUrl() { return photoUrl; }
    public void setPhotoUrl(String photoUrl) { this.photoUrl = photoUrl; }

    public double getConfidence() { return confidence; }
    public void setConfidence(double confidence) { this.confidence = confidence; }
    public String getVerificationState() { return verificationState; }
    public void setVerificationState(String verificationState) { this.verificationState = verificationState; }
    public int getDisputeCount() { return disputeCount; }
    public void setDisputeCount(int disputeCount) { this.disputeCount = disputeCount; }
    public double getDistanceM() { return distanceM; }
    public void setDistanceM(double distanceM) { this.distanceM = distanceM; }
}

