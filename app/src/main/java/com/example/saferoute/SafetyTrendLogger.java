package com.example.saferoute;

import android.content.Context;
import android.content.SharedPreferences;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * SafetyTrendLogger: Manages historical safety score data in SharedPreferences.
 */
public class SafetyTrendLogger {
    private static final String PREF_NAME = "SafeRoutePrefs";
    private static final String LOG_KEY = "safety_trend_logs";
    private static final int MAX_ENTRIES = 200;

    public static class TrendEntry {
        public String routeHash;
        public int hourOfDay;
        public int score;
        public long timestamp;

        public TrendEntry(String routeHash, int hourOfDay, int score, long timestamp) {
            this.routeHash = routeHash;
            this.hourOfDay = hourOfDay;
            this.score = score;
            this.timestamp = timestamp;
        }
    }

    /**
     * Logs a safety score for a specific route.
     */
    public static void logScore(Context context, String routeHash, int score) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Gson gson = new Gson();
        
        String json = prefs.getString(LOG_KEY, "[]");
        Type type = new TypeToken<ArrayList<TrendEntry>>() {}.getType();
        ArrayList<TrendEntry> logs = gson.fromJson(json, type);

        int currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        logs.add(new TrendEntry(routeHash, currentHour, score, System.currentTimeMillis()));

        // Cap entries to ~200
        while (logs.size() > MAX_ENTRIES) {
            logs.remove(0);
        }

        prefs.edit().putString(LOG_KEY, gson.toJson(logs)).apply();
    }

    /**
     * Returns a trend forecast string if a significant safety drop is detected.
     */
    public static String getHourlyAverage(Context context, String routeHash) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Gson gson = new Gson();
        
        String json = prefs.getString(LOG_KEY, "[]");
        Type type = new TypeToken<ArrayList<TrendEntry>>() {}.getType();
        ArrayList<TrendEntry> logs = gson.fromJson(json, type);

        // Group by hour for this route
        Map<Integer, List<Integer>> hourlyBuckets = new HashMap<>();
        for (TrendEntry entry : logs) {
            if (routeHash.equals(entry.routeHash)) {
                if (!hourlyBuckets.containsKey(entry.hourOfDay)) {
                    hourlyBuckets.put(entry.hourOfDay, new ArrayList<>());
                }
                hourlyBuckets.get(entry.hourOfDay).add(entry.score);
            }
        }

        if (hourlyBuckets.size() < 2) return null;

        // Calculate averages
        double[] averages = new double[24];
        boolean[] hasData = new boolean[24];
        for (Map.Entry<Integer, List<Integer>> entry : hourlyBuckets.entrySet()) {
            int hour = entry.getKey();
            double sum = 0;
            for (int s : entry.getValue()) sum += s;
            averages[hour] = sum / entry.getValue().size();
            hasData[hour] = true;
        }

        // Detect >= 15 point drop between adjacent windows
        for (int h = 0; h < 23; h++) {
            if (hasData[h] && hasData[h+1]) {
                double drop = averages[h] - averages[h+1];
                if (drop >= 15) {
                    return "Safety typically drops after " + formatHour(h + 1) + " on this route.";
                }
            }
        }

        return null;
    }

    private static String formatHour(int hour) {
        if (hour == 0) return "12 AM";
        if (hour == 12) return "12 PM";
        return (hour > 12) ? (hour - 12) + " PM" : hour + " AM";
    }

    /**
     * Returns the average safety score for each of the last 7 days.
     */
    public static List<Float> getLast7DaysAverages(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Gson gson = new Gson();
        String json = prefs.getString(LOG_KEY, "[]");
        Type type = new TypeToken<ArrayList<TrendEntry>>() {}.getType();
        ArrayList<TrendEntry> logs = gson.fromJson(json, type);

        List<Float> dailyAverages = new ArrayList<>();
        long now = System.currentTimeMillis();
        long dayMs = 24 * 60 * 60 * 1000L;

        // Group by day to avoid missing days if multiple trips in one day
        for (int i = 6; i >= 0; i--) {
            long dayStart = now - (i + 1) * dayMs;
            long dayEnd = now - i * dayMs;
            
            int sum = 0;
            int count = 0;
            for (TrendEntry entry : logs) {
                if (entry.timestamp >= dayStart && entry.timestamp < dayEnd) {
                    sum += entry.score;
                    count++;
                }
            }
            
            if (count > 0) {
                dailyAverages.add((float) sum / count);
            }
        }
        return dailyAverages;
    }

    public static class WeeklyStats {
        public float currentWeekAvg;
        public float lastWeekAvg;
        public float percentChange;
        public int totalPoints;

        public WeeklyStats(float currentWeekAvg, float lastWeekAvg, float percentChange, int totalPoints) {
            this.currentWeekAvg = currentWeekAvg;
            this.lastWeekAvg = lastWeekAvg;
            this.percentChange = percentChange;
            this.totalPoints = totalPoints;
        }
    }

    public static WeeklyStats getWeeklyStats(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Gson gson = new Gson();
        String json = prefs.getString(LOG_KEY, "[]");
        Type type = new TypeToken<ArrayList<TrendEntry>>() {}.getType();
        ArrayList<TrendEntry> logs = gson.fromJson(json, type);

        long now = System.currentTimeMillis();
        long weekMs = 7 * 24 * 60 * 60 * 1000L;

        float currentSum = 0;
        int currentCount = 0;
        float lastSum = 0;
        int lastCount = 0;

        for (TrendEntry entry : logs) {
            if (entry.timestamp >= (now - weekMs)) {
                currentSum += entry.score;
                currentCount++;
            } else if (entry.timestamp >= (now - 2 * weekMs)) {
                lastSum += entry.score;
                lastCount++;
            }
        }

        float currentAvg = currentCount > 0 ? currentSum / currentCount : 0;
        float lastAvg = lastCount > 0 ? lastSum / lastCount : 0;
        float change = 0;
        if (lastAvg > 0) {
            change = ((currentAvg - lastAvg) / lastAvg) * 100;
        }

        return new WeeklyStats(currentAvg, lastAvg, change, logs.size());
    }
}
