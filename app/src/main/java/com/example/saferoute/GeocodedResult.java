package com.example.saferoute;

public class GeocodedResult {
    public String displayName;
    public double lat;
    public double lon;

    public GeocodedResult(String displayName, double lat, double lon) {
        this.displayName = displayName;
        this.lat = lat;
        this.lon = lon;
    }
}
