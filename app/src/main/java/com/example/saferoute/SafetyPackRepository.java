package com.example.saferoute;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.List;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class SafetyPackRepository {

    private static SafetyPackRepository INSTANCE;
    private final SafetyCacheDb db;
    private final OkHttpClient client;

    private SafetyPackRepository(Context context) {
        this.db = SafetyCacheDb.getInstance(context);
        this.client = new OkHttpClient();
    }

    public static synchronized SafetyPackRepository getInstance(Context context) {
        if (INSTANCE == null) {
            INSTANCE = new SafetyPackRepository(context);
        }
        return INSTANCE;
    }

    public boolean downloadPack(String bbox) {
        String url = Constants.BACKEND_BASE_URL + "/packs/export?bbox=" + bbox;
        Request request = new Request.Builder().url(url).build();
        try (Response response = client.newCall(request).execute()) {
            if (response.isSuccessful() && response.body() != null) {
                String responseData = response.body().string();
                JSONArray jsonArray = new JSONArray(responseData);
                List<CachedRoadSegment> segmentList = new ArrayList<>();
                long now = System.currentTimeMillis();

                for (int i = 0; i < jsonArray.length(); i++) {
                    JSONObject obj = jsonArray.getJSONObject(i);
                    CachedRoadSegment segment = new CachedRoadSegment();
                    segment.id = obj.getInt("id");
                    segment.hasSidewalk = obj.optString("has_sidewalk", "unknown");
                    segment.isolationScore = obj.optDouble("isolation_score", 0.0);
                    segment.nightLightRadiance = obj.optDouble("night_light_radiance", 0.0);

                    JSONObject day = obj.getJSONObject("day");
                    segment.dayScore = day.getDouble("score");
                    segment.dayLighting = day.getDouble("lighting");
                    segment.dayCrowd = day.getDouble("crowd");
                    segment.dayCrime = day.getDouble("crime");
                    segment.dayRoadStructure = day.getDouble("road_structure");

                    JSONObject night = obj.getJSONObject("night");
                    segment.nightScore = night.getDouble("score");
                    segment.nightLighting = night.getDouble("lighting");
                    segment.nightCrowd = night.getDouble("crowd");
                    segment.nightCrime = night.getDouble("crime");
                    segment.nightRoadStructure = night.getDouble("road_structure");

                    JSONArray coords = obj.getJSONArray("coords");
                    List<GeoPoint> points = new ArrayList<>();
                    for (int j = 0; j < coords.length(); j++) {
                        JSONArray c = coords.getJSONArray(j);
                        points.add(new GeoPoint(c.getDouble(1), c.getDouble(0)));
                    }
                    segment.setPoints(points);
                    segment.lastSyncedAt = now;

                    segmentList.add(segment);
                }

                // Clear older segments and update cache
                db.cachedRoadSegmentDao().clearAll();
                db.cachedRoadSegmentDao().insertAll(segmentList);
                return true;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return false;
    }
}
