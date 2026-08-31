package com.example.saferoute;

import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.util.GeoPoint;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class OverpassSafeHavenProvider implements SafeHavenProvider {
    private static final String TAG = "OverpassProvider";
    private static final long CACHE_TTL_MS = 600_000L; // 10 minutes session cache
    private static final int MAX_CACHE_SIZE = 50;

    private final OkHttpClient client;

    private static class CacheEntry {
        final List<SafetyScorer.SafeHavenPoint> points;
        final long timestampMs;

        CacheEntry(List<SafetyScorer.SafeHavenPoint> points) {
            this.points = points;
            this.timestampMs = System.currentTimeMillis();
        }

        boolean isExpired(long ttlMs) {
            return (System.currentTimeMillis() - timestampMs) > ttlMs;
        }
    }

    // Thread-safe ConcurrentHashMap with TTL and LRU eviction
    private static final ConcurrentHashMap<String, CacheEntry> sessionCache = new ConcurrentHashMap<>();

    public OverpassSafeHavenProvider() {
        this.client = SafeRouteApplication.getHttpClient();
    }

    public static void clearCache() {
        sessionCache.clear();
    }

    @Override
    public void queryNearbySafeHavens(GeoPoint center, double radiusMeters, SafeHavenCallback callback) {
        String cacheKey = String.format(java.util.Locale.US, "%.4f,%.4f,%.0f", 
                center.getLatitude(), center.getLongitude(), radiusMeters);

        CacheEntry cached = sessionCache.get(cacheKey);
        if (cached != null) {
            if (!cached.isExpired(CACHE_TTL_MS)) {
                Log.d(TAG, "Returning valid cached POIs for " + cacheKey);
                callback.onSuccess(cached.points);
                return;
            } else {
                sessionCache.remove(cacheKey); // Remove expired entry
            }
        }

        // LRU Eviction & expired entries cleanup
        if (sessionCache.size() >= MAX_CACHE_SIZE) {
            cleanUpExpiredOrOldestCache();
        }

        String query = "[out:json][timeout:25];(" +
                "nwr[\"amenity\"~\"hospital|clinic\"](around:" + radiusMeters + "," + center.getLatitude() + "," + center.getLongitude() + ");" +
                "nwr[\"healthcare\"~\"hospital|clinic\"](around:" + radiusMeters + "," + center.getLatitude() + "," + center.getLongitude() + ");" +
                "nwr[\"amenity\"=\"police\"](around:" + radiusMeters + "," + center.getLatitude() + "," + center.getLongitude() + ");" +
                "nwr[\"government\"=\"public_safety\"](around:" + radiusMeters + "," + center.getLatitude() + "," + center.getLongitude() + ");" +
                "nwr[\"tourism\"~\"hotel|guest_house|hostel|motel\"](around:" + radiusMeters + "," + center.getLatitude() + "," + center.getLongitude() + ");" +
                "nwr[\"tourism\"~\"attraction|museum|viewpoint|gallery|theme_park\"](around:" + radiusMeters + "," + center.getLatitude() + "," + center.getLongitude() + ");" +
                "nwr[\"historic\"](around:" + radiusMeters + "," + center.getLatitude() + "," + center.getLongitude() + ");" +
                "nwr[\"leisure\"=\"park\"](around:" + radiusMeters + "," + center.getLatitude() + "," + center.getLongitude() + ");" +
                "nwr[\"shop\"~\"pharmacy|convenience\"](around:" + radiusMeters + "," + center.getLatitude() + "," + center.getLongitude() + ");" +
                ");out center 80;";

        String encodedQuery;
        try {
            encodedQuery = URLEncoder.encode(query, "UTF-8");
        } catch (Exception e) {
            encodedQuery = query;
        }

        String baseUrl = Constants.OVERPASS_API_URL;
        if (Constants.BACKEND_BASE_URL != null && !Constants.BACKEND_BASE_URL.trim().isEmpty()) {
            baseUrl = Constants.BACKEND_BASE_URL.endsWith("/") ? Constants.BACKEND_BASE_URL + "overpass" : Constants.BACKEND_BASE_URL + "/overpass";
        }

        String url = baseUrl + "?data=" + encodedQuery;
        Request request = new Request.Builder().url(url).header("User-Agent", "SafeRoute/1.0 (Android)").build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e(TAG, "Overpass request failed", e);
                new Handler(Looper.getMainLooper()).post(() -> callback.onFailure(e));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String responseData = response.body().string();
                        JSONObject json = new JSONObject(responseData);
                        JSONArray elements = json.getJSONArray("elements");
                        List<SafetyScorer.SafeHavenPoint> points = new ArrayList<>();
                        for (int i = 0; i < elements.length(); i++) {
                            JSONObject obj = elements.getJSONObject(i);
                            double lat = obj.has("lat") ? obj.getDouble("lat") : (obj.has("center") ? obj.getJSONObject("center").getDouble("lat") : 0.0);
                            double lon = obj.has("lon") ? obj.getDouble("lon") : (obj.has("center") ? obj.getJSONObject("center").getDouble("lon") : 0.0);
                            if (lat == 0.0 && lon == 0.0) continue;
                            
                            JSONObject tags = obj.optJSONObject("tags");
                            String type = "generic";
                            String name = "Safe Point";
                            if (tags != null) {
                                if (tags.has("amenity")) type = tags.getString("amenity");
                                else if (tags.has("healthcare")) type = tags.getString("healthcare");
                                else if (tags.has("tourism")) type = tags.getString("tourism");
                                else if (tags.has("historic")) type = tags.getString("historic");
                                else if (tags.has("shop")) type = tags.getString("shop");
                                
                                name = tags.optString("name", type.toUpperCase());
                            }

                            // Deduplicate POIs within 30m distance or identical name
                            boolean isDuplicate = false;
                            for (SafetyScorer.SafeHavenPoint existing : points) {
                                float[] dist = new float[1];
                                Location.distanceBetween(existing.getLatitude(), existing.getLongitude(), lat, lon, dist);
                                boolean nameMatch = name != null && name.equalsIgnoreCase(existing.getName());
                                if (dist[0] < 30.0 || (nameMatch && dist[0] < 150.0)) {
                                    isDuplicate = true;
                                    break;
                                }
                            }
                            if (!isDuplicate) {
                                points.add(new SafetyScorer.SafeHavenPoint(lat, lon, type, name));
                            }
                        }
                        
                        sessionCache.put(cacheKey, new CacheEntry(points));
                        new Handler(Looper.getMainLooper()).post(() -> callback.onSuccess(points));
                    } catch (Exception e) {
                        Log.e(TAG, "Error parsing Overpass JSON", e);
                        new Handler(Looper.getMainLooper()).post(() -> callback.onFailure(e));
                    }
                } else {
                    new Handler(Looper.getMainLooper()).post(() -> callback.onFailure(new IOException("Overpass API HTTP Error: " + response.code())));
                }
            }
        });
    }

    private static synchronized void cleanUpExpiredOrOldestCache() {
        Iterator<Map.Entry<String, CacheEntry>> iterator = sessionCache.entrySet().iterator();
        String oldestKey = null;
        long oldestTime = Long.MAX_VALUE;

        while (iterator.hasNext()) {
            Map.Entry<String, CacheEntry> entry = iterator.next();
            if (entry.getValue().isExpired(CACHE_TTL_MS)) {
                iterator.remove();
            } else if (entry.getValue().timestampMs < oldestTime) {
                oldestTime = entry.getValue().timestampMs;
                oldestKey = entry.getKey();
            }
        }

        if (sessionCache.size() >= MAX_CACHE_SIZE && oldestKey != null) {
            sessionCache.remove(oldestKey);
        }
    }
}
