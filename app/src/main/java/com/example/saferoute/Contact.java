package com.example.saferoute;

public class Contact {
    public String id;
    public String name;
    public String phone;
    public String relationship; // e.g. "Family", "Friend", "Partner", "Other"
    public boolean isPrimary;
    public String photoUri;
    public long lastTestedTimestamp;

    public Contact() {}

    public Contact(String id, String name, String phone) {
        this.id = id;
        this.name = name;
        this.phone = phone;
        this.relationship = "Other";
        this.isPrimary = false;
        this.photoUri = null;
        this.lastTestedTimestamp = 0;
    }

    public Contact(String id, String name, String phone, String relationship, boolean isPrimary, String photoUri, long lastTestedTimestamp) {
        this.id = id;
        this.name = name;
        this.phone = phone;
        this.relationship = relationship;
        this.isPrimary = isPrimary;
        this.photoUri = photoUri;
        this.lastTestedTimestamp = lastTestedTimestamp;
    }
}

