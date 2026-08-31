package com.example.saferoute;

import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.util.GeoPoint;
import java.util.ArrayList;
import java.util.List;

public class DefaultRoutingProvider implements RoutingProvider {
    private final RouteHelper routeHelper;

    public DefaultRoutingProvider() {
        this.routeHelper = new RouteHelper();
    }

    @Override
    public void calculateRoutes(GeoPoint origin, GeoPoint destination, RouteCallback callback) {
        routeHelper.getBackendRoutes(origin, destination, new RouteHelper.BackendRouteListener() {
            @Override
            public void onBackendRoutesFound(JSONObject result) {
                try {
                    List<List<GeoPoint>> routes = new ArrayList<>();
                    List<Double> distances = new ArrayList<>();
                    List<Double> durations = new ArrayList<>();
                    List<List<RouteStep>> allSteps = new ArrayList<>();

                    String[] keys = {"safest", "fastest", "balanced"};
                    for (String key : keys) {
                        if (!result.has(key) || result.isNull(key)) continue;
                        JSONObject route = result.getJSONObject(key);
                        
                        // Parse geometry
                        JSONObject geometry = route.getJSONObject("geometry");
                        JSONArray coords = geometry.getJSONArray("coordinates");
                        List<GeoPoint> points = new ArrayList<>();
                        for (int j = 0; j < coords.length(); j++) {
                            JSONArray coord = coords.getJSONArray(j);
                            points.add(new GeoPoint(coord.getDouble(1), coord.getDouble(0)));
                        }
                        
                        // Parse steps if available
                        List<RouteStep> routeSteps = new ArrayList<>();
                        if (route.has("legs")) {
                            JSONArray legs = route.getJSONArray("legs");
                            for (int l = 0; l < legs.length(); l++) {
                                if (legs.getJSONObject(l).has("steps")) {
                                    JSONArray stepsArr = legs.getJSONObject(l).getJSONArray("steps");
                                    for (int s = 0; s < stepsArr.length(); s++) {
                                        JSONObject sObj = stepsArr.getJSONObject(s);
                                        String instr = sObj.getJSONObject("maneuver").optString("instruction");
                                        double dist = sObj.optDouble("distance", 0);
                                        String type = sObj.getJSONObject("maneuver").optString("type");
                                        JSONArray loc = sObj.getJSONObject("maneuver").optJSONArray("location");
                                        GeoPoint gp = (loc != null) ? new GeoPoint(loc.getDouble(1), loc.getDouble(0)) : null;
                                        if (!instr.isEmpty()) routeSteps.add(new RouteStep(instr, dist, type, gp));
                                    }
                                }
                            }
                        }

                        routes.add(points);
                        distances.add(route.getDouble("distance_m"));
                        durations.add(route.getDouble("duration_s"));
                        allSteps.add(routeSteps);
                    }
                    
                    if (routes.isEmpty()) {
                        fallbackToOSRM(origin, destination, callback);
                    } else {
                        callback.onSuccess(routes, distances, durations, allSteps, result.toString());
                    }
                } catch (Exception e) {
                    fallbackToOSRM(origin, destination, callback);
                }
            }

            @Override
            public void onBackendError(String error) {
                fallbackToOSRM(origin, destination, callback);
            }
        });
    }

    private void fallbackToOSRM(GeoPoint origin, GeoPoint destination, RouteCallback callback) {
        routeHelper.getFootRoute(origin, destination, new RouteHelper.RouteStepListener() {
            @Override
            public void onRoutesFound(List<List<GeoPoint>> routes, List<Double> distances, List<Double> durations, List<List<RouteStep>> steps) {
                callback.onSuccess(routes, distances, durations, steps, "{}");
            }

            @Override
            public void onRouteError(String error) {
                callback.onFailure(new Exception(error));
            }
        });
    }
}
