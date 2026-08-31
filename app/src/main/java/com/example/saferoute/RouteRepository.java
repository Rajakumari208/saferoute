package com.example.saferoute;

import org.osmdroid.util.GeoPoint;

public class RouteRepository {
    private final RoutingProvider routingProvider;

    public RouteRepository(RoutingProvider routingProvider) {
        this.routingProvider = routingProvider;
    }

    public void calculateRoutes(GeoPoint origin, GeoPoint destination, RoutingProvider.RouteCallback callback) {
        routingProvider.calculateRoutes(origin, destination, callback);
    }
}
