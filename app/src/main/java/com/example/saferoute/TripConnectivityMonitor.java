package com.example.saferoute;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.os.Looper;
import android.telephony.SmsManager;
import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class TripConnectivityMonitor {

    private static final String TAG = "TripConnectivityMonitor";
    private static final String PREF_NAME = "SafeRouteConnectivityCache";
    private static final long DEBOUNCE_DELAY_MS = 12000; // 12s debounce to ignore brief signal blips
    private static final long RESTORED_SMS_GAP_MS = 120000; // 2 minutes gap threshold

    private static TripConnectivityMonitor instance;

    private boolean isMonitoring = false;
    private ConnectivityManager.NetworkCallback networkCallback;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable offlineRunnable;

    private boolean isOfflineSmsSent = false;
    private long offlineStartTimeMs = 0;
    private String currentUserId;
    private String currentTripId;

    private TripConnectivityMonitor() {}

    public static synchronized TripConnectivityMonitor getInstance() {
        if (instance == null) {
            instance = new TripConnectivityMonitor();
        }
        return instance;
    }

    public void startMonitoring(Context context, String userId, String tripId) {
        if (context == null) return;
        Context appContext = context.getApplicationContext();

        this.currentUserId = userId != null ? userId : FirebaseAuth.getInstance().getUid();
        this.currentTripId = tripId != null ? tripId : "trip_" + System.currentTimeMillis();

        if (isMonitoring) {
            stopMonitoring(appContext);
        }

        isMonitoring = true;
        isOfflineSmsSent = false;
        offlineStartTimeMs = 0;

        // Cache emergency contacts locally in SharedPreferences for zero-data offline SMS
        if (currentUserId != null) {
            new EmergencyContactRepository().getEmergencyContacts(currentUserId, new EmergencyContactRepository.ContactsCallback() {
                @Override
                public void onSuccess(List<Contact> contacts) {
                    cacheContactsLocally(appContext, contacts);
                }

                @Override
                public void onFailure(Throwable t) {
                    Log.w(TAG, "Could not fetch contacts for offline caching", t);
                }
            });
        }

        // Register ConnectivityManager.NetworkCallback
        try {
            ConnectivityManager cm = (ConnectivityManager) appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                NetworkRequest request = new NetworkRequest.Builder()
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .build();

                networkCallback = new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network network) {
                        Log.d(TAG, "Network AVAILABLE");
                        handleNetworkAvailable(appContext);
                    }

                    @Override
                    public void onLost(Network network) {
                        Log.d(TAG, "Network LOST");
                        handleNetworkLost(appContext);
                    }
                };

                cm.registerNetworkCallback(request, networkCallback);
                Log.d(TAG, "Connectivity monitoring registered for trip: " + currentTripId);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error registering network callback: " + e.getMessage());
        }
    }

    public void updateLastKnownLocation(Context context, Location location) {
        if (context == null || location == null) return;
        SharedPreferences prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putFloat("last_lat", (float) location.getLatitude())
                .putFloat("last_lng", (float) location.getLongitude())
                .putFloat("last_accuracy", location.getAccuracy())
                .putLong("last_time", location.getTime() > 0 ? location.getTime() : System.currentTimeMillis())
                .apply();
    }

    private void handleNetworkLost(Context context) {
        if (!isMonitoring) return;

        // Cancel any existing pending runnable
        if (offlineRunnable != null) {
            handler.removeCallbacks(offlineRunnable);
        }

        // Schedule 12s debounced check to ignore brief network blips
        offlineRunnable = () -> {
            if (!isMonitoring) return;
            Log.w(TAG, "Continuous network loss detected > 12s. Dispatching offline SMS.");
            isOfflineSmsSent = true;
            offlineStartTimeMs = System.currentTimeMillis();
            sendOfflineSms(context);
        };

        handler.postDelayed(offlineRunnable, DEBOUNCE_DELAY_MS);
    }

    private void handleNetworkAvailable(Context context) {
        // Cancel pending offline alert runnable if network returns within 12s
        if (offlineRunnable != null) {
            handler.removeCallbacks(offlineRunnable);
            offlineRunnable = null;
        }

        // If offline SMS was sent and gap > 2 minutes, send follow-up restoration SMS
        if (isOfflineSmsSent && offlineStartTimeMs > 0) {
            long gapMs = System.currentTimeMillis() - offlineStartTimeMs;
            if (gapMs >= RESTORED_SMS_GAP_MS) {
                sendRestoredSms(context);
            }
        }

        isOfflineSmsSent = false;
        offlineStartTimeMs = 0;
    }

    private void cacheContactsLocally(Context context, List<Contact> contacts) {
        if (contacts == null) return;
        try {
            JSONArray arr = new JSONArray();
            for (Contact c : contacts) {
                if (c.phone != null && !c.phone.isEmpty()) {
                    JSONObject obj = new JSONObject();
                    obj.put("name", c.name != null ? c.name : "Contact");
                    obj.put("phone", c.phone);
                    arr.put(obj);
                }
            }
            SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            prefs.edit().putString("cached_contacts_json", arr.toString()).apply();
            Log.d(TAG, "Cached " + contacts.size() + " emergency contacts locally for zero-data SMS.");
        } catch (Exception e) {
            Log.e(TAG, "Error caching contacts locally: " + e.getMessage());
        }
    }

    /**
     * Send offline SMS directly via SmsManager without any internet/HTTP calls.
     */
    private void sendOfflineSms(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        float lat = prefs.getFloat("last_lat", 0.0f);
        float lng = prefs.getFloat("last_lng", 0.0f);
        long timeMs = prefs.getLong("last_time", System.currentTimeMillis());

        String timeStr = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date(timeMs));
        String mapsLink = "https://maps.google.com/?q=" + lat + "," + lng;

        String userName = FirebaseAuth.getInstance().getCurrentUser() != null && FirebaseAuth.getInstance().getCurrentUser().getEmail() != null
                ? FirebaseAuth.getInstance().getCurrentUser().getEmail() : "SafeRoute User";

        String message = "SafeRoute Alert: " + userName + "'s connection was lost. Last known location: " + mapsLink + ". Time: " + timeStr + ". This may be a signal issue, not an emergency — but please check in.";

        sendSmsToCachedContacts(context, message);
    }

    /**
     * Send connection restored SMS after >2 min gap.
     */
    private void sendRestoredSms(Context context) {
        String userName = FirebaseAuth.getInstance().getCurrentUser() != null && FirebaseAuth.getInstance().getCurrentUser().getEmail() != null
                ? FirebaseAuth.getInstance().getCurrentUser().getEmail() : "SafeRoute User";
        String timeStr = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());

        String message = "SafeRoute Update: " + userName + "'s connection has been restored. Live tracking resumed. Time: " + timeStr + ".";

        sendSmsToCachedContacts(context, message);
    }

    private void sendSmsToCachedContacts(Context context, String message) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString("cached_contacts_json", "[]");
        try {
            JSONArray arr = new JSONArray(json);
            SmsManager smsManager = SmsManager.getDefault();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                String phone = obj.optString("phone", "");
                if (!phone.isEmpty()) {
                    try {
                        smsManager.sendTextMessage(phone, null, message, null, null);
                        Log.d(TAG, "Sent offline SMS to: " + phone);
                    } catch (Exception e) {
                        Log.e(TAG, "Failed sending SMS to " + phone + ": " + e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error parsing cached contacts for SMS: " + e.getMessage());
        }
    }

    public void stopMonitoring(Context context) {
        if (!isMonitoring) return;
        isMonitoring = false;

        if (offlineRunnable != null) {
            handler.removeCallbacks(offlineRunnable);
            offlineRunnable = null;
        }

        if (context != null && networkCallback != null) {
            try {
                ConnectivityManager cm = (ConnectivityManager) context.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm != null) {
                    cm.unregisterNetworkCallback(networkCallback);
                    Log.d(TAG, "Connectivity monitoring unregistered.");
                }
            } catch (Exception e) {
                Log.e(TAG, "Error unregistering network callback: " + e.getMessage());
            }
            networkCallback = null;
        }
    }
}
