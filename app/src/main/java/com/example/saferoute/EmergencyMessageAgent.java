package com.example.saferoute;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import java.util.Locale;

public class EmergencyMessageAgent {

    public static class JourneyContext {
        public String destinationName;
        public int safetyScore = -1;
        public boolean isRouteDeviated = false;
        public boolean isStationaryAnomaly = false;
        public double etaMinutes = -1;

        public JourneyContext() {}

        public JourneyContext(String dest, int score, boolean deviated, boolean stationary, double eta) {
            this.destinationName = dest;
            this.safetyScore = score;
            this.isRouteDeviated = deviated;
            this.isStationaryAnomaly = stationary;
            this.etaMinutes = eta;
        }
    }

    public static String generateSms(Context context, String userName, String triggerType, double lat, double lng, String tripId, String uid, JourneyContext journey) {
        String mapsLink = String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", lat, lng);
        String companionLink = "saferoute://companion/" + uid + "/" + tripId;

        // Get Battery level
        int batteryPct = getBatteryLevel(context);

        // Build structured event first
        StringBuilder sb = new StringBuilder();
        if ("Shake".equalsIgnoreCase(triggerType)) {
            sb.append("🚨 SafeRoute SOS: ").append(userName).append("'s emergency alert was triggered by shake detection.");
        } else if ("Manual".equalsIgnoreCase(triggerType)) {
            sb.append("🚨 SafeRoute SOS: ").append(userName).append(" may need assistance.");
        } else if ("RouteDeviation".equalsIgnoreCase(triggerType)) {
            sb.append("⚠️ SafeRoute Alert: ").append(userName).append(" has moved significantly away from their planned route.");
        } else if ("Overdue".equalsIgnoreCase(triggerType)) {
            sb.append("⚠️ SafeRoute: ").append(userName).append(" has not confirmed safe arrival after expected arrival time.");
        } else {
            sb.append("🚨 SafeRoute SOS: ").append(userName).append(" needs help.");
        }

        sb.append("\n📍 Location: ").append(mapsLink);
        sb.append("\n📈 Track: ").append(companionLink);

        if (journey != null) {
            if (journey.destinationName != null && !journey.destinationName.isEmpty()) {
                sb.append("\n🏁 Destination: ").append(journey.destinationName);
            }
            if (journey.safetyScore > 0) {
                sb.append("\n🛡️ Safety Score: ").append(journey.safetyScore);
            }
        }

        sb.append("\n🔋 Battery: ").append(batteryPct).append("%");

        return sb.toString();
    }

    private static int getBatteryLevel(Context context) {
        try {
            Intent batteryStatus = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (batteryStatus != null) {
                int level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                return (int) ((level / (float) scale) * 100);
            }
        } catch (Exception ignored) {}
        return 100;
    }
}
