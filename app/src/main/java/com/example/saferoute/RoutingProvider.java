package com.example.saferoute;

import org.osmdroid.util.GeoPoint;
import java.util.List;

public interface RoutingProvider {
    interface RouteCallback {
        void onSuccess(List<List<GeoPoint>> routes, List<Double> distances, List<Double> durations, List<List<RouteStep>> steps, String rawResponse);
        void onFailure(Throwable t);
    }
    void calculateRoutes(GeoPoint origin, GeoPoint destination, RouteCallback callback);
}
