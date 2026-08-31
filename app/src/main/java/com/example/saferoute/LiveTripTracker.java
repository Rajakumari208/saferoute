package com.example.saferoute;

import android.app.Activity;
import android.content.Context;
import android.location.Location;
import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LiveTripTracker {

    private static final String TAG = "LiveTripTracker";
    private static final long WRITE_INTERVAL_MS = 10000; // 10-15 seconds throttle to preserve battery

    private static LiveTripTracker instance;

    private boolean isTrackingActive = false;
    private String currentUserId;
    private String currentTripId;
    private String currentViewerToken;
    private String companionDeepLink;
    private long lastWriteTimeMs = 0;
    private long lastUserInteractionTimeMs = System.currentTimeMillis();
    private Location lastCheckInFixedLocation;
    private long lastSafetyAlertTimeMs = 0;
    private boolean isCheckInPromptShowing = false;
    private android.os.CountDownTimer checkInCountdownTimer;
    private List<Map<String, Object>> cachedEmergencyContacts = new ArrayList<>();

    private Context appContext;

    private LiveTripTracker() {}

    public static synchronized LiveTripTracker getInstance() {
        if (instance == null) {
            instance = new LiveTripTracker();
        }
        return instance;
    }

    public boolean isTrackingActive() {
        return isTrackingActive;
    }

    public String getCurrentTripId() {
        return currentTripId;
    }

    public String getCompanionDeepLink() {
        return companionDeepLink;
    }

    /**
     * Start live-tracking session when navigation starts.
     */
    public void startTrip(Context context, String userId, String tripId, Location initialLocation) {
        if (context != null) {
            this.appContext = context.getApplicationContext();
        }

        if (userId == null || userId.isEmpty()) {
            currentUserId = FirebaseAuth.getInstance().getUid();
        } else {
            currentUserId = userId;
        }

        if (tripId == null || tripId.isEmpty()) {
            currentTripId = "trip_" + System.currentTimeMillis();
        } else {
            currentTripId = tripId;
        }

        if (currentUserId == null) {
            Log.w(TAG, "Cannot start live tracking: No user logged in");
            return;
        }

        isTrackingActive = true;
        lastWriteTimeMs = 0;
        lastUserInteractionTimeMs = System.currentTimeMillis();
        lastCheckInFixedLocation = initialLocation;
        cachedEmergencyContacts.clear();

        // Start connectivity monitoring for trip
        if (appContext != null) {
            TripConnectivityMonitor.getInstance().startMonitoring(appContext, currentUserId, currentTripId);
            if (initialLocation != null) {
                TripConnectivityMonitor.getInstance().updateLastKnownLocation(appContext, initialLocation);
            }
        }

        // Generate signed viewer token & 6-digit short code
        String viewerToken = java.util.UUID.randomUUID().toString().replaceAll("-", "");
        String shortCode = String.format(java.util.Locale.US, "%06d", Math.abs(viewerToken.hashCode()) % 1000000);
        this.currentViewerToken = viewerToken;
        String deepLink = "saferoute://companion/view?token=" + viewerToken;
        this.companionDeepLink = deepLink;

        Map<String, Object> tokenData = new HashMap<>();
        tokenData.put("token", viewerToken);
        tokenData.put("code", shortCode);
        tokenData.put("userId", currentUserId);
        tokenData.put("tripId", currentTripId);
        tokenData.put("status", "ACTIVE");
        tokenData.put("createdAt", FieldValue.serverTimestamp());
        tokenData.put("expiresAt", System.currentTimeMillis() + 86400000L); // 24 hours validity

        FirebaseFirestore.getInstance().collection("viewer_tokens").document(viewerToken)
                .set(tokenData, SetOptions.merge())
                .addOnSuccessListener(aVoid -> Log.d(TAG, "Signed viewer token stored successfully: " + viewerToken))
                .addOnFailureListener(e -> Log.e(TAG, "Failed to store signed viewer token", e));

        FirebaseFirestore.getInstance().collection("viewer_tokens").document(shortCode)
                .set(tokenData, SetOptions.merge())
                .addOnSuccessListener(aVoid -> Log.d(TAG, "Short viewer code stored successfully: " + shortCode))
                .addOnFailureListener(e -> Log.e(TAG, "Failed to store short viewer code", e));

        Map<String, Object> initialData = new HashMap<>();
        initialData.put("userId", currentUserId);
        initialData.put("tripId", currentTripId);
        initialData.put("viewerToken", viewerToken);
        initialData.put("status", "ACTIVE");
        initialData.put("startTime", FieldValue.serverTimestamp());
        initialData.put("companionDeepLink", deepLink);

        if (initialLocation != null) {
            initialData.put("lat", initialLocation.getLatitude());
            initialData.put("lng", initialLocation.getLongitude());
            initialData.put("accuracy", initialLocation.getAccuracy());
            initialData.put("timestamp", FieldValue.serverTimestamp());
        }

        // Auto-send live tracking link SMS to primary emergency contacts on trip start
        if (appContext != null && currentUserId != null) {
            String smsText = "SafeRoute Live Tracking: Safe journey started. Track my live location here: " + deepLink;
            SmsSenderHelper.sendOrQueueSms(appContext, currentUserId, smsText);
        }

        // Retrieve saved emergency contacts list
        new EmergencyContactRepository().getEmergencyContacts(currentUserId, new EmergencyContactRepository.ContactsCallback() {
            @Override
            public void onSuccess(List<Contact> contacts) {
                List<Map<String, Object>> contactMaps = new ArrayList<>();
                if (contacts != null) {
                    for (Contact c : contacts) {
                        Map<String, Object> cm = new HashMap<>();
                        cm.put("id", c.id);
                        cm.put("name", c.name);
                        cm.put("phone", c.phone);
                        cm.put("relationship", c.relationship);
                        cm.put("isPrimary", c.isPrimary);
                        contactMaps.add(cm);
                    }
                }
                cachedEmergencyContacts = contactMaps;
                initialData.put("emergencyContacts", contactMaps);
                writeTripStartToFirestore(initialData);
            }

            @Override
            public void onFailure(Throwable t) {
                Log.w(TAG, "Could not fetch emergency contacts for trip start", t);
                initialData.put("emergencyContacts", new ArrayList<>());
                writeTripStartToFirestore(initialData);
            }
        });
    }

    private void writeTripStartToFirestore(Map<String, Object> data) {
        if (currentUserId == null || currentTripId == null) return;

        FirebaseFirestore db = FirebaseFirestore.getInstance();

        db.collection("active_trips").document(currentUserId)
                .collection("trips").document(currentTripId)
                .set(data, SetOptions.merge())
                .addOnSuccessListener(aVoid -> Log.d(TAG, "Trip start document created successfully in subcollection"))
                .addOnFailureListener(e -> Log.e(TAG, "Error creating trip start document", e));

        db.collection("active_trips").document(currentUserId)
                .set(data, SetOptions.merge())
                .addOnFailureListener(e -> Log.e(TAG, "Error updating active_trips user doc", e));
    }

    private boolean isSosMode = false;
    private boolean isOffRouteMode = false;
    private boolean isAppInBackground = false;

    public void setSosMode(boolean sosMode) {
        this.isSosMode = sosMode;
    }

    public void setOffRouteMode(boolean offRouteMode) {
        this.isOffRouteMode = offRouteMode;
    }

    public void setAppInBackground(boolean appInBackground) {
        this.isAppInBackground = appInBackground;
    }

    public boolean isAppInBackground() {
        return isAppInBackground;
    }

    public long getEffectiveWriteIntervalMs(Context context, Location location) {
        if (isSosMode) {
            return 3000; // 3s write interval for emergency active state
        }
        if (isOffRouteMode) {
            return 5000; // 5s write interval when off-route
        }

        if (context != null) {
            try {
                android.content.IntentFilter ifilter = new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED);
                android.content.Intent batteryStatus = context.registerReceiver(null, ifilter);
                if (batteryStatus != null) {
                    int level = batteryStatus.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                    int scale = batteryStatus.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1);
                    float batteryPct = level * 100 / (float) scale;
                    if (batteryPct < 20.0f) {
                        Log.i(TAG, "Battery low (" + batteryPct + "%): Automatically reducing tracking write frequency to 60s.");
                        return 60000;
                    }
                }
            } catch (Exception ignored) {}
        }

        if (isAppInBackground) {
            return 30000; // 30s background interval for companion tracking to balance battery
        }

        if (location != null && location.hasSpeed() && location.getSpeed() < 0.5f) {
            return 45000; // 45s for stationary / slow movement
        }

        return 6000; // 6s fast adaptive navigation interval while active on screen
    }

    /**
     * Called inside existing location callback while navigation is active.
     * Throttled to write every 10-15 seconds (or 30s if battery < 20%) to minimize battery/network drain.
     */
    public void onLocationUpdated(Location location) {
        if (appContext != null && location != null) {
            TripConnectivityMonitor.getInstance().updateLastKnownLocation(appContext, location);
        }

        if (location != null) {
            if (lastCheckInFixedLocation == null) {
                lastCheckInFixedLocation = location;
                lastUserInteractionTimeMs = System.currentTimeMillis();
            } else {
                double dist = distanceMeters(location.getLatitude(), location.getLongitude(),
                        lastCheckInFixedLocation.getLatitude(), lastCheckInFixedLocation.getLongitude());
                if (dist >= 15.0) { // 15 meters movement threshold
                    lastCheckInFixedLocation = location;
                    lastUserInteractionTimeMs = System.currentTimeMillis();
                    Log.d(TAG, "Significant GPS movement detected (" + String.format(java.util.Locale.US, "%.1fm", dist) + ") -> Auto check-in silence timer reset.");
                }
            }
        }

        if (!isTrackingActive || location == null || currentUserId == null || currentTripId == null) {
            return;
        }

        long effectiveInterval = getEffectiveWriteIntervalMs(appContext, location);
        long now = System.currentTimeMillis();
        if (now - lastWriteTimeMs < effectiveInterval) {
            return; // Throttle based on battery status
        }
        lastWriteTimeMs = now;

        Map<String, Object> locData = new HashMap<>();
        locData.put("lat", location.getLatitude());
        locData.put("lng", location.getLongitude());
        locData.put("accuracy", location.getAccuracy());
        locData.put("timestamp", FieldValue.serverTimestamp());
        locData.put("lastUpdated", FieldValue.serverTimestamp());
        
        if (!cachedEmergencyContacts.isEmpty()) {
            locData.put("emergencyContacts", cachedEmergencyContacts);
        }

        FirebaseFirestore db = FirebaseFirestore.getInstance();

        db.collection("active_trips").document(currentUserId)
                .collection("trips").document(currentTripId)
                .set(locData, SetOptions.merge())
                .addOnFailureListener(e -> Log.e(TAG, "Error updating live location in subcollection", e));

        db.collection("active_trips").document(currentUserId)
                .set(locData, SetOptions.merge());
    }

    /**
     * Called on trip end ("End Trip" button, SOS resolution, or normal arrival).
     * Marks status as "ENDED", records endTime, and halts write loop.
     */
    public void endTrip() {
        if (appContext != null) {
            TripConnectivityMonitor.getInstance().stopMonitoring(appContext);
        }

        if (!isTrackingActive) return;
        isTrackingActive = false;

        if (currentUserId == null || currentTripId == null) return;

        Map<String, Object> endData = new HashMap<>();
        endData.put("status", "ENDED");
        endData.put("endTime", FieldValue.serverTimestamp());

        FirebaseFirestore db = FirebaseFirestore.getInstance();

        db.collection("active_trips").document(currentUserId)
                .collection("trips").document(currentTripId)
                .set(endData, SetOptions.merge())
                .addOnSuccessListener(aVoid -> Log.d(TAG, "Trip marked as ENDED in Firestore"))
                .addOnFailureListener(e -> Log.e(TAG, "Error ending trip in Firestore", e));

        db.collection("active_trips").document(currentUserId)
                .set(endData, SetOptions.merge());

        if (currentViewerToken != null) {
            Map<String, Object> tokenEndData = new HashMap<>();
            tokenEndData.put("status", "ENDED");
            db.collection("viewer_tokens").document(currentViewerToken)
                    .set(tokenEndData, SetOptions.merge());
            currentViewerToken = null;
        }

        if (checkInCountdownTimer != null) {
            checkInCountdownTimer.cancel();
            checkInCountdownTimer = null;
        }
        isCheckInPromptShowing = false;
        lastCheckInFixedLocation = null;

        currentUserId = null;
        currentTripId = null;
    }

    /**
     * Resets last interaction timestamp on user map/screen activity during navigation.
     */
    public void onUserInteraction() {
        this.lastUserInteractionTimeMs = System.currentTimeMillis();
    }

    /**
     * PHASE 2A — Auto Check-In & Silence Escalation
     * Checks if tracked user has been inactive for the configured threshold (default: 10 mins).
     * Shows a 2-minute countdown dialog. If unconfirmed, escalates via Firestore & SOS.
     */
    public void checkAutoCheckInInactivity(android.app.Activity activity) {
        if (!isTrackingActive || activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (isCheckInPromptShowing) return;

        android.content.SharedPreferences prefs = activity.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        boolean isEnabled = prefs.getBoolean("pref_auto_checkin_enabled", true);
        if (!isEnabled) return;

        int intervalMins = prefs.getInt("pref_checkin_interval_mins", 10);
        long thresholdMs = intervalMins * 60 * 1000L;

        long silenceMs = System.currentTimeMillis() - lastUserInteractionTimeMs;
        if (silenceMs >= thresholdMs) {
            isCheckInPromptShowing = true;
            NotificationHelper.postNotification("alert", "Are you okay? Tap to confirm safety.");

            final android.widget.TextView timerTv = new android.widget.TextView(activity);
            timerTv.setTextSize(36);
            timerTv.setGravity(android.view.Gravity.CENTER);
            timerTv.setPadding(0, 40, 0, 40);
            timerTv.setTextColor(android.graphics.Color.parseColor("#00A896"));

            final androidx.appcompat.app.AlertDialog dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(activity)
                    .setTitle("🛡️ AUTO CHECK-IN VERIFICATION")
                    .setMessage("Are you safe? Please confirm to prevent escalating emergency alert to companions.")
                    .setView(timerTv)
                    .setCancelable(false)
                    .setPositiveButton("I'M SAFE ✓", (d, which) -> {
                        if (checkInCountdownTimer != null) checkInCountdownTimer.cancel();
                        isCheckInPromptShowing = false;
                        lastUserInteractionTimeMs = System.currentTimeMillis();
                        android.widget.Toast.makeText(activity, "Safety confirmed! Check-in timer reset.", android.widget.Toast.LENGTH_SHORT).show();
                    })
                    .create();

            dialog.show();

            checkInCountdownTimer = new android.os.CountDownTimer(120000, 1000) { // 2-minute countdown
                @Override
                public void onTick(long millisUntilFinished) {
                    int sec = (int) (millisUntilFinished / 1000);
                    timerTv.setText(String.format(java.util.Locale.US, "%02d:%02d", sec / 60, sec % 60));
                }

                @Override
                public void onFinish() {
                    try {
                        if (dialog != null && dialog.isShowing()) {
                            dialog.dismiss();
                        }
                    } catch (Exception ignored) {}

                    isCheckInPromptShowing = false;

                    Context contextToUse = appContext;
                    if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
                        contextToUse = activity;
                    }
                    escalateCheckInFailure(contextToUse);
                }
            }.start();
        }
    }

    private int lastAlertScore = -1;

    private void escalateCheckInFailure(Context context) {
        if (currentUserId == null || currentTripId == null) return;

        Map<String, Object> escalationData = new HashMap<>();
        escalationData.put("lastCheckInStatus", "unconfirmed");
        escalationData.put("escalatedAt", FieldValue.serverTimestamp());

        FirebaseFirestore.getInstance().collection("active_trips").document(currentUserId)
                .collection("trips").document(currentTripId)
                .set(escalationData, SetOptions.merge());

        FirebaseFirestore.getInstance().collection("active_trips").document(currentUserId)
                .set(escalationData, SetOptions.merge());

        NotificationHelper.postNotification(context, "unconfirmed_checkin", "🚨 Auto Check-In Failed: Emergency contacts notified!");
        
        if (context instanceof Activity) {
            Activity act = (Activity) context;
            if (!act.isFinishing() && !act.isDestroyed()) {
                SOSHelper.sendSosAlerts(act);
                return;
            }
        }
        
        sendBackgroundEmergencyAlerts();
    }

    private void sendBackgroundEmergencyAlerts() {
        if (currentUserId == null || appContext == null) return;
        new EmergencyContactRepository().getEmergencyContacts(currentUserId, new EmergencyContactRepository.ContactsCallback() {
            @Override
            public void onSuccess(List<Contact> contacts) {
                if (contacts == null || contacts.isEmpty()) return;
                String mapsLink = lastCheckInFixedLocation != null ? " https://maps.google.com/?q=" + lastCheckInFixedLocation.getLatitude() + "," + lastCheckInFixedLocation.getLongitude() : "";
                String message = "SafeRoute SOS: Unconfirmed Check-In Alert! " + currentUserId + " did not respond to check-in." + mapsLink;
                android.telephony.SmsManager sms = android.telephony.SmsManager.getDefault();
                for (Contact c : contacts) {
                    if (c.phone != null && !c.phone.isEmpty()) {
                        try {
                            sms.sendTextMessage(c.phone, null, message, null, null);
                        } catch (Exception e) {
                            Log.e(TAG, "Background SMS alert failed", e);
                        }
                    }
                }
            }
            @Override public void onFailure(Throwable t) {}
        });
    }

    /**
     * PHASE 2B — Safety Score Drop Alert
     * Detects when the safety score drops sharply between points (>= 25 points or crossing below 60%).
     * Severity-aware: Allows new alert through if score drops another 15+ points or crosses < 40% threshold within the 3-minute debounce window.
     */
    public void checkSafetyScoreDrop(Context context, Location location, int previousScore, int currentScore) {
        if (!isTrackingActive || location == null || currentUserId == null || currentTripId == null) return;

        boolean sharpDrop = (previousScore - currentScore >= 25);
        boolean crossedThreshold = (previousScore >= 60 && currentScore < 60);

        if (!sharpDrop && !crossedThreshold) return;

        long now = System.currentTimeMillis();
        boolean isTimeDebounced = (now - lastSafetyAlertTimeMs < 180000);

        boolean severeDropOverride = false;
        if (isTimeDebounced && lastAlertScore != -1) {
            boolean additional15PointDrop = (lastAlertScore - currentScore >= 15);
            boolean crossedCritical40 = (lastAlertScore >= 40 && currentScore < 40);
            if (additional15PointDrop || crossedCritical40) {
                severeDropOverride = true;
                Log.i(TAG, "Severity override triggered: Additional drop of " + (lastAlertScore - currentScore) + " points within debounce window.");
            }
        }

        if (isTimeDebounced && !severeDropOverride) return;

        lastSafetyAlertTimeMs = now;
        lastAlertScore = currentScore;

        Map<String, Object> alertDoc = new HashMap<>();
        alertDoc.put("timestamp", FieldValue.serverTimestamp());
        alertDoc.put("previousScore", previousScore);
        alertDoc.put("currentScore", currentScore);
        alertDoc.put("lat", location.getLatitude());
        alertDoc.put("lng", location.getLongitude());
        alertDoc.put("message", "Alert: User entered a lower-safety area.");

        FirebaseFirestore.getInstance().collection("active_trips").document(currentUserId)
                .collection("trips").document(currentTripId)
                .collection("safety_alerts").add(alertDoc)
                .addOnSuccessListener(ref -> Log.d(TAG, "Safety drop alert stored asynchronously in subcollection"))
                .addOnFailureListener(e -> Log.e(TAG, "Error storing safety drop alert", e));

        if (context != null) {
            NotificationHelper.postNotification(context, "safety_alert", "⚠️ Alert: Entered lower-safety area (Safety Score: " + currentScore + "%)");
        }
    }

    public static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        final int R = 6371000;
        double latDistance = Math.toRadians(lat2 - lat1);
        double lonDistance = Math.toRadians(lon2 - lon1);
        double a = Math.sin(latDistance / 2) * Math.sin(latDistance / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(lonDistance / 2) * Math.sin(lonDistance / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return R * c;
    }
}
