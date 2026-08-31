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
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Helper to query accessibility data (wheelchair, kerbs, steps) along a route corridor.
 */
public class AccessibilityOverpassFilter {

    public interface AccessibilityListener {
        void onAccessibilityAnalyzed(boolean isVerified, String disclaimer);
        void onError(String error);
    }

    private final OkHttpClient client = new OkHttpClient();

    public void analyzeRouteAccessibility(List<GeoPoint> routePoints, AccessibilityListener listener) {
        if (routePoints == null || routePoints.isEmpty()) {
            listener.onAccessibilityAnalyzed(false, "No route data available.");
            return;
        }

        // Sampling points along the route (Start, 25%, Mid, 75%, End) to represent segments
        List<GeoPoint> samplePoints = new ArrayList<>();
        samplePoints.add(routePoints.get(0));
        samplePoints.add(routePoints.get(routePoints.size() / 4));
        samplePoints.add(routePoints.get(routePoints.size() / 2));
        samplePoints.add(routePoints.get(3 * routePoints.size() / 4));
        samplePoints.add(routePoints.get(routePoints.size() - 1));

        StringBuilder queryBuilder = new StringBuilder("[out:json][timeout:15];(");
        for (GeoPoint p : samplePoints) {
            queryBuilder.append("node[\"wheelchair\"](around:30,")
                    .append(p.getLatitude()).append(",").append(p.getLongitude()).append(");");
            queryBuilder.append("node[\"kerb\"](around:30,")
                    .append(p.getLatitude()).append(",").append(p.getLongitude()).append(");");
            queryBuilder.append("node[\"highway\"=\"steps\"](around:30,")
                    .append(p.getLatitude()).append(",").append(p.getLongitude()).append(");");
        }
        queryBuilder.append(");out body;");

        String url = Constants.OVERPASS_API_URL + "?data=" + queryBuilder.toString();
        Request request = new Request.Builder().url(url).build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                new Handler(Looper.getMainLooper()).post(() -> listener.onError(e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (!response.isSuccessful()) {
                    new Handler(Looper.getMainLooper()).post(() -> listener.onError("Overpass server error"));
                    return;
                }

                try {
                    String body = response.body().string();
                    JSONObject json = new JSONObject(body);
                    JSONArray elements = json.getJSONArray("elements");

                    int segmentsCovered = 0;
                    // Check how many of our 5 sampled areas have at least one accessibility tag
                    for (GeoPoint p : samplePoints) {
                        boolean foundNearby = false;
                        for (int i = 0; i < elements.length(); i++) {
                            JSONObject node = elements.getJSONObject(i);
                            double dist = calculateDistance(p.getLatitude(), p.getLongitude(), 
                                    node.getDouble("lat"), node.getDouble("lon"));
                            if (dist <= 35) { // 30m buffer + small margin
                                foundNearby = true;
                                break;
                            }
                        }
                        if (foundNearby) segmentsCovered++;
                    }

                    // Threshold: > 60% coverage (at least 4 out of 5 areas for "Verified")
                    // Actually 3/5 is 60%. Let's say 4/5 is "Verified".
                    final boolean isVerified = segmentsCovered >= 4;
                    final String disclaimer = isVerified ? "" : "Limited data available for this path.";

                    new Handler(Looper.getMainLooper()).post(() -> 
                            listener.onAccessibilityAnalyzed(isVerified, disclaimer));

                } catch (Exception e) {
                    new Handler(Looper.getMainLooper()).post(() -> listener.onError("Analysis failed"));
                }
            }
        });
    }

    private double calculateDistance(double lat1, double lon1, double lat2, double lon2) {
        float[] results = new float[1];
        android.location.Location.distanceBetween(lat1, lon1, lat2, lon2, results);
        return results[0];
    }
}
