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
 * Helper to fetch landmarks (tourism, historic, leisure) near a route corridor using Overpass API.
 */
public class TouristPOIHelper {

    public interface TouristPOIListener {
        void onLandmarksFound(List<Landmark> landmarks);
        void onSearchError(String error);
    }

    public static class Landmark {
        public String name;
        public GeoPoint location;

        public Landmark(String name, GeoPoint location) {
            this.name = name;
            this.location = location;
        }
    }

    private final OkHttpClient client = new OkHttpClient();

    public void findLandmarksAlongRoute(List<GeoPoint> routePoints, TouristPOIListener listener) {
        if (routePoints == null || routePoints.size() < 2) {
            listener.onLandmarksFound(new ArrayList<>());
            return;
        }

        // Sample route points to build the query to avoid massive URLs (start, mid, end)
        GeoPoint start = routePoints.get(0);
        GeoPoint mid = routePoints.get(routePoints.size() / 2);
        GeoPoint end = routePoints.get(routePoints.size() - 1);

        String query = "[out:json][timeout:10];" +
                "(" +
                "node[\"tourism\"](around:150," + start.getLatitude() + "," + start.getLongitude() + ");" +
                "node[\"historic\"](around:150," + start.getLatitude() + "," + start.getLongitude() + ");" +
                "node[\"leisure\"=\"park\"](around:150," + start.getLatitude() + "," + start.getLongitude() + ");" +
                "node[\"tourism\"](around:150," + mid.getLatitude() + "," + mid.getLongitude() + ");" +
                "node[\"historic\"](around:150," + mid.getLatitude() + "," + mid.getLongitude() + ");" +
                "node[\"leisure\"=\"park\"](around:150," + mid.getLatitude() + "," + mid.getLongitude() + ");" +
                "node[\"tourism\"](around:150," + end.getLatitude() + "," + end.getLongitude() + ");" +
                "node[\"historic\"](around:150," + end.getLatitude() + "," + end.getLongitude() + ");" +
                "node[\"leisure\"=\"park\"](around:150," + end.getLatitude() + "," + end.getLongitude() + ");" +
                ");" +
                "out body 8;"; // Cap at 8

        String url = Constants.OVERPASS_API_URL + "?data=" + query;

        Request request = new Request.Builder().url(url).build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                new Handler(Looper.getMainLooper()).post(() -> listener.onSearchError(e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseData = response.body().string();
                        JSONObject json = new JSONObject(responseData);
                        JSONArray elements = json.getJSONArray("elements");
                        
                        List<Landmark> landmarks = new ArrayList<>();
                        for (int i = 0; i < elements.length(); i++) {
                            JSONObject obj = elements.getJSONObject(i);
                            String name = obj.optJSONObject("tags") != null ? 
                                    obj.getJSONObject("tags").optString("name", "Unknown Landmark") : "Landmark";
                            double lat = obj.getDouble("lat");
                            double lon = obj.getDouble("lon");
                            landmarks.add(new Landmark(name, new GeoPoint(lat, lon)));
                        }
                        new Handler(Looper.getMainLooper()).post(() -> listener.onLandmarksFound(landmarks));
                    } catch (Exception e) {
                        new Handler(Looper.getMainLooper()).post(() -> listener.onSearchError("Parse error"));
                    }
                } else {
                    new Handler(Looper.getMainLooper()).post(() -> listener.onSearchError("Server error"));
                }
            }
        });
    }
}
