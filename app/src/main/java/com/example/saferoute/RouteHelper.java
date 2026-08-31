package com.example.saferoute;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.util.GeoPoint;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * COMPONENT 3 Helper: RouteHelper
 * This class interacts with the OSRM public server to fetch walking/driving routes.
 */
public class RouteHelper {

    // Existing interface for driving routes (used by MapActivity)
    public interface MultiRouteListener {
        void onRoutesFound(List<List<GeoPoint>> routes, List<Double> distances, List<Double> durations, List<List<String>> steps);
        void onRouteError(String error);
    }

    // New interface for foot routes with rich step details
    public interface RouteStepListener {
        void onRoutesFound(List<List<GeoPoint>> routes, List<Double> distances, List<Double> durations, List<List<RouteStep>> steps);
        void onRouteError(String error);
    }

    public interface BackendRouteListener {
        void onBackendRoutesFound(JSONObject result);
        void onBackendError(String error);
    }

    private final OkHttpClient client = new OkHttpClient();
    private static final MediaType JSON_TYPE = MediaType.get("application/json; charset=utf-8");

    /**
     * Calls the SafeRoute FastAPI backend to compare routes with advanced safety scoring.
     */
    public void getBackendRoutes(GeoPoint origin, GeoPoint dest, BackendRouteListener listener) {
        if (origin.getLatitude() < -90.0 || origin.getLatitude() > 90.0 ||
                origin.getLongitude() < -180.0 || origin.getLongitude() > 180.0 ||
                dest.getLatitude() < -90.0 || dest.getLatitude() > 90.0 ||
                dest.getLongitude() < -180.0 || dest.getLongitude() > 180.0) {
            listener.onBackendError("Invalid coordinate values: bounds exceeded");
            return;
        }

        com.google.firebase.auth.FirebaseUser user = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            listener.onBackendError("User not authenticated");
            return;
        }

        user.getIdToken(true).addOnSuccessListener(tokenResult -> {
            String token = tokenResult.getToken();
            try {
                JSONObject jsonBody = new JSONObject();
                JSONObject originJson = new JSONObject();
                originJson.put("lat", origin.getLatitude());
                originJson.put("lon", origin.getLongitude());
                
                JSONObject destJson = new JSONObject();
                destJson.put("lat", dest.getLatitude());
                destJson.put("lon", dest.getLongitude());

                jsonBody.put("origin", originJson);
                jsonBody.put("destination", destJson);

                RequestBody body = RequestBody.create(jsonBody.toString(), JSON_TYPE);
                Request request = new Request.Builder()
                        .url(Constants.BACKEND_COMPARE_URL)
                        .post(body)
                        .addHeader("Authorization", "Bearer " + token)
                        .build();

                client.newCall(request).enqueue(new Callback() {
                    @Override
                    public void onFailure(Call call, IOException e) {
                        new Handler(Looper.getMainLooper()).post(() -> listener.onBackendError(e.getMessage()));
                    }

                    @Override
                    public void onResponse(Call call, Response response) throws IOException {
                        if (response.isSuccessful() && response.body() != null) {
                            try {
                                String responseData = response.body().string();
                                JSONObject result = new JSONObject(responseData);
                                new Handler(Looper.getMainLooper()).post(() -> listener.onBackendRoutesFound(result));
                            } catch (Exception e) {
                                new Handler(Looper.getMainLooper()).post(() -> listener.onBackendError("Parse: " + e.getMessage()));
                            }
                        } else {
                            new Handler(Looper.getMainLooper()).post(() -> listener.onBackendError("Backend Error: " + response.code()));
                        }
                    }
                });
            } catch (Exception e) {
                listener.onBackendError("Setup: " + e.getMessage());
            }
        }).addOnFailureListener(e -> listener.onBackendError("Auth: " + e.getMessage()));
    }

    // Existing method used by MapActivity
    public void getRoutes(GeoPoint start, GeoPoint dest, String profileUrl, MultiRouteListener listener) {
        String url = profileUrl + start.getLongitude() + "," + start.getLatitude() + ";" 
                + dest.getLongitude() + "," + dest.getLatitude() + "?overview=full&geometries=geojson&alternatives=true&steps=true";

        Request request = new Request.Builder().url(url).build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                new Handler(Looper.getMainLooper()).post(() -> listener.onRouteError("Network: " + e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseData = response.body().string();
                        JSONObject json = new JSONObject(responseData);
                        JSONArray routesArray = json.getJSONArray("routes");
                        
                        List<List<GeoPoint>> allRoutePoints = new ArrayList<>();
                        List<Double> distances = new ArrayList<>();
                        List<Double> durations = new ArrayList<>();
                        List<List<String>> allSteps = new ArrayList<>();

                        for (int i = 0; i < routesArray.length(); i++) {
                            JSONObject routeObj = routesArray.getJSONObject(i);
                            distances.add(routeObj.getDouble("distance"));
                            durations.add(routeObj.getDouble("duration"));
                            
                            JSONObject geometry = routeObj.getJSONObject("geometry");
                            JSONArray coordinates = geometry.getJSONArray("coordinates");
                            List<GeoPoint> points = new ArrayList<>();
                            for (int j = 0; j < coordinates.length(); j++) {
                                JSONArray coord = coordinates.getJSONArray(j);
                                points.add(new GeoPoint(coord.getDouble(1), coord.getDouble(0)));
                            }
                            allRoutePoints.add(points);

                            List<String> routeSteps = new ArrayList<>();
                            JSONArray legs = routeObj.getJSONArray("legs");
                            for (int l = 0; l < legs.length(); l++) {
                                JSONArray steps = legs.getJSONObject(l).getJSONArray("steps");
                                for (int s = 0; s < steps.length(); s++) {
                                    JSONObject step = steps.getJSONObject(s);
                                    String instruction = step.getJSONObject("maneuver").optString("instruction");
                                    if (!instruction.isEmpty()) routeSteps.add(instruction);
                                }
                            }
                            allSteps.add(routeSteps);
                        }
                        
                        new Handler(Looper.getMainLooper()).post(() -> 
                            listener.onRoutesFound(allRoutePoints, distances, durations, allSteps));
                            
                    } catch (Exception e) {
                        new Handler(Looper.getMainLooper()).post(() -> listener.onRouteError("Parse: " + e.getMessage()));
                    }
                } else {
                    new Handler(Looper.getMainLooper()).post(() -> listener.onRouteError("OSRM Server Error"));
                }
            }
        });
    }

    /**
     * New method for foot routes, parsing steps into RouteStep models.
     */
    public void getFootRoute(GeoPoint start, GeoPoint dest, RouteStepListener listener) {
        String url = Constants.OSRM_FOOT_URL + start.getLongitude() + "," + start.getLatitude() + ";" 
                + dest.getLongitude() + "," + dest.getLatitude() + "?overview=full&geometries=geojson&alternatives=true&steps=true";

        Request request = new Request.Builder().url(url).build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                new Handler(Looper.getMainLooper()).post(() -> listener.onRouteError("Network: " + e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseData = response.body().string();
                        JSONObject json = new JSONObject(responseData);
                        JSONArray routesArray = json.getJSONArray("routes");
                        
                        List<List<GeoPoint>> allRoutePoints = new ArrayList<>();
                        List<Double> distances = new ArrayList<>();
                        List<Double> durations = new ArrayList<>();
                        List<List<RouteStep>> allSteps = new ArrayList<>();

                        for (int i = 0; i < routesArray.length(); i++) {
                            JSONObject routeObj = routesArray.getJSONObject(i);
                            distances.add(routeObj.getDouble("distance"));
                            durations.add(routeObj.getDouble("duration"));
                            
                            JSONObject geometry = routeObj.getJSONObject("geometry");
                            JSONArray coordinates = geometry.getJSONArray("coordinates");
                            List<GeoPoint> points = new ArrayList<>();
                            for (int j = 0; j < coordinates.length(); j++) {
                                JSONArray coord = coordinates.getJSONArray(j);
                                points.add(new GeoPoint(coord.getDouble(1), coord.getDouble(0)));
                            }
                            allRoutePoints.add(points);

                            List<RouteStep> routeSteps = new ArrayList<>();
                            JSONArray legs = routeObj.getJSONArray("legs");
                            for (int l = 0; l < legs.length(); l++) {
                                JSONArray steps = legs.getJSONObject(l).getJSONArray("steps");
                                for (int s = 0; s < steps.length(); s++) {
                                    JSONObject step = steps.getJSONObject(s);
                                    String instruction = step.getJSONObject("maneuver").optString("instruction");
                                    double distance = step.optDouble("distance", 0);
                                    String type = step.getJSONObject("maneuver").optString("type");
                                    
                                    JSONArray locArr = step.getJSONObject("maneuver").optJSONArray("location");
                                    GeoPoint stepLoc = null;
                                    if (locArr != null && locArr.length() >= 2) {
                                        stepLoc = new GeoPoint(locArr.getDouble(1), locArr.getDouble(0));
                                    }
                                    
                                    if (!instruction.isEmpty()) {
                                        routeSteps.add(new RouteStep(instruction, distance, type, stepLoc));
                                    }
                                }
                            }
                            allSteps.add(routeSteps);
                        }
                        
                        new Handler(Looper.getMainLooper()).post(() -> 
                            listener.onRoutesFound(allRoutePoints, distances, durations, allSteps));
                            
                    } catch (Exception e) {
                        new Handler(Looper.getMainLooper()).post(() -> listener.onRouteError("Parse: " + e.getMessage()));
                    }
                } else {
                    new Handler(Looper.getMainLooper()).post(() -> listener.onRouteError("OSRM Server Error"));
                }
            }
        });
    }
}
