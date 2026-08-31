package com.example.saferoute;

import org.osmdroid.util.GeoPoint;

/**
 * Model class for a single turn-by-turn navigation step.
 */
public class RouteStep {
    public String instruction;
    public double distanceMeters;
    public String maneuverType;
    public GeoPoint location;

    public RouteStep(String instruction, double distanceMeters, String maneuverType) {
        this.instruction = instruction;
        this.distanceMeters = distanceMeters;
        this.maneuverType = maneuverType;
        this.location = null;
    }

    public RouteStep(String instruction, double distanceMeters, String maneuverType, GeoPoint location) {
        this.instruction = instruction;
        this.distanceMeters = distanceMeters;
        this.maneuverType = maneuverType;
        this.location = location;
    }
}

