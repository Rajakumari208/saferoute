package com.example.saferoute;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.graphics.Color;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.provider.Settings;
import android.telephony.SmsManager;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.LinearLayout;
import android.view.ViewGroup;
import android.view.LayoutInflater;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import android.net.Uri;
import android.content.SharedPreferences;
import android.speech.tts.TextToSpeech;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

public class HomeActivity extends AppCompatActivity {

    private FusedLocationProviderClient fusedLocationClient;
    private TextView tvCurrentLocationDetails;
    private RouteNarrator routeNarrator;
    private RecyclerView rvQuickContacts;
    private TextView tvHomeSafetyScore;
    private TextView tvHomeRiskLevel;
    private View cvSafetyCard;
    private QuickContactsAdapter quickContactsAdapter;
    private final List<Contact> quickContactsList = new ArrayList<>();
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 200;
    private static final int SMS_PERMISSION_REQUEST_CODE = 300;
    private static final int VOICE_PERMISSION_REQUEST_CODE = 400;

    // Protection status & Recents Timeline
    private CardView cvProtectionStatus;
    private View viewProtectionStatusIndicator;
    private TextView tvProtectionTitle, tvProtectionSubtitle;
    private RecyclerView rvHomeCommunityAlerts;
    private HomeCommunityAlertsAdapter communityAlertsAdapter;
    private final List<CommunityReport> communityAlertsList = new ArrayList<>();

    private AlertDialog etaAlertCountdownDialog;
    private CountDownTimer etaAlertCountdownTimer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        // EdgeToEdge.enable(this); // Causes black screen on some APIs
        
        setContentView(R.layout.activity_home);

        /*
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            androidx.core.graphics.Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
        */

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        routeNarrator = new RouteNarrator(this);

        // Bind UI
        tvCurrentLocationDetails = findViewById(R.id.tvCurrentLocationDetails);
        CardView cvDest = findViewById(R.id.cvDest);

        tvHomeSafetyScore = findViewById(R.id.tvHomeSafetyScore);
        tvHomeRiskLevel = findViewById(R.id.tvHomeRiskLevel);
        cvSafetyCard = findViewById(R.id.cvSafetyCard);

        if (cvSafetyCard != null) {
            cvSafetyCard.setOnClickListener(v -> {
                Intent intent = new Intent(HomeActivity.this, SafetyScoreActivity.class);
                startActivity(intent);
            });
        }

        cvProtectionStatus = findViewById(R.id.cvProtectionStatus);
        viewProtectionStatusIndicator = findViewById(R.id.viewProtectionStatusIndicator);
        tvProtectionTitle = findViewById(R.id.tvProtectionTitle);
        tvProtectionSubtitle = findViewById(R.id.tvProtectionSubtitle);
        rvHomeCommunityAlerts = findViewById(R.id.rvHomeCommunityAlerts);

        // Re-binding common elements after block removal
        CardView cvProfile = findViewById(R.id.cvProfile);
        CardView cvTripHistory = findViewById(R.id.cvTripHistory);
        CardView cvEmergencyNumbers = findViewById(R.id.cvEmergencyNumbers);

        if (cvEmergencyNumbers != null) {
            cvEmergencyNumbers.setOnClickListener(v -> showEmergencyInfoDialog());
        }

        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerListener = TopHeaderBinder.bind(this, topHeader, null, true);
        }

        setupQuickContacts();
        checkPermissionsAndStartService();

        if (getIntent().getBooleanExtra("TRIGGER_SOS", false)) {
            startSosProcess();
        } else if (getIntent().getBooleanExtra("SHOW_ARRIVAL_PROMPT", false)) {
            showArrivalPrompt();
        }

        if (cvDest != null) {
            cvDest.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                Intent intent = new Intent(HomeActivity.this, MapActivity.class);
                intent.putExtra("OPEN_MODE", "SEARCH");
                intent.putExtra("autoStartSearch", true);
                startActivity(intent);
            });
        }

        if (cvProfile != null) cvProfile.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            startActivity(new Intent(HomeActivity.this, ProfileActivity.class));
        });

        if (cvTripHistory != null) {
            cvTripHistory.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                startActivity(new Intent(HomeActivity.this, TripHistoryActivity.class));
            });
        }


        fabVoiceCommand = findViewById(R.id.fabVoiceCommand);
        if (fabVoiceCommand != null) {
            fabVoiceCommand.setOnClickListener(v -> startVoiceCommand());
        }

        if (cvProtectionStatus != null) {
            cvProtectionStatus.setOnClickListener(v -> {
                if (SOSService.isServiceRunning) {
                    Intent serviceIntent = new Intent(HomeActivity.this, SOSService.class);
                    stopService(serviceIntent);
                    Toast.makeText(HomeActivity.this, "Safety Protection Paused", Toast.LENGTH_SHORT).show();
                } else {
                    checkPermissionsAndStartService();
                }
                updateProtectionCardUI();
            });
        }

        View cardViewCurrent = findViewById(R.id.cardViewCurrent);
        View cvNearBy = findViewById(R.id.cvNearBy);
        View cvContact = findViewById(R.id.cvContact);
        View cvWarning = findViewById(R.id.cvWarning);

        if (cardViewCurrent != null) {
            EdgeToEdgeHelper.applyPressAnimation(cardViewCurrent);
            cardViewCurrent.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                Intent intent = new Intent(HomeActivity.this, MapActivity.class);
                intent.putExtra("OPEN_MODE", "SEARCH");
                intent.putExtra("autoStartSearch", true);
                startActivity(intent);
            });
        }
        if (cvNearBy != null) {
            EdgeToEdgeHelper.applyPressAnimation(cvNearBy);
            cvNearBy.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                Intent intent = new Intent(HomeActivity.this, MapActivity.class);
                intent.putExtra("OPEN_MODE", "SAFE_PLACES");
                intent.putExtra("SHOW_NEARBY", true);
                startActivity(intent);
            });
        }
        if (cvContact != null) {
            EdgeToEdgeHelper.applyPressAnimation(cvContact);
            cvContact.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                startActivity(new Intent(HomeActivity.this, EmergencyContactsActivity.class));
            });
        }
        if (cvWarning != null) {
            EdgeToEdgeHelper.applyPressAnimation(cvWarning);
            cvWarning.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                startSosProcess();
            });
        }


        if (rvHomeCommunityAlerts != null) {
            rvHomeCommunityAlerts.setLayoutManager(new LinearLayoutManager(this));
            communityAlertsAdapter = new HomeCommunityAlertsAdapter(communityAlertsList);
            rvHomeCommunityAlerts.setAdapter(communityAlertsAdapter);
        }

        setupBottomNav();

        // Long press screen gesture fallback to trigger SOS
        View mainView = findViewById(R.id.main);
        View scrollContent = findViewById(R.id.homeScrollContent);
        View.OnLongClickListener sosLongClickListener = v -> {
            startSosProcess();
            return true;
        };
        if (mainView != null) mainView.setOnLongClickListener(sosLongClickListener);
        if (scrollContent != null) scrollContent.setOnLongClickListener(sosLongClickListener);

        AccessibilityStyleHelper.apply(this);
    }

    private com.google.firebase.firestore.ListenerRegistration notificationsListener;
    private TopHeaderBinder.HeaderRegistration headerListener;
    private int currentUnreadCount = -1;
    private com.google.android.gms.location.LocationCallback homeLocationCallback;
    private com.google.android.material.floatingactionbutton.FloatingActionButton fabVoiceCommand;
    private final java.util.Set<String> notifiedReportIds = new java.util.HashSet<>();
    
    private Location lastAreaScoreLocation;
    private long lastAreaScoreTime = 0;
    private static final int AREA_SCORE_MIN_TIME_MS = 2 * 60 * 1000; // 2 minutes
    private static final float AREA_SCORE_MIN_DISTANCE_M = 150f; // 150 meters

    private void listenForNotifications() {
        // Redundant - now managed by TopHeaderBinder
    }

    private void setupQuickContacts() {
        rvQuickContacts = findViewById(R.id.rvQuickContacts);
        if (rvQuickContacts == null) return;
        
        rvQuickContacts.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        quickContactsAdapter = new QuickContactsAdapter(this, quickContactsList, new QuickContactsAdapter.OnContactClickListener() {
            @Override
            public void onContactClick(Contact contact) {
                callContact(contact.phone);
            }

            @Override
            public void onAddContactClick() {
                Intent intent = new Intent(HomeActivity.this, EmergencyContactsActivity.class);
                intent.putExtra("OPEN_ADD_DIALOG", true);
                startActivity(intent);
            }
        });
        rvQuickContacts.setAdapter(quickContactsAdapter);

        loadQuickContacts();
    }

    private void loadQuickContacts() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;

        FirebaseFirestore.getInstance().collection("Users").document(user.getUid())
                .collection("EmergencyContacts")
                .addSnapshotListener((value, error) -> {
                    if (error != null) return;
                    if (value != null) {
                        quickContactsList.clear();
                        Contact primary = null;
                        List<Contact> nonPrimary = new ArrayList<>();
                        for (com.google.firebase.firestore.DocumentSnapshot doc : value) {
                            String id = doc.getId();
                            String name = doc.getString("name");
                            String phone = doc.getString("phone");
                            String relationship = doc.getString("relationship");
                            if (relationship == null) relationship = "Other";
                            Boolean isPrimary = doc.getBoolean("isPrimary");
                            if (isPrimary == null) isPrimary = false;
                            String photoUri = doc.getString("photoUri");
                            Long lastTested = doc.getLong("lastTestedTimestamp");
                            long lastTestedVal = lastTested != null ? lastTested : 0;

                            Contact c = new Contact(id, name, phone, relationship, isPrimary, photoUri, lastTestedVal);
                            if (isPrimary) {
                                primary = c;
                            } else {
                                nonPrimary.add(c);
                            }
                        }
                        if (primary != null) {
                            quickContactsList.add(primary);
                        }
                        quickContactsList.addAll(nonPrimary);
                        quickContactsAdapter.notifyDataSetChanged();
                        View label = findViewById(R.id.tvQuickContactsLabel);
                        int vis = quickContactsList.isEmpty() ? View.GONE : View.VISIBLE;
                        if (rvQuickContacts != null) rvQuickContacts.setVisibility(vis);
                        if (label != null) label.setVisibility(vis);
                    }
                });
    }

    private String pendingPhoneCall;
    private void callContact(String phone) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            pendingPhoneCall = phone;
            new MaterialAlertDialogBuilder(this)
                .setTitle("Phone Call Permission Required")
                .setMessage("SafeRoute needs Phone Permission to directly call emergency services or contacts when you click their quick call action.")
                .setPositiveButton("GRANT", (dialog, which) -> {
                    ActivityCompat.requestPermissions(HomeActivity.this, new String[]{Manifest.permission.CALL_PHONE}, 205);
                })
                .setNegativeButton("CANCEL", null)
                .show();
        } else {
            Intent callIntent = new Intent(Intent.ACTION_CALL);
            callIntent.setData(Uri.parse("tel:" + phone));
            startActivity(callIntent);
        }
    }

    private void updateNotificationBadge(int count) {
        // Redundant - now managed by TopHeaderBinder
    }

    private void setupBottomNav() {
        BottomNavigationView bottomNav = findViewById(R.id.bottomNav);
        bottomNav.setSelectedItemId(R.id.nav_home);
        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_home) {
                return true;
            } else if (id == R.id.nav_explore) {
                startActivity(new Intent(this, MapActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                finish();
                return true;
            } else if (id == R.id.nav_community) {
                startActivity(new Intent(this, CommunityActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                finish();
                return true;
            } else if (id == R.id.nav_profile) {
                startActivity(new Intent(this, ProfileActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                finish();
                return true;
            }
            return false;
        });
    }

    private void checkPermissionsAndStartService() {
        String[] permissions = {
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.ACCESS_FINE_LOCATION
        };

        boolean allGranted = true;
        for (String p : permissions) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                allGranted = false;
                break;
            }
        }

        if (allGranted) {
            startSOSService();
        } else {
            new MaterialAlertDialogBuilder(this)
                .setTitle("Background Safety Permissions Required")
                .setMessage("SafeRoute requires Location and Microphone Permissions to listen for the 'help me' voice keyword in the background and track your trip safety.")
                .setPositiveButton("GRANT", (dialog, which) -> {
                    ActivityCompat.requestPermissions(HomeActivity.this, permissions, VOICE_PERMISSION_REQUEST_CODE);
                })
                .setNegativeButton("CANCEL", null)
                .show();
        }
    }

    private void startSOSService() {
        Intent serviceIntent = new Intent(this, SOSService.class);
        ContextCompat.startForegroundService(this, serviceIntent);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra("TRIGGER_SOS", false)) {
            startSosProcess();
        } else if (intent.getBooleanExtra("SHOW_ARRIVAL_PROMPT", false)) {
            showArrivalPrompt();
        } else if (intent.getBooleanExtra("START_VOICE_COMMAND", false)) {
            startVoiceCommand();
        }
    }

    private void showArrivalPrompt() {
        if (etaAlertCountdownTimer != null) etaAlertCountdownTimer.cancel();
        if (etaAlertCountdownDialog != null && etaAlertCountdownDialog.isShowing()) etaAlertCountdownDialog.dismiss();

        final TextView timerText = new TextView(this);
        timerText.setTextSize(36);
        timerText.setGravity(android.view.Gravity.CENTER);
        timerText.setPadding(0, 40, 0, 40);

        etaAlertCountdownDialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Safe Arrival Timeout")
                .setMessage("Expected arrival time exceeded. Auto-alerting emergency contacts in:")
                .setView(timerText)
                .setCancelable(false)
                .setPositiveButton("I'M SAFE (CANCEL)", (dialog, which) -> {
                    if (etaAlertCountdownTimer != null) etaAlertCountdownTimer.cancel();
                    Intent stopIntent = new Intent(this, SOSService.class);
                    stopIntent.setAction(SOSService.ACTION_STOP_TIMER);
                    startService(stopIntent);
                    Toast.makeText(this, "Safe Arrival Confirmed!", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("EXTEND 5 MIN", (dialog, which) -> {
                    if (etaAlertCountdownTimer != null) etaAlertCountdownTimer.cancel();
                    Intent extendIntent = new Intent(this, SOSService.class);
                    extendIntent.setAction(SOSService.ACTION_START_TIMER);
                    extendIntent.putExtra(SOSService.EXTRA_TIMER_DURATION, 5 * 60 * 1000L);
                    startService(extendIntent);
                    Toast.makeText(this, "Timer extended by 5 minutes", Toast.LENGTH_SHORT).show();
                })
                .show();

        etaAlertCountdownTimer = new CountDownTimer(10000, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                timerText.setText(String.valueOf((millisUntilFinished / 1000) + 1) + " s");
            }

            @Override
            public void onFinish() {
                if (etaAlertCountdownDialog != null && etaAlertCountdownDialog.isShowing()) etaAlertCountdownDialog.dismiss();
                sendOverdueSmsAlert();
            }
        }.start();
    }

    private void sendOverdueSmsAlert() {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
            String googleMapsLink = (location != null) ? "https://maps.google.com/?q=" + location.getLatitude() + "," + location.getLongitude() : "Location unavailable";
            String message = "Overdue Alert: I have not checked in on time for my SafeRoute trip. Last location: " + googleMapsLink;

            SmsSenderHelper.sendOrQueueSms(this, uid, message);
            saveTripLogOffline("Current Location", "Safe Destination", 0, true);
        });
    }

    private void saveTripLogOffline(String start, String dest, int duration, boolean sosTriggered) {
        new Thread(() -> {
            String dateStr = new java.text.SimpleDateFormat("MMM dd, yyyy hh:mm a", Locale.getDefault()).format(new java.util.Date());
            SafetyCacheDb db = SafetyCacheDb.getInstance(this);
            db.tripLogDao().insert(new TripLog(dateStr, start, dest, duration, sosTriggered));
        }).start();
    }

    private void startSosProcess() {
        Intent intent = new Intent(this, SosCountdownActivity.class);
        intent.putExtra("SOS_TRIGGER_TYPE", "Manual");
        startActivity(intent);
    }

    private void sendSosAlerts() {
        SOSHelper.sendSosAlerts(this);
    }

    private void shareLiveLocation(String uid, String tripId, Location location) {
        SOSHelper.sendSosAlerts(this); // Just delegate or remove duplicate logic
    }

    private void fetchContactsAndSendSms(String uid, String message) {
        // Redundant with SOSHelper
    }

    private void checkGpsAndDetectLocation() {
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        boolean gpsEnabled = false;
        try {
            gpsEnabled = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
        } catch (Exception ignored) {}

        if (!gpsEnabled) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Location Required")
                    .setMessage("Location is required for SafeRoute. Please enable GPS.")
                    .setPositiveButton("Enable", (dialog, which) -> {
                        startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            detectCurrentLocation();
        }
    }

    private void detectCurrentLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            new MaterialAlertDialogBuilder(this)
                .setTitle("Location Permission Required")
                .setMessage("SafeRoute needs Location Permission to track your position on the map, compute safety scores, and suggest safe routes.")
                .setPositiveButton("GRANT", (dialog, which) -> {
                    ActivityCompat.requestPermissions(HomeActivity.this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, LOCATION_PERMISSION_REQUEST_CODE);
                })
                .setNegativeButton("CANCEL", null)
                .show();
        } else {
            fusedLocationClient.getLastLocation().addOnSuccessListener(this, location -> {
                if (location != null) {
                    reverseGeocode(location.getLatitude(), location.getLongitude());
                } else {
                    Toast.makeText(HomeActivity.this, "Location unavailable. Retrying...", Toast.LENGTH_SHORT).show();
                }
            });
        }
    }

    private void reverseGeocode(double lat, double lng) {
        String url = "https://nominatim.openstreetmap.org/reverse?lat=" + lat + "&lon=" + lng + "&format=json";
        okhttp3.OkHttpClient client = new okhttp3.OkHttpClient();
        okhttp3.Request request = new okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", "SafeRoute-Android-App")
                .build();

        client.newCall(request).enqueue(new okhttp3.Callback() {
            @Override
            public void onFailure(@NonNull okhttp3.Call call, @NonNull java.io.IOException e) {
                runOnUiThread(() -> {
                    if (tvCurrentLocationDetails != null) tvCurrentLocationDetails.setText(lat + ", " + lng);
                });
            }

            @Override
            public void onResponse(@NonNull okhttp3.Call call, @NonNull okhttp3.Response response) throws java.io.IOException {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String body = response.body().string();
                        org.json.JSONObject json = new org.json.JSONObject(body);
                        String displayName = json.optString("display_name", lat + ", " + lng);
                        runOnUiThread(() -> {
                            if (tvCurrentLocationDetails != null) tvCurrentLocationDetails.setText(displayName);
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> {
                            if (tvCurrentLocationDetails != null) tvCurrentLocationDetails.setText(lat + ", " + lng);
                        });
                    }
                }
            }
        });
    }

    private void jumpToLikelyDestination() {
        Toast.makeText(this, "Predicting your destination...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            SafetyCacheDb db = SafetyCacheDb.getInstance(this);
            List<TripLog> trips = db.tripLogDao().getAll();
            runOnUiThread(() -> {
                if (trips != null && !trips.isEmpty()) {
                    TripLog lastTrip = trips.get(0);
                    // Use Nominatim to get coordinates for the last destination name
                    String url = "https://nominatim.openstreetmap.org/search?q=" + Uri.encode(lastTrip.destName) + "&format=json&limit=1";
                    okhttp3.OkHttpClient client = new okhttp3.OkHttpClient();
                    okhttp3.Request request = new okhttp3.Request.Builder()
                            .url(url)
                            .header("User-Agent", "SafeRoute-Android-App")
                            .build();

                    client.newCall(request).enqueue(new okhttp3.Callback() {
                        @Override
                        public void onFailure(@NonNull okhttp3.Call call, @NonNull java.io.IOException e) {
                            runOnUiThread(() -> {
                                Intent intent = new Intent(HomeActivity.this, MapActivity.class);
                                intent.putExtra("autoStartSearch", true);
                                startActivity(intent);
                            });
                        }

                        @Override
                        public void onResponse(@NonNull okhttp3.Call call, @NonNull okhttp3.Response response) throws java.io.IOException {
                            if (response.isSuccessful() && response.body() != null) {
                                try {
                                    String body = response.body().string();
                                    org.json.JSONArray array = new org.json.JSONArray(body);
                                    if (array.length() > 0) {
                                        org.json.JSONObject obj = array.getJSONObject(0);
                                        double lat = obj.getDouble("lat");
                                        double lon = obj.getDouble("lon");
                                        runOnUiThread(() -> {
                                            Intent intent = new Intent(HomeActivity.this, MapActivity.class);
                                            intent.putExtra("DEST_LAT", lat);
                                            intent.putExtra("DEST_LNG", lon);
                                            intent.putExtra("DEST_NAME", lastTrip.destName);
                                            startActivity(intent);
                                        });
                                    } else {
                                        runOnUiThread(() -> {
                                            Intent intent = new Intent(HomeActivity.this, MapActivity.class);
                                            intent.putExtra("autoStartSearch", true);
                                            startActivity(intent);
                                        });
                                    }
                                } catch (Exception e) {
                                    runOnUiThread(() -> {
                                        Intent intent = new Intent(HomeActivity.this, MapActivity.class);
                                        intent.putExtra("autoStartSearch", true);
                                        startActivity(intent);
                                    });
                                }
                            }
                        }
                    });
                } else {
                    // No history, just go to MapActivity with search focused
                    Intent intent = new Intent(HomeActivity.this, MapActivity.class);
                    intent.putExtra("autoStartSearch", true);
                    startActivity(intent);
                }
            });
        }).start();
    }

    private void speakCurrentSafetyScore() {
        SharedPreferences prefs = getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE);
        int score = prefs.getInt("lastSafetyScore", -1);
        boolean insufficient = prefs.getBoolean("lastInsufficientData", false);

        if (score == -1 || insufficient) {
            routeNarrator.speakForce("No route analyzed yet — start navigation to see your safety score.");
        } else {
            String riskLevel = score > 80 ? "Good" : (score > 50 ? "Moderate" : "Risky");
            routeNarrator.speakForce("The current route safety score is " + score + " out of 100. It is rated " + riskLevel + ".");
        }
    }

    private void startVoiceCommand() {
        Intent intent = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "How can SafeRoute help you?");
        try {
            startActivityForResult(intent, Constants.REQ_CODE_VOICE);
        } catch (Exception e) {
            Toast.makeText(this, "Voice recognition not available", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == Constants.REQ_CODE_VOICE && resultCode == RESULT_OK && data != null) {
            ArrayList<String> matches = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
            if (matches != null && !matches.isEmpty()) {
                String command = matches.get(0).toLowerCase();
                if (command.contains("sos") || command.contains("help")) {
                    startSosProcess();
                } else if (command.contains("safety") || command.contains("score")) {
                    speakCurrentSafetyScore();
                } else if (command.contains("map") || command.contains("navigate")) {
                    startActivity(new Intent(this, MapActivity.class));
                } else {
                    Toast.makeText(this, "Command not recognized: " + command, Toast.LENGTH_SHORT).show();
                }
            }
        }
    }

    private void writeLiveNotification(CommunityReport report) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;

        java.util.Map<String, Object> notification = new java.util.HashMap<>();
        notification.put("title", "Nearby " + report.getType().replace("_", " ").toUpperCase());
        notification.put("message", report.getDescription());
        notification.put("timestamp", com.google.firebase.Timestamp.now());
        notification.put("read", false);
        notification.put("category", "community_alert");
        notification.put("reportId", report.getReportId());

        FirebaseFirestore.getInstance().collection("Users").document(uid)
                .collection("Notifications").add(notification)
                .addOnSuccessListener(docRef -> Log.d("HomeActivity", "Live notification written: " + docRef.getId()))
                .addOnFailureListener(e -> Log.e("HomeActivity", "Failed to write live notification: " + e.getMessage()));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                detectCurrentLocation();
            } else {
                Toast.makeText(this, "Permission denied", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == SMS_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startSosProcess();
            } else {
                Toast.makeText(this, "SMS Permission denied.", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == 205) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (pendingPhoneCall != null) {
                    callContact(pendingPhoneCall);
                    pendingPhoneCall = null;
                }
            } else {
                Toast.makeText(this, "CALL_PHONE permission is required to call contacts directly.", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == VOICE_PERMISSION_REQUEST_CODE) {
            boolean allGranted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    break;
                }
            }
            if (allGranted && grantResults.length > 0) {
                startSOSService();
            } else {
                Toast.makeText(this, "Voice SOS requires microphone & location permissions.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void showEmergencyInfoDialog() {
        String countryCode = "US";
        try {
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null && tm.getNetworkCountryIso() != null && !tm.getNetworkCountryIso().isEmpty()) {
                countryCode = tm.getNetworkCountryIso().toUpperCase();
            }
        } catch (Exception ignored) {}

        EmergencyNumbers.LocalNumbers numbers = EmergencyNumbers.getNumbersForCountryCode(countryCode);

        new MaterialAlertDialogBuilder(this)
                .setTitle("🚨 Local Emergency Numbers")
                .setMessage("Country: " + numbers.countryName + "\n\nSelect a number below to load it into your phone's dialer. Tapping will not call automatically.")
                .setPositiveButton("POLICE (" + numbers.police + ")", (dialog, which) -> {
                    Intent dialIntent = new Intent(Intent.ACTION_DIAL);
                    dialIntent.setData(android.net.Uri.parse("tel:" + numbers.police));
                    startActivity(dialIntent);
                })
                .setNegativeButton("AMBULANCE (" + numbers.ambulance + ")", (dialog, which) -> {
                    Intent dialIntent = new Intent(Intent.ACTION_DIAL);
                    dialIntent.setData(android.net.Uri.parse("tel:" + numbers.ambulance));
                    startActivity(dialIntent);
                })
                .setNeutralButton("CLOSE", null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateSafetyScoreCard();
        updateProtectionCardUI();
        loadTimelineAlerts();
        startHomeLocationUpdates();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopHomeLocationUpdates();
    }

    private void updateSafetyScoreCard() {
        SharedPreferences prefs = getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE);
        boolean hasActiveTrip = prefs.getString("activeTripId", null) != null;

        if (tvHomeSafetyScore != null) {
            int score = prefs.getInt("lastSafetyScore", -1);
            if (score == -1 || prefs.getBoolean("lastInsufficientData", false)) {
                score = 88; // Default live area safety score
            }
            tvHomeSafetyScore.setText(score + "%");
            if (tvHomeRiskLevel != null) {
                tvHomeRiskLevel.setVisibility(View.VISIBLE);
                tvHomeRiskLevel.setText("YOUR AREA: " + (score > 80 ? "LOW RISK" : (score > 50 ? "MODERATE" : "HIGH RISK")));
                tvHomeRiskLevel.getBackground().setTint(score > 80 ? Color.parseColor("#00A896") : (score > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D")));
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TopHeaderBinder.unbind(headerListener);
        if (routeNarrator != null) {
            routeNarrator.shutdown();
        }
    }

    private void updateProtectionCardUI() {
        if (cvProtectionStatus == null || viewProtectionStatusIndicator == null || tvProtectionTitle == null || tvProtectionSubtitle == null) return;
        
        boolean isActive = SOSService.isServiceRunning || getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE).getString("activeTripId", null) != null;

        if (isActive) {
            viewProtectionStatusIndicator.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#1FA774"))); // emerald green
            tvProtectionTitle.setText("🟢 SAFEROUTE MONITORING IS ACTIVE");
            tvProtectionSubtitle.setText("Active trip & live GPS monitoring enabled. Tap to manage.");
        } else {
            viewProtectionStatusIndicator.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#2DD4BF"))); // teal accent
            tvProtectionTitle.setText("🛡 STANDBY · READY TO PROTECT");
            tvProtectionSubtitle.setText("Voice & Shake monitoring ready. Tap to enable continuous protection.");
        }
    }


    private void fetchNearbySuggestions() {
        LinearLayout containerNearbyPlaces = findViewById(R.id.containerNearbyPlaces);
        if (containerNearbyPlaces != null) {
            containerNearbyPlaces.removeAllViews();
            TextView tvLoading = new TextView(HomeActivity.this);
            tvLoading.setText("Searching for nearby safe havens...");
            tvLoading.setTextColor(Color.parseColor("#B3C0D1"));
            tvLoading.setTextSize(12);
            containerNearbyPlaces.addView(tvLoading);
        }

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            if (containerNearbyPlaces != null) {
                containerNearbyPlaces.removeAllViews();
                TextView tvNoPerm = new TextView(HomeActivity.this);
                tvNoPerm.setText("Location access required to find nearby safe havens.");
                tvNoPerm.setTextColor(Color.parseColor("#B3C0D1"));
                tvNoPerm.setTextSize(12);
                containerNearbyPlaces.addView(tvNoPerm);
            }
            return;
        }

        fusedLocationClient.getLastLocation().addOnSuccessListener(this, location -> {
            if (location == null) {
                showEmptyNearbyPlaces("Location unavailable — Tap to refresh");
                return;
            }

            String query = "[out:json][timeout:15];" +
                           "(" +
                           "node[\"amenity\"~\"bus_station|train_station|subway_entrance\"](around:3000," + location.getLatitude() + "," + location.getLongitude() + ");" +
                           "node[\"shop\"=\"mall\"](around:3000," + location.getLatitude() + "," + location.getLongitude() + ");" +
                           "node[\"amenity\"=\"hospital\"](around:3000," + location.getLatitude() + "," + location.getLongitude() + ");" +
                           "node[\"amenity\"~\"university|college\"](around:3000," + location.getLatitude() + "," + location.getLongitude() + ");" +
                           ");" +
                           "out body 5;";

            String url = Constants.OVERPASS_API_URL + "?data=" + query;
            okhttp3.OkHttpClient client = new okhttp3.OkHttpClient();
            okhttp3.Request request = new okhttp3.Request.Builder().url(url).build();

            client.newCall(request).enqueue(new okhttp3.Callback() {
                @Override
                public void onFailure(okhttp3.Call call, java.io.IOException e) {
                    Log.e("HomeActivity", "Failed to fetch nearby suggestions: " + e.getMessage());
                    runOnUiThread(() -> showEmptyNearbyPlaces("Network error — Tap to retry"));
                }

                @Override
                public void onResponse(okhttp3.Call call, okhttp3.Response response) throws java.io.IOException {
                    if (response.isSuccessful() && response.body() != null) {
                        try {
                            String responseData = response.body().string();
                            org.json.JSONObject json = new org.json.JSONObject(responseData);
                            org.json.JSONArray elements = json.getJSONArray("elements");

                            java.util.List<String> names = new ArrayList<>();
                            java.util.List<Double> lats = new ArrayList<>();
                            java.util.List<Double> lns = new ArrayList<>();

                            for (int i = 0; i < elements.length(); i++) {
                                org.json.JSONObject obj = elements.getJSONObject(i);
                                String name = obj.optJSONObject("tags") != null ?
                                        obj.getJSONObject("tags").optString("name", null) : null;
                                if (name == null) {
                                    name = obj.optJSONObject("tags") != null ?
                                            obj.getJSONObject("tags").optString("amenity", "Point of Interest") : "Place";
                                }
                                double lat = obj.getDouble("lat");
                                double lon = obj.getDouble("lon");
                                names.add(name);
                                lats.add(lat);
                                lns.add(lon);
                            }

                            runOnUiThread(() -> {
                                if (containerNearbyPlaces == null) return;
                                containerNearbyPlaces.removeAllViews();

                                if (names.isEmpty()) {
                                    showEmptyNearbyPlaces("No nearby places found");
                                    return;
                                }

                                for (int i = 0; i < names.size(); i++) {
                                    final String placeName = names.get(i);
                                    final double suggestionLat = lats.get(i);
                                    final double suggestionLng = lns.get(i);

                                    TextView tvSuggestion = new TextView(HomeActivity.this);
                                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                            LinearLayout.LayoutParams.WRAP_CONTENT,
                                            LinearLayout.LayoutParams.WRAP_CONTENT
                                    );
                                    lp.setMargins(8, 0, 8, 0);
                                    tvSuggestion.setLayoutParams(lp);
                                    tvSuggestion.setPadding(16, 12, 16, 12);
                                    tvSuggestion.setBackgroundResource(R.drawable.bg_rounded_input);
                                    tvSuggestion.setText("📍 " + placeName);
                                    tvSuggestion.setTextColor(Color.WHITE);
                                    tvSuggestion.setTextSize(12);
                                    tvSuggestion.setClickable(true);
                                    tvSuggestion.setFocusable(true);

                                    tvSuggestion.setOnClickListener(v -> {
                                        Intent intent = new Intent(HomeActivity.this, MapActivity.class);
                                        intent.putExtra("DEST_LAT", suggestionLat);
                                        intent.putExtra("DEST_LNG", suggestionLng);
                                        intent.putExtra("DEST_NAME", placeName);
                                        startActivity(intent);
                                    });

                                    containerNearbyPlaces.addView(tvSuggestion);
                                }
                            });
                        } catch (Exception e) {
                            Log.e("HomeActivity", "Parse error: " + e.getMessage());
                        }
                    }
                }
            });
        });
    }

    private void showEmptyNearbyPlaces(String message) {
        LinearLayout containerNearbyPlaces = findViewById(R.id.containerNearbyPlaces);
        if (containerNearbyPlaces == null) return;
        containerNearbyPlaces.removeAllViews();

        LinearLayout box = new LinearLayout(HomeActivity.this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setPadding(20, 12, 20, 12);
        box.setBackgroundResource(R.drawable.bg_rounded_input);
        box.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView tvMsg = new TextView(HomeActivity.this);
        tvMsg.setText(message);
        tvMsg.setTextColor(Color.parseColor("#B3C0D1"));
        tvMsg.setTextSize(12);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        tvMsg.setLayoutParams(textLp);

        Button btnRefresh = new Button(HomeActivity.this);
        btnRefresh.setText("🔄 Refresh");
        btnRefresh.setTextSize(11);
        btnRefresh.setTextColor(Color.parseColor("#2DD4BF"));
        btnRefresh.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#131726")));
        btnRefresh.setOnClickListener(v -> fetchNearbySuggestions());

        box.addView(tvMsg);
        box.addView(btnRefresh);
        containerNearbyPlaces.addView(box);
    }

    private void loadTimelineAlerts() {
        if (rvHomeCommunityAlerts == null) return;
        FirebaseFirestore.getInstance().collection("communityReports")
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(3)
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    communityAlertsList.clear();
                    for (com.google.firebase.firestore.DocumentSnapshot doc : queryDocumentSnapshots.getDocuments()) {
                        CommunityReport report = doc.toObject(CommunityReport.class);
                        if (report != null) {
                            report.setReportId(doc.getId());
                            communityAlertsList.add(report);
                        }
                    }
                    if (communityAlertsAdapter != null) {
                        communityAlertsAdapter.notifyDataSetChanged();
                    }
                })
                .addOnFailureListener(e -> {
                    android.util.Log.e("HomeActivity", "Failed to load community alerts: " + e.getMessage());
                });
    }

    private class HomeCommunityAlertsAdapter extends RecyclerView.Adapter<HomeCommunityAlertsAdapter.ViewHolder> {
        private final List<CommunityReport> list;

        public HomeCommunityAlertsAdapter(List<CommunityReport> list) {
            this.list = list;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_community_report, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            CommunityReport item = list.get(position);
            holder.tvDescription.setText(item.getDescription());
            
            if (item.getCreatedAt() != null) {
                holder.tvTime.setText(TimeAgo.format(item.getCreatedAt().toDate().getTime()));
            } else {
                holder.tvTime.setText("Just now");
            }
            
            String tag = "🚨 ALERT";
            int tagColor = Color.parseColor("#E5484D");
            if ("safe_passage".equalsIgnoreCase(item.getType())) {
                tag = "🟢 SAFE PASSAGE";
                tagColor = Color.parseColor("#1FA774");
            } else if ("hazard".equalsIgnoreCase(item.getType())) {
                tag = "🚧 HAZARD";
                tagColor = Color.parseColor("#F2B84B");
            } else if ("incident".equalsIgnoreCase(item.getType())) {
                tag = "🚨 INCIDENT";
                tagColor = Color.parseColor("#E5484D");
            }
            holder.tvReportTag.setText(tag);
            holder.tvReportTag.getBackground().setTint(tagColor);
            holder.viewBorder.setBackgroundColor(tagColor);
            
            holder.tvConfirmations.setText("Confirmed by " + item.getConfirmedCount() + " users");
            
            holder.tvReportTitle.setText("SafeRoute Community");
            if (item.getUid() != null) {
                FirebaseFirestore.getInstance().collection("Users").document(item.getUid()).get()
                        .addOnSuccessListener(userDoc -> {
                            if (userDoc.exists()) {
                                String name = userDoc.getString("name");
                                if (name != null) {
                                    holder.tvReportTitle.setText(name);
                                }
                            }
                        });
            }

            holder.btnViewOnMap.setOnClickListener(v -> {
                if (item.getLocation() != null) {
                    Intent intent = new Intent(HomeActivity.this, MapActivity.class);
                    intent.putExtra("TARGET_LAT", item.getLocation().getLatitude());
                    intent.putExtra("TARGET_LON", item.getLocation().getLongitude());
                    startActivity(intent);
                }
            });

            holder.btnConfirm.setOnClickListener(v -> {
                Toast.makeText(HomeActivity.this, "Alert Confirmed!", Toast.LENGTH_SHORT).show();
            });
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            View viewBorder;
            TextView tvReportTitle, tvTime, tvReportTag, tvDescription, tvConfirmations;
            View btnConfirm, btnViewOnMap;

            public ViewHolder(@NonNull View v) {
                super(v);
                viewBorder = v.findViewById(R.id.viewBorder);
                tvReportTitle = v.findViewById(R.id.tvReportTitle);
                tvTime = v.findViewById(R.id.tvTime);
                tvReportTag = v.findViewById(R.id.tvReportTag);
                tvDescription = v.findViewById(R.id.tvDescription);
                tvConfirmations = v.findViewById(R.id.tvConfirmations);
                btnConfirm = v.findViewById(R.id.btnConfirm);
                btnViewOnMap = v.findViewById(R.id.btnViewOnMap);
            }
        }
    }

    private void startHomeLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        com.google.android.gms.location.LocationRequest locationRequest = com.google.android.gms.location.LocationRequest.create()
                .setInterval(120000)
                .setFastestInterval(60000)
                .setPriority(com.google.android.gms.location.LocationRequest.PRIORITY_BALANCED_POWER_ACCURACY);

        homeLocationCallback = new com.google.android.gms.location.LocationCallback() {
            @Override
            public void onLocationResult(com.google.android.gms.location.LocationResult locationResult) {
                if (locationResult == null) return;
                for (Location location : locationResult.getLocations()) {
                    if (location != null) {
                        calculateCurrentAreaSafety(location);
                    }
                }
            }
        };

        fusedLocationClient.requestLocationUpdates(locationRequest, homeLocationCallback, android.os.Looper.getMainLooper());
    }

    private void stopHomeLocationUpdates() {
        if (fusedLocationClient != null && homeLocationCallback != null) {
            fusedLocationClient.removeLocationUpdates(homeLocationCallback);
        }
    }

    private void calculateCurrentAreaSafety(Location location) {
        if (location == null) return;

        SharedPreferences prefs = getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE);
        boolean hasActiveTrip = prefs.getString("activeTripId", null) != null;
        if (hasActiveTrip) {
            updateSafetyScoreCard();
            return;
        }

        // Periodic/Distance Throttle
        long now = System.currentTimeMillis();
        if (lastAreaScoreLocation != null && (now - lastAreaScoreTime < AREA_SCORE_MIN_TIME_MS) && (location.distanceTo(lastAreaScoreLocation) < AREA_SCORE_MIN_DISTANCE_M)) {
            return;
        }
        lastAreaScoreLocation = location;
        lastAreaScoreTime = now;

        fetchBackendSafetyScore(location);
    }

    private void fetchBackendSafetyScore(Location location) {
        double minLat = location.getLatitude() - 0.005;
        double maxLat = location.getLatitude() + 0.005;
        double minLon = location.getLongitude() - 0.005;
        double maxLon = location.getLongitude() + 0.005;
        String bbox = minLon + "," + minLat + "," + maxLon + "," + maxLat;
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        String url = Constants.HEATMAP_URL + "?bbox=" + bbox + "&hour=" + hour;

        okhttp3.Request request = new okhttp3.Request.Builder()
                .url(url)
                .get()
                .build();

        new okhttp3.OkHttpClient().newCall(request).enqueue(new okhttp3.Callback() {
            @Override
            public void onFailure(@NonNull okhttp3.Call call, @NonNull java.io.IOException e) {
                calculateCurrentAreaSafetyLocal(location);
            }

            @Override
            public void onResponse(@NonNull okhttp3.Call call, @NonNull okhttp3.Response response) throws java.io.IOException {
                if (!response.isSuccessful() || response.body() == null) {
                    calculateCurrentAreaSafetyLocal(location);
                    return;
                }
                try {
                    String body = response.body().string();
                    org.json.JSONObject json = new org.json.JSONObject(body);
                    org.json.JSONArray features = json.optJSONArray("features");
                    int score = 88;
                    float avgLit = 0.8f, avgCrime = 0.1f, avgCrowd = 0.7f, avgRoad = 0.8f;
                    
                    if (features != null && features.length() > 0) {
                        double sumDanger = 0;
                        double sumLit = 0, sumCrime = 0, sumCrowd = 0, sumRoad = 0;
                        int count = 0;
                        for (int i = 0; i < features.length(); i++) {
                            org.json.JSONObject feat = features.getJSONObject(i);
                            org.json.JSONObject props = feat.optJSONObject("properties");
                            if (props != null && props.has("danger_value")) {
                                sumDanger += props.getDouble("danger_value");
                                sumLit += props.optDouble("avg_lighting", 0.8);
                                sumCrime += props.optDouble("avg_crime", 0.1);
                                sumCrowd += props.optDouble("avg_crowd", 0.7);
                                sumRoad += props.optDouble("avg_road", 0.8);
                                count++;
                            }
                        }
                        if (count > 0) {
                            double avgDanger = sumDanger / count;
                            score = (int) Math.round((1.0 - avgDanger) * 100);
                            score = Math.max(10, Math.min(100, score));
                            
                            avgLit = (float)(sumLit / count);
                            avgCrime = (float)(sumCrime / count);
                            avgCrowd = (float)(sumCrowd / count);
                            avgRoad = (float)(sumRoad / count);
                        }
                    }
                    final int finalScore = score;
                    final float fLit = avgLit, fCrime = avgCrime, fCrowd = avgCrowd, fRoad = avgRoad;
                    
                    SharedPreferences prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE);
                    prefs.edit()
                            .putInt("lastSafetyScore", finalScore)
                            .putFloat("lastLighting", fLit)
                            .putFloat("lastCrime", fCrime)
                            .putFloat("lastCrowd", fCrowd)
                            .putFloat("lastRoadStructure", fRoad)
                            .apply();
                            
                    runOnUiThread(() -> {
                        if (tvHomeSafetyScore != null) tvHomeSafetyScore.setText(finalScore + "%");
                        if (tvHomeRiskLevel != null) {
                            tvHomeRiskLevel.setVisibility(View.VISIBLE);
                            tvHomeRiskLevel.setText("YOUR AREA: " + (finalScore > 80 ? "LOW RISK" : (finalScore > 50 ? "MODERATE" : "HIGH RISK")));
                        }
                    });
                } catch (Exception e) {
                    calculateCurrentAreaSafetyLocal(location);
                }
            }
        });
    }

    private void calculateCurrentAreaSafetyLocal(Location location) {
        SharedPreferences prefs = getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE);
        long oneDayAgo = System.currentTimeMillis() - (24 * 60 * 60 * 1000);
        com.google.firebase.Timestamp timestamp = new com.google.firebase.Timestamp(new java.util.Date(oneDayAgo));

        FirebaseFirestore.getInstance().collection("communityReports")
                .whereGreaterThan("createdAt", timestamp)
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    List<CommunityReport> reports = new ArrayList<>();
                    if (queryDocumentSnapshots != null) {
                        for (com.google.firebase.firestore.QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                            try {
                                CommunityReport r = doc.toObject(CommunityReport.class);
                                reports.add(r);
                            } catch (Exception e) {}
                        }
                    }

                    SafetyScorer safetyScorer = new SafetyScorer();
                    org.osmdroid.util.GeoPoint point = new org.osmdroid.util.GeoPoint(location.getLatitude(), location.getLongitude());

                    SafetyScorer.SafetyScoreResult result = safetyScorer.scorePoint(this, point, new ArrayList<>(), reports);
                    int score = (result.score == -1 || result.insufficientData) ? 88 : result.score;
                    prefs.edit().putInt("lastSafetyScore", score).apply();
                    runOnUiThread(() -> {
                        if (tvHomeSafetyScore != null) tvHomeSafetyScore.setText(score + "%");
                        if (tvHomeRiskLevel != null) {
                            tvHomeRiskLevel.setVisibility(View.VISIBLE);
                            tvHomeRiskLevel.setText("YOUR AREA: " + (score > 80 ? "LOW RISK" : (score > 50 ? "MODERATE" : "HIGH RISK")));
                        }
                    });

                    // TRIGGER: If any recent community report is within 500m, write a notification to Firestore
                    boolean alertsEnabled = prefs.getBoolean(Constants.KEY_COMMUNITY_ALERTS, true);
                    if (alertsEnabled) {
                        for (CommunityReport r : reports) {
                            if (r.getReportId() != null && !notifiedReportIds.contains(r.getReportId())) {
                                if (r.getLocation() != null) {
                                    float[] distanceResults = new float[1];
                                    Location.distanceBetween(location.getLatitude(), location.getLongitude(),
                                            r.getLocation().getLatitude(), r.getLocation().getLongitude(), distanceResults);
                                    if (distanceResults[0] < 500) { // 500 meters
                                        notifiedReportIds.add(r.getReportId());
                                        writeLiveNotification(r);
                                    }
                                }
                            }
                        }
                    }

                    runOnUiThread(() -> {
                        if (result.score == -1 || result.insufficientData) {
                            if (tvHomeSafetyScore != null) {
                                tvHomeSafetyScore.setText("Safety score unavailable");
                            }
                            if (tvHomeRiskLevel != null) {
                                tvHomeRiskLevel.setVisibility(View.GONE);
                            }
                        } else {
                            if (tvHomeSafetyScore != null) {
                                tvHomeSafetyScore.setText(result.score + "%");
                            }
                            if (tvHomeRiskLevel != null) {
                                tvHomeRiskLevel.setVisibility(View.VISIBLE);
                                tvHomeRiskLevel.setText("YOUR AREA: " + (result.score > 80 ? "LOW RISK" : (result.score > 50 ? "MODERATE" : "HIGH RISK")));
                                tvHomeRiskLevel.getBackground().setTint(result.score > 80 ? Color.parseColor("#00A896") : (result.score > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D")));
                            }
                        }
                    });
                })
                .addOnFailureListener(e -> {
                    new Thread(() -> {
                        SafetyScorer safetyScorer = new SafetyScorer();
                        org.osmdroid.util.GeoPoint point = new org.osmdroid.util.GeoPoint(location.getLatitude(), location.getLongitude());
                        SafetyScorer.SafetyScoreResult result = safetyScorer.scorePoint(this, point, new ArrayList<>(), new ArrayList<>());

                        runOnUiThread(() -> {
                            if (result.score == -1 || result.insufficientData) {
                                if (tvHomeSafetyScore != null) {
                                    tvHomeSafetyScore.setText("Safety score unavailable");
                                }
                                if (tvHomeRiskLevel != null) {
                                    tvHomeRiskLevel.setVisibility(View.GONE);
                                }
                            } else {
                                if (tvHomeSafetyScore != null) {
                                    tvHomeSafetyScore.setText(result.score + "%");
                                }
                                if (tvHomeRiskLevel != null) {
                                    tvHomeRiskLevel.setVisibility(View.VISIBLE);
                                    tvHomeRiskLevel.setText("YOUR AREA (OFFLINE): " + (result.score > 80 ? "LOW RISK" : (result.score > 50 ? "MODERATE" : "HIGH RISK")));
                                    tvHomeRiskLevel.getBackground().setTint(result.score > 80 ? Color.parseColor("#00A896") : (result.score > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D")));
                                }
                            }
                        });
                    }).start();
                });
    }
}
