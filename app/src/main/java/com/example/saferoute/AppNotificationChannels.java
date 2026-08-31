package com.example.saferoute;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Build;
import androidx.core.app.NotificationCompat;

/**
 * Centralized Manager for SafeRoute System Notification Channels.
 * Ensures consistent, granular channel management in Android System Settings.
 */
public class AppNotificationChannels {

    public static final String CHANNEL_SOS = "saferoute_channel_sos";
    public static final String CHANNEL_CHECKIN = "saferoute_channel_checkin";
    public static final String CHANNEL_SAFETY_ALERTS = "saferoute_channel_safety_alerts";
    public static final String CHANNEL_COMMUNITY = "saferoute_channel_community";

    public static void initChannels(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;

            // 1. Emergency & SOS Protection (High Priority / Heads-Up)
            NotificationChannel sosChannel = new NotificationChannel(
                    CHANNEL_SOS,
                    "Emergency & SOS Protection",
                    NotificationManager.IMPORTANCE_HIGH
            );
            sosChannel.setDescription("High priority notifications for active SOS triggers and emergency alerts.");
            sosChannel.enableVibration(true);

            // 2. Auto Check-In & Safety Escalation (High Priority / Heads-Up)
            NotificationChannel checkinChannel = new NotificationChannel(
                    CHANNEL_CHECKIN,
                    "Auto Check-In & Safety Escalation",
                    NotificationManager.IMPORTANCE_HIGH
            );
            checkinChannel.setDescription("Prompts and emergency contact escalation for unconfirmed silence during trips.");
            checkinChannel.enableVibration(true);

            // 3. Safety Score & Route Deviation Alerts (Normal Priority)
            NotificationChannel safetyAlertsChannel = new NotificationChannel(
                    CHANNEL_SAFETY_ALERTS,
                    "Safety Score & Route Deviation Alerts",
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            safetyAlertsChannel.setDescription("Alerts when safety score drops or user strays from recommended safe paths.");

            // 4. Community & Circle Updates (Normal Priority)
            NotificationChannel communityChannel = new NotificationChannel(
                    CHANNEL_COMMUNITY,
                    "Community & Circle Connection Updates",
                    NotificationManager.IMPORTANCE_DEFAULT
            );
            communityChannel.setDescription("Updates on circle contact connections and community reports.");

            nm.createNotificationChannel(sosChannel);
            nm.createNotificationChannel(checkinChannel);
            nm.createNotificationChannel(safetyAlertsChannel);
            nm.createNotificationChannel(communityChannel);
        }
    }

    public static void postSystemNotification(Context context, String channelId, int notificationId, String title, String message, PendingIntent intent) {
        if (context == null) return;
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.baseline_security_24)
                .setContentTitle(title)
                .setContentText(message)
                .setAutoCancel(true)
                .setPriority(CHANNEL_SOS.equals(channelId) || CHANNEL_CHECKIN.equals(channelId) ?
                        NotificationCompat.PRIORITY_HIGH : NotificationCompat.PRIORITY_DEFAULT);

        if (intent != null) {
            builder.setContentIntent(intent);
        }

        nm.notify(notificationId, builder.build());
    }
}
