// Updated SafeHaven model with address field
package com.example.saferoute;

import org.osmdroid.util.GeoPoint;

public class SafeHaven {
    public String title;
    public String type;
    public GeoPoint location;
    public String address;

    public SafeHaven(String title, String type, GeoPoint location, String address) {
        this.title = title;
        this.type = type;
        this.location = location;
        this.address = address;
    }

    public SafeHaven(String title, String type, GeoPoint location) {
        this(title, type, location, "Nearby Location");
    }
}
