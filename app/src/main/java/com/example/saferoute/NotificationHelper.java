package com.example.saferoute;

import android.util.Log;

import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

public class NotificationHelper {

    public static void postNotification(String type, String message) {
        postNotification(null, type, message);
    }

    public static void postNotification(android.content.Context context, String type, String message) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid != null) {
            Map<String, Object> data = new HashMap<>();
            data.put("type", type != null ? type : "alert");
            data.put("message", message);
            data.put("timestamp", Timestamp.now());
            data.put("read", false);

            FirebaseFirestore.getInstance().collection("Users").document(uid).collection("Notifications")
                    .add(data)
                    .addOnFailureListener(e -> Log.e("NotificationHelper", "Error posting notification: " + e.getMessage()));
        }

        if (context != null) {
            android.content.SharedPreferences prefs = context.getSharedPreferences(Constants.PREF_NAME, android.content.Context.MODE_PRIVATE);
            boolean notificationsEnabled = prefs.getBoolean("notificationsEnabled", true);
            if (!notificationsEnabled && !"sos".equalsIgnoreCase(type)) {
                Log.d("NotificationHelper", "System notification suppressed per user preference (notificationsEnabled=false)");
                return;
            }

            String channelId = AppNotificationChannels.CHANNEL_SAFETY_ALERTS;
            String title = "SafeRoute Alert";

            if ("sos".equalsIgnoreCase(type)) {
                channelId = AppNotificationChannels.CHANNEL_SOS;
                title = "🚨 Emergency SOS Alert";
            } else if ("checkin".equalsIgnoreCase(type) || "unconfirmed_checkin".equalsIgnoreCase(type)) {
                channelId = AppNotificationChannels.CHANNEL_CHECKIN;
                title = "🚨 Auto Check-In Alert";
            } else if ("community".equalsIgnoreCase(type) || "circle".equalsIgnoreCase(type)) {
                channelId = AppNotificationChannels.CHANNEL_COMMUNITY;
                title = "SafeRoute Community Update";
            } else if ("safety_alert".equalsIgnoreCase(type) || "alert".equalsIgnoreCase(type)) {
                channelId = AppNotificationChannels.CHANNEL_SAFETY_ALERTS;
                title = "⚠️ Safety Score Alert";
            }

            int notifId = (int) (System.currentTimeMillis() % 100000);
            AppNotificationChannels.postSystemNotification(context, channelId, notifId, title, message, null);
        }
    }
}
