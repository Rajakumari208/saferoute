package com.example.saferoute;

import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.Log;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import org.osmdroid.api.IMapController;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.XYTileSource;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;

import java.util.List;
import java.util.Locale;

public class CompanionViewerActivity extends AppCompatActivity {

    private static final String TAG = "CompanionViewer";

    private MapView map;
    private IMapController mapController;
    private TextView tvStatusTitle, tvLastUpdated;
    private ProgressBar progressBarLoading;
    private Marker userMarker;

    private FirebaseFirestore db;
    private ListenerRegistration trackingListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Context ctx = getApplicationContext();
        Configuration.getInstance().load(ctx, PreferenceManager.getDefaultSharedPreferences(ctx));

        setContentView(R.layout.activity_companion_viewer);

        db = FirebaseFirestore.getInstance();

        map = findViewById(R.id.mapViewer);
        tvStatusTitle = findViewById(R.id.tvStatusTitle);
        tvLastUpdated = findViewById(R.id.tvLastUpdated);
        progressBarLoading = findViewById(R.id.progressBarLoading);

        setupMap();

        View closeBtn = findViewById(R.id.btnCloseViewer);
        if (closeBtn != null) {
            closeBtn.setOnClickListener(v -> finish());
        }

        handleDeepLink();
    }

    private void setupMap() {
        if (map == null) return;
        map.setMultiTouchControls(true);
        map.setFlingEnabled(true);
        map.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        mapController = map.getController();
        mapController.setZoom(17.0);

        map.setTileSource(new XYTileSource(
                "MapTiler",
                0, 20, 256, ".png?key=" + Constants.MAPTILER_API_KEY,
                new String[]{"https://api.maptiler.com/maps/streets-v2/256/"}));

        userMarker = new Marker(map);
        userMarker.setIcon(getResources().getDrawable(R.drawable.outline_add_location_24));
        userMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        userMarker.setTitle("User Location");
        map.getOverlays().add(userMarker);
    }

    private void handleDeepLink() {
        if (progressBarLoading != null) progressBarLoading.setVisibility(View.VISIBLE);

        Uri data = getIntent().getData();
        if (data != null) {
            String token = data.getQueryParameter("token");
            if (token == null) token = data.getQueryParameter("viewerToken");

            if (token != null && !token.isEmpty()) {
                resolveViewerToken(token);
                return;
            }

            // Fallback for direct path scheme: saferoute://companion/{uid}/{tripId}
            List<String> pathSegments = data.getPathSegments();
            if (pathSegments.size() >= 2) {
                String uid = pathSegments.get(0);
                String tripId = pathSegments.get(1);
                startFirestoreTracking(uid, tripId);
                return;
            }
        }

        // Direct Intent Extras fallback for testing
        String uid = getIntent().getStringExtra("uid");
        String tripId = getIntent().getStringExtra("tripId");
        String token = getIntent().getStringExtra("token");

        if (token != null && !token.isEmpty()) {
            resolveViewerToken(token);
        } else if (uid != null && tripId != null) {
            startFirestoreTracking(uid, tripId);
        } else {
            if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE);
            tvStatusTitle.setText("Invalid Tracking Link");
            tvStatusTitle.setTextColor(Color.parseColor("#E5484D"));
            tvLastUpdated.setText("No valid trip or token was provided.");
        }
    }

    private void resolveViewerToken(String token) {
        db.collection("viewer_tokens").document(token).get()
                .addOnSuccessListener(documentSnapshot -> {
                    if (documentSnapshot.exists()) {
                        String userId = documentSnapshot.getString("userId");
                        String tripId = documentSnapshot.getString("tripId");
                        Long expiresAt = documentSnapshot.getLong("expiresAt");

                        if (expiresAt != null && System.currentTimeMillis() > expiresAt) {
                            if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE);
                            tvStatusTitle.setText("Link Expired");
                            tvStatusTitle.setTextColor(Color.parseColor("#E5484D"));
                            tvLastUpdated.setText("This live-tracking link has expired for security.");
                            return;
                        }

                        if (userId != null && tripId != null) {
                            startFirestoreTracking(userId, tripId);
                        } else {
                            showInvalidLinkError();
                        }
                    } else {
                        showInvalidLinkError();
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Error resolving viewer token", e);
                    showInvalidLinkError();
                });
    }

    private void showInvalidLinkError() {
        if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE);
        tvStatusTitle.setText("Invalid Tracking Link");
        tvStatusTitle.setTextColor(Color.parseColor("#E5484D"));
        tvLastUpdated.setText("Unable to resolve live journey mapping.");
    }

    private ListenerRegistration safetyAlertsListener;

    private void startFirestoreTracking(String uid, String tripId) {
        // Single source of truth: active_trips/{uid}/trips/{tripId}
        trackingListener = db.collection("active_trips").document(uid)
                .collection("trips").document(tripId)
                .addSnapshotListener((snapshot, error) -> {
                    if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE);

                    if (error != null) {
                        Log.e(TAG, "Tracking listener error", error);
                        tvLastUpdated.setText("Tracking error: " + error.getMessage());
                        return;
                    }

                    if (snapshot != null && snapshot.exists()) {
                        processTripSnapshot(snapshot);
                    } else {
                        // Fallback check on active_trips/{uid} root document
                        db.collection("active_trips").document(uid).get()
                                .addOnSuccessListener(rootDoc -> {
                                    if (rootDoc.exists()) {
                                        processTripSnapshot(rootDoc);
                                    } else {
                                        tvStatusTitle.setText("Trip Not Found");
                                        tvStatusTitle.setTextColor(Color.parseColor("#E5484D"));
                                        tvLastUpdated.setText("No active live tracking data available.");
                                    }
                                });
                    }
                });

        // Listen for Safety Score Drop alerts posted by tracked user
        safetyAlertsListener = db.collection("active_trips").document(uid)
                .collection("trips").document(tripId)
                .collection("safety_alerts")
                .addSnapshotListener((snapshots, e) -> {
                    if (e != null || snapshots == null || snapshots.isEmpty()) return;
                    for (com.google.firebase.firestore.DocumentChange dc : snapshots.getDocumentChanges()) {
                        if (dc.getType() == com.google.firebase.firestore.DocumentChange.Type.ADDED) {
                            String msg = dc.getDocument().getString("message");
                            Long score = dc.getDocument().getLong("currentScore");
                            String alertText = "⚠️ ALERT: Tracked user entered lower-safety area" + (score != null ? " (Score: " + score + "%)" : "");
                            Toast.makeText(CompanionViewerActivity.this, alertText, Toast.LENGTH_LONG).show();
                            tvStatusTitle.setText("⚠️ SAFETY DROP ALERT");
                            tvStatusTitle.setTextColor(Color.parseColor("#E5484D"));
                        }
                    }
                });
    }

    private void processTripSnapshot(DocumentSnapshot snapshot) {
        Double lat = snapshot.getDouble("lat");
        Double lng = snapshot.getDouble("lng");
        String status = snapshot.getString("status");
        String lastCheckInStatus = snapshot.getString("lastCheckInStatus");
        Object timestampObj = snapshot.get("timestamp");
        if (timestampObj == null) timestampObj = snapshot.get("lastUpdated");

        long timestampMs = System.currentTimeMillis();
        if (timestampObj instanceof Timestamp) {
            timestampMs = ((Timestamp) timestampObj).toDate().getTime();
        } else if (timestampObj instanceof Long) {
            timestampMs = (Long) timestampObj;
        }

        Double accuracy = snapshot.getDouble("accuracy");

        if ("ENDED".equalsIgnoreCase(status)) {
            tvStatusTitle.setText("Trip Ended");
            tvStatusTitle.setTextColor(Color.parseColor("#E5484D"));
            tvLastUpdated.setText("The user has safely reached their destination or ended this trip.");
            if (lat != null && lng != null) {
                updateMapLocation(lat, lng, timestampMs, accuracy, true);
            }
            return;
        }

        if ("unconfirmed".equalsIgnoreCase(lastCheckInStatus)) {
            tvStatusTitle.setText("🚨 UNCONFIRMED CHECK-IN");
            tvStatusTitle.setTextColor(Color.parseColor("#E5484D"));
        } else {
            tvStatusTitle.setText("Live Tracking Active");
            tvStatusTitle.setTextColor(Color.parseColor("#00A896"));
        }

        if (lat != null && lng != null) {
            updateMapLocation(lat, lng, timestampMs, accuracy, false);
        } else {
            tvLastUpdated.setText("Waiting for location fix...");
        }
    }

    private void updateMapLocation(double lat, double lng, long timestampMs, Double accuracy, boolean isEnded) {
        GeoPoint point = new GeoPoint(lat, lng);
        userMarker.setPosition(point);
        mapController.animateTo(point);

        long diffSeconds = (System.currentTimeMillis() - timestampMs) / 1000;
        if (diffSeconds < 0) diffSeconds = 0;

        String accText = accuracy != null ? String.format(Locale.US, " (±%.0fm)", accuracy) : "";

        if (isEnded) {
            tvLastUpdated.setText("Final position received" + accText + ".");
        } else if (accuracy != null && accuracy > 100.0) {
            tvLastUpdated.setText(String.format(Locale.US, "⚠️ Low GPS Accuracy (±%.0fm) • Updated %ds ago", accuracy, diffSeconds));
            tvLastUpdated.setTextColor(Color.parseColor("#E5484D"));
        } else if (diffSeconds > 120) {
            tvLastUpdated.setText(String.format(Locale.US, "❌ Location Unavailable%s (last seen %d min ago). Check signal.", accText, diffSeconds / 60));
            tvLastUpdated.setTextColor(Color.parseColor("#E5484D"));
        } else if (diffSeconds > 30) {
            tvLastUpdated.setText(String.format(Locale.US, "⚠️ Location delayed%s (last updated %ds ago). Check signal.", accText, diffSeconds));
            tvLastUpdated.setTextColor(Color.parseColor("#F2B84B"));
        } else {
            tvLastUpdated.setText(String.format(Locale.US, "Live location updated %ds ago%s", diffSeconds, accText));
            tvLastUpdated.setTextColor(Color.parseColor("#00A896"));
        }

        map.invalidate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (map != null) map.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (map != null) map.onPause();
    }

    @Override
    protected void onDestroy() {
        if (trackingListener != null) {
            trackingListener.remove();
        }
        if (safetyAlertsListener != null) {
            safetyAlertsListener.remove();
        }
        if (map != null) map.onDetach();
        super.onDestroy();
    }
}
