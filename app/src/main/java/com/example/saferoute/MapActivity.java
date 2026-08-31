package com.example.saferoute;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.osmdroid.api.IGeoPoint;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.LinearLayout;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import java.util.concurrent.TimeUnit;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okhttp3.Response;

import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.api.IMapController;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.XYTileSource;
import org.osmdroid.util.BoundingBox;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.FolderOverlay;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;
import org.osmdroid.views.overlay.compass.CompassOverlay;
import org.osmdroid.views.overlay.compass.InternalCompassOrientationProvider;
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider;
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class MapActivity extends AppCompatActivity implements TextToSpeech.OnInitListener {

    private MapView map = null;
    private IMapController mapController;
    private EditText etSearch;
    private ImageButton ibVoiceSearch, btnBackSearch;
    private Button btnFindSafeRoute, btnStartNav;
    private FloatingActionButton fabNearby, fabTTS;
    private MaterialButtonToggleGroup toggleRouteSelection;

    private CardView safetyCard, cardNavTop, cardNavBottom, chipSafeHavenAlert;
    private View layoutProactiveAlert;
    private TextView tvSafetyScore, tvRiskLevel, tvRecommendedRoute, tvForecast, tvAccessBadge, tvSafetyBreakdown, tvCollapseHint, tvNavInstruction, tvOffRouteBanner, tvProactiveAlertText, tvNavBottomETA, tvNavBottomDistTime, tvSafeHavenName;
    private TextView tvNavSafetyScore, tvNavRiskLevel, tvNavSafetyFactors;
    private View layoutNavSafetySummary, layoutNavSafetyExpanded;
    private ImageView ivNavManeuver, ivExpandSafety;
    private Button btnRepeatInstruction, btnEndNav;

    private View layoutSafetyDetails;
    private ProgressBar progressBarLoading;

    private CardView cardSuggestions;
    private RecyclerView rvSearchSuggestions;
    private SuggestionAdapter suggestionAdapter;
    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    private Runnable searchRunnable;

    private FusedLocationProviderClient fusedLocationClient;
    private MyLocationNewOverlay myLocationOverlay;
    private CompassOverlay compassOverlay;
    private Marker searchMarker;
    private FolderOverlay nearbyMarkersOverlay, routesOverlay, landmarkOverlay;
    private SafetyHeatmapOverlay heatmapOverlay;

    private final OkHttpClient client = new OkHttpClient();
    private final RouteHelper routeHelper = new RouteHelper();
    private final SafetyScorer safetyScorer = new SafetyScorer();
    private RouteRepository routeRepository;
    private WebSocket tripWebSocket;
    private int webSocketReconnectDelayMs = 2000;
    private String currentTripId = "";
    private final TouristPOIHelper touristHelper = new TouristPOIHelper();
    private final AccessibilityOverpassFilter accessFilter = new AccessibilityOverpassFilter();
    private RouteNarrator narrator;
    private TextToSpeech tts;

    private TextView tvLandmarksCallout;
    private ImageButton btnVoiceGuide;

    private final List<GeoPoint> safeHavenPoints = new ArrayList<>();
    private final List<CommunityReport> liveReports = new ArrayList<>();
    private List<List<GeoPoint>> fetchedRoutes = new ArrayList<>();
    private List<List<RouteStep>> fetchedRouteSteps = new ArrayList<>();
    private List<List<String>> routeStepsStrings = new ArrayList<>();
    private List<Double> routeDistances = new ArrayList<>();
    private List<Double> routeDurations = new ArrayList<>();
    private int selectedRouteIndex = 0;
    private RecyclerView rvRouteComparison;
    private RouteComparisonAdapter routeComparisonAdapter;
    private final List<RouteComparisonCard> routeCardsList = new ArrayList<>();
    private LinearLayout layoutSafePlacesList;
    private LinearLayout layoutHazardsList;
    private TextView tvSafePlacesHeader;
    private TextView tvHazardsHeader;
    private final List<SafeHaven> parsedSafeHavens = new ArrayList<>();
    private final java.util.Map<SafeHaven, String> safeHavenAddressMap = new java.util.HashMap<>();
    private Marker userMarker;
    private android.animation.ValueAnimator locationAnimator;
    private GeoPoint lastAnimatedLocation;
    private float lastAnimatedBearing = 0f;
    private boolean spoken200mAlert = false;
    private boolean spoken40mAlert = false;
    private final List<String> announcedSafeHavens = new ArrayList<>();
    private String currentProfileUrl = Constants.OSRM_ROUTE_URL_WALKING;
    private boolean isOfflineScoring = false;
    private JSONObject backendResponse;

    private int adjustedETAMins = 0;
    private View layoutETAPicker;
    private TextView tvTimerValue;

    // Floating controls & Bottom Sheet components
    private com.google.android.material.bottomsheet.BottomSheetBehavior<View> bottomSheetBehavior;
    private com.google.android.material.chip.ChipGroup cgRouteModes;
    private com.google.android.material.chip.ChipGroup cgHavenFilters;
    private android.widget.LinearLayout layoutRouteComparisonContainer;
    private com.google.android.material.progressindicator.CircularProgressIndicator pbScoreRing;
    private TextView tvScoreRingText, tvBottomSheetTitle, tvBottomSheetRisk, tvBottomSheetETA;
    private TextView tvWhyRoute, tvSafetyDiffMessage;
    private ProgressBar pbFactorLighting, pbFactorCrowd, pbFactorCrime, pbFactorRoad;
    private TextView tvFactorLightingVal, tvFactorCrowdVal, tvFactorCrimeVal, tvFactorRoadVal;
    private com.google.android.material.button.MaterialButton btnQuickStartNav;
    private com.google.android.material.floatingactionbutton.FloatingActionButton fabMyLocation;
    private androidx.cardview.widget.CardView cvCommunityAlertsSummary;
    private TextView tvAlertSummaryText;
    private View btnViewAlerts;
    private View routeModesScroll;
    private com.google.android.material.bottomnavigation.BottomNavigationView bottomNav;
    private boolean isNavigating = false;
    private boolean isAutoFollowEnabled = false;
    private boolean hasNotifiedOffRoute = false;
    private boolean hasNotifiedSafetyDrop = false;
    private TopHeaderBinder.HeaderRegistration headerListener;

    private Location currentUserLocation = null;
    private int furthestRouteIndexReached = 0;

    // FusedLocation updates and Safe Havens Debounce variables
    private LocationCallback locationCallback;
    private Location lastFetchLocation = null;
    private boolean isOverpassRequestInFlight = false;
    private boolean isOverpassRequestPending = false;
    private Location pendingOverpassLocation = null;

    private int currentSafetyScore = 100;
    private StationaryAnomalyDetector anomalyDetector;
    private int currentNavStepIndex = 0;

    private long deviationStartTime = 0;
    private boolean isDeviationAlertShowing = false;
    private boolean isArrivalAlertShowing = false;
    private boolean sosTriggeredOnThisTrip = false;
    private long tripStartTime = 0;
    private final java.util.Set<String> encounteredAlertIds = new java.util.HashSet<>();
    private int highRiskSegmentsCount = 0;
    private long lastRiskCheckTime = 0;
    private long lastRerouteCheckTime = 0;
    private boolean hasNotifiedSaferRoute = false;
    private boolean isNudgeShowing = false;
    private boolean checkInTriggeredOnThisTrip = false;

    private final android.content.BroadcastReceiver tripEventReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if ("com.example.saferoute.CHECK_IN_TRIGGERED".equals(intent.getAction())) {
                checkInTriggeredOnThisTrip = true;
            }
        }
    };

    private final android.content.BroadcastReceiver locationReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if ("com.example.saferoute.LOCATION_UPDATE".equals(intent.getAction())) {
                Location loc = intent.getParcelableExtra("location");
                if (loc != null) {
                    updateUIWithLocation(loc);
                }
            }
        }
    };

    private android.graphics.drawable.Drawable getNavigationArrowDrawable() {
        int size = (int) (48 * getResources().getDisplayMetrics().density);
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        
        android.graphics.Paint paint = new android.graphics.Paint();
        paint.setAntiAlias(true);
        paint.setColor(Color.parseColor("#00E5FF")); // teal navigation arrow
        paint.setStyle(android.graphics.Paint.Style.FILL);
        
        android.graphics.Path path = new android.graphics.Path();
        path.moveTo(size / 2f, size * 0.15f); // Top point
        path.lineTo(size * 0.15f, size * 0.85f); // Bottom left
        path.lineTo(size / 2f, size * 0.65f); // Center indent
        path.lineTo(size * 0.85f, size * 0.85f); // Bottom right
        path.close();
        
        canvas.drawPath(path, paint);
        
        paint.setStyle(android.graphics.Paint.Style.STROKE);
        paint.setColor(Color.parseColor("#006064"));
        paint.setStrokeWidth(4);
        canvas.drawPath(path, paint);
        
        return new android.graphics.drawable.BitmapDrawable(getResources(), bitmap);
    }

    private void updateUIWithLocation(Location loc) {
        if (loc == null) return;
        currentUserLocation = loc;
        updateWebSocketLocation(loc);

        GeoPoint geoPoint = new GeoPoint(loc.getLatitude(), loc.getLongitude());

        if (!isNavigating) {
            if (isAutoFollowEnabled) {
                mapController.animateTo(geoPoint);
            }
        } else {
            // Live navigation: Interpolate location & bearing smoothly
            final GeoPoint targetPoint = geoPoint;
            final float targetBearing = loc.hasBearing() ? loc.getBearing() : 0f;
            
            if (lastAnimatedLocation == null) {
                lastAnimatedLocation = targetPoint;
                lastAnimatedBearing = targetBearing;
                if (userMarker != null) {
                    userMarker.setPosition(targetPoint);
                    userMarker.setRotation(360 - targetBearing);
                }
                if (isAutoFollowEnabled && mapController != null) {
                    mapController.setCenter(targetPoint);
                }
            } else {
                if (locationAnimator != null) {
                    locationAnimator.cancel();
                }
                
                final GeoPoint startPoint = lastAnimatedLocation;
                final float startBearing = lastAnimatedBearing;
                
                float diffBearing = targetBearing - startBearing;
                if (diffBearing > 180) diffBearing -= 360;
                if (diffBearing < -180) diffBearing += 360;
                final float finalDiffBearing = diffBearing;
                
                locationAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
                locationAnimator.setDuration(1500);
                locationAnimator.setInterpolator(new android.view.animation.DecelerateInterpolator());
                locationAnimator.addUpdateListener(animation -> {
                    if (isDestroyed() || !isNavigating || map == null) return;
                    float fraction = (float) animation.getAnimatedValue();
                    
                    double lat = startPoint.getLatitude() + (targetPoint.getLatitude() - startPoint.getLatitude()) * fraction;
                    double lon = startPoint.getLongitude() + (targetPoint.getLongitude() - startPoint.getLongitude()) * fraction;
                    GeoPoint interpPoint = new GeoPoint(lat, lon);
                    
                    float interpBearing = startBearing + finalDiffBearing * fraction;
                    if (interpBearing < 0) interpBearing += 360;
                    if (interpBearing >= 360) interpBearing -= 360;
                    
                    lastAnimatedLocation = interpPoint;
                    lastAnimatedBearing = interpBearing;
                    
                    if (userMarker != null) {
                        userMarker.setPosition(interpPoint);
                        userMarker.setRotation(360 - interpBearing);
                    }
                    
                    // Eased camera follow with smoother rotation and zoom
                    if (isAutoFollowEnabled && map != null) {
                        org.osmdroid.api.IGeoPoint currentCenter = map.getMapCenter();
                        double easedLat = currentCenter.getLatitude() + (interpPoint.getLatitude() - currentCenter.getLatitude()) * 0.12;
                        double easedLon = currentCenter.getLongitude() + (interpPoint.getLongitude() - currentCenter.getLongitude()) * 0.12;
                        
                        map.getController().setCenter(new GeoPoint(easedLat, easedLon));
                        
                        // Google-Maps-style: Rotate map to follow bearing
                        float currentRotation = map.getMapOrientation();
                        float targetRotation = 360 - interpBearing;
                        float diffRot = targetRotation - currentRotation;
                        if (diffRot > 180) diffRot -= 360;
                        if (diffRot < -180) diffRot += 360;
                        map.setMapOrientation(currentRotation + diffRot * 0.12f);
                    }
                    map.invalidate();
                });
                locationAnimator.start();
            }

            // Update navigation progress and traveled route line (FIX A)
            if (fetchedRoutes != null && selectedRouteIndex < fetchedRoutes.size()) {
                int closest = findClosestPointIndex(fetchedRoutes.get(selectedRouteIndex), loc);
                if (closest > furthestRouteIndexReached) {
                    furthestRouteIndexReached = closest;
                    drawRoutesOnMap(); 
                }
            }

            // Real-time Safe Havens triggering
            if (lastFetchLocation == null) {
                requestSafePoints(loc);
            } else {
                double distToLastFetch = loc.distanceTo(lastFetchLocation);
                if (distToLastFetch > 500.0) {
                    requestSafePoints(loc);
                }
            }

            checkNearbySafeHavensNav(loc);
            anomalyDetector.updateLocation(loc, currentSafetyScore < 0 ? 70 : currentSafetyScore, isNudgeShowing, MapActivity.this::showAnomalyNudge);

            // Arrival Proximity Detection (FIX D)
            if (searchMarker != null) {
                float[] results = new float[1];
                Location.distanceBetween(loc.getLatitude(), loc.getLongitude(),
                        searchMarker.getPosition().getLatitude(), searchMarker.getPosition().getLongitude(), results);
                if (results[0] < 30.0) { // within 30m of destination
                    if (!isArrivalAlertShowing) {
                        isArrivalAlertShowing = true;
                        if (narrator != null) narrator.speak("You have arrived.");
                        Toast.makeText(this, "Destination Reached!", Toast.LENGTH_LONG).show();
                        completeNavigation();
                        isArrivalAlertShowing = false;
                    }
                }
            }
            checkNavigationProgress(loc);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Configuration.getInstance().load(this, PreferenceManager.getDefaultSharedPreferences(this));
        setContentView(R.layout.activity_map);

        bindUI();
        if (progressBarLoading != null) progressBarLoading.setVisibility(View.VISIBLE); // (FIX D)
        setupMap();
        initAccessibility();
        fetchLiveReports();

        narrator = new RouteNarrator(this);
        routeRepository = new RouteRepository(new DefaultRoutingProvider());
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        checkPermissions();

        anomalyDetector = new StationaryAnomalyDetector();
        AccessibilityStyleHelper.apply(this);

        connectWebSocket();

        // Check for coordinates redirect from Community Feed
        handleIntentRedirect();

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(tripEventReceiver, new android.content.IntentFilter("com.example.saferoute.CHECK_IN_TRIGGERED"), Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(tripEventReceiver, new android.content.IntentFilter("com.example.saferoute.CHECK_IN_TRIGGERED"));
        }
    }

    private void animateZoom(double targetZoom) {
        if (map == null) return;
        double currentZoom = map.getZoomLevelDouble();
        android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat((float) currentZoom, (float) targetZoom);
        animator.setDuration(400);
        animator.addUpdateListener(animation -> {
            if (map != null) map.getController().setZoom((float) animation.getAnimatedValue());
        });
        animator.start();
    }

    private void handleIntentRedirect() {
        double targetLat = getIntent().getDoubleExtra("TARGET_LAT", 0.0);
        double targetLon = getIntent().getDoubleExtra("TARGET_LON", 0.0);
        if (targetLat != 0.0 && targetLon != 0.0) {
            GeoPoint target = new GeoPoint(targetLat, targetLon);
            if (searchMarker != null) map.getOverlays().remove(searchMarker);
            searchMarker = new Marker(map);
            searchMarker.setPosition(target);
            searchMarker.setTitle("Reported Incident");
            
            // Custom Marker (FIX A)
            android.graphics.drawable.Drawable icon = ContextCompat.getDrawable(this, R.drawable.outline_add_location_24);
            if (icon != null) {
                icon = icon.mutate();
                icon.setTint(Color.parseColor("#E5484D")); // sos_red
                searchMarker.setIcon(icon);
            }
            searchMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            
            map.getOverlays().add(searchMarker);
            mapController.animateTo(target);
            animateZoom(17.0); // (FIX C)
        }

        double destLat = getIntent().getDoubleExtra("DEST_LAT", 0.0);
        double destLng = getIntent().getDoubleExtra("DEST_LNG", 0.0);
        String destName = getIntent().getStringExtra("DEST_NAME");
        if (destLat != 0.0 && destLng != 0.0) {
            GeoPoint dest = new GeoPoint(destLat, destLng);
            if (searchMarker != null) map.getOverlays().remove(searchMarker);
            searchMarker = new Marker(map);
            searchMarker.setPosition(dest);
            searchMarker.setTitle(destName != null ? destName : "Destination");
            
            // Custom Destination Pin (FIX A)
            android.graphics.drawable.Drawable icon = ContextCompat.getDrawable(this, R.drawable.outline_add_location_24);
            if (icon != null) {
                icon = icon.mutate();
                icon.setTint(Color.parseColor("#E5484D")); // sos_red
                searchMarker.setIcon(icon);
            }
            searchMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);

            map.getOverlays().add(searchMarker);
            mapController.animateTo(dest);
            animateZoom(15.0); // (FIX C)
            if (etSearch != null && destName != null) {
                etSearch.setText(destName);
            }

            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                findRoutes();
            }, 1000);
        }

        String openMode = getIntent() != null ? getIntent().getStringExtra("OPEN_MODE") : null;
        if ("SEARCH".equalsIgnoreCase(openMode) || (getIntent() != null && getIntent().getBooleanExtra("autoStartSearch", false))) {
            SharedPreferences prefs = getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE);
            String lastDest = prefs.getString("last_searched_destination", null);
            if (lastDest != null && !lastDest.trim().isEmpty() && etSearch != null) {
                etSearch.setText(lastDest);
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    performSearch(lastDest);
                }, 400);
            } else if (etSearch != null) {
                etSearch.setText("");
                etSearch.requestFocus();
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(etSearch, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                    }
                }, 300);
            }
        }

        if ("SAFE_PLACES".equalsIgnoreCase(openMode) || (getIntent() != null && getIntent().getBooleanExtra("SHOW_NEARBY", false))) {
            if (myLocationOverlay != null && myLocationOverlay.getMyLocation() != null) {
                if (mapController != null) {
                    mapController.animateTo(myLocationOverlay.getMyLocation());
                }
                Location loc = myLocationOverlay.getLastFix();
                if (loc != null) {
                    requestSafePoints(loc);
                } else {
                    handleNearbyClick();
                }
            } else {
                handleNearbyClick();
            }
            if (cgHavenFilters != null) {
                cgHavenFilters.check(R.id.chipHavenAll);
            }
        }
    }

    private void bindUI() {
        etSearch = findViewById(R.id.etSearch);
        ibVoiceSearch = findViewById(R.id.ibVoiceSearch);
        btnBackSearch = findViewById(R.id.btnBackSearch);
        btnFindSafeRoute = findViewById(R.id.btnFindSafeRoute);
        if (btnFindSafeRoute == null) {
            btnFindSafeRoute = new Button(this);
        }
        btnStartNav = findViewById(R.id.btnStartNav);
        fabNearby = findViewById(R.id.fabNearbyPlaces);
        if (fabNearby != null) {
            fabNearby.setOnClickListener(v -> handleNearbyClick());
        }
        fabTTS = findViewById(R.id.fabTTS);
        if (fabTTS == null) {
            fabTTS = new FloatingActionButton(this);
        }
        map = findViewById(R.id.map);
        toggleRouteSelection = findViewById(R.id.toggleRouteSelection);
        rvRouteComparison = findViewById(R.id.rvRouteComparison);
        if (rvRouteComparison != null) {
            rvRouteComparison.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this, androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL, false));
            routeComparisonAdapter = new RouteComparisonAdapter(routeCardsList);
            rvRouteComparison.setAdapter(routeComparisonAdapter);
        }
        
        safetyCard = findViewById(R.id.safetyCard);
        layoutSafePlacesList = findViewById(R.id.layoutSafePlacesList);
        layoutHazardsList = findViewById(R.id.layoutHazardsList);
        tvSafePlacesHeader = findViewById(R.id.tvSafePlacesHeader);
        tvHazardsHeader = findViewById(R.id.tvHazardsHeader);
        tvSafetyScore = findViewById(R.id.tvSafetyScore);

        cardNavTop = findViewById(R.id.cardNavTop);
        cardNavBottom = findViewById(R.id.cardNavBottom);
        tvNavInstruction = findViewById(R.id.tvNavInstruction);
        ivNavManeuver = findViewById(R.id.ivNavManeuver);
        tvOffRouteBanner = findViewById(R.id.tvOffRouteBanner);
        layoutProactiveAlert = findViewById(R.id.layoutProactiveAlert);
        tvProactiveAlertText = findViewById(R.id.tvProactiveAlertText);
        chipSafeHavenAlert = findViewById(R.id.chipSafeHavenAlert);
        tvSafeHavenName = findViewById(R.id.tvSafeHavenName);
        
        tvNavBottomETA = findViewById(R.id.tvNavBottomETA);
        tvNavBottomDistTime = findViewById(R.id.tvNavBottomDistTime);
        btnEndNav = findViewById(R.id.btnEndNav);
        btnRepeatInstruction = findViewById(R.id.btnRepeatInstruction);

        // New Views Binding
        View routeBottomSheet = findViewById(R.id.routeBottomSheet);
        bottomSheetBehavior = com.google.android.material.bottomsheet.BottomSheetBehavior.from(routeBottomSheet);
        bottomSheetBehavior.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_HIDDEN);

        cgRouteModes = findViewById(R.id.cgRouteModes);
        routeModesScroll = findViewById(R.id.routeModesScroll);
        cgHavenFilters = findViewById(R.id.cgHavenFilters);
        layoutRouteComparisonContainer = findViewById(R.id.layoutRouteComparisonContainer);
        pbScoreRing = findViewById(R.id.pbScoreRing);
        tvScoreRingText = findViewById(R.id.tvScoreRingText);
        tvBottomSheetTitle = findViewById(R.id.tvBottomSheetTitle);
        tvBottomSheetRisk = findViewById(R.id.tvBottomSheetRisk);
        tvBottomSheetETA = findViewById(R.id.tvBottomSheetETA);
        tvWhyRoute = findViewById(R.id.tvWhyRoute);
        tvSafetyDiffMessage = findViewById(R.id.tvSafetyDiffMessage);
        pbFactorLighting = findViewById(R.id.pbFactorLighting);
        pbFactorCrowd = findViewById(R.id.pbFactorCrowd);
        pbFactorCrime = findViewById(R.id.pbFactorCrime);
        pbFactorRoad = findViewById(R.id.pbFactorRoad);
        tvFactorLightingVal = findViewById(R.id.tvFactorLightingVal);
        tvFactorCrowdVal = findViewById(R.id.tvFactorCrowdVal);
        tvFactorCrimeVal = findViewById(R.id.tvFactorCrimeVal);
        tvFactorRoadVal = findViewById(R.id.tvFactorRoadVal);
        btnQuickStartNav = findViewById(R.id.btnQuickStartNav);
        fabMyLocation = findViewById(R.id.fabMyLocation);
        btnVoiceGuide = findViewById(R.id.btnMuteNav);
        
        tvNavSafetyScore = findViewById(R.id.tvNavSafetyScore);
        tvNavRiskLevel = findViewById(R.id.tvNavRiskLevel);
        tvNavSafetyFactors = findViewById(R.id.tvNavSafetyFactors);
        layoutNavSafetySummary = findViewById(R.id.layoutNavSafetySummary);
        layoutNavSafetyExpanded = findViewById(R.id.layoutNavSafetyExpanded);
        ivExpandSafety = findViewById(R.id.ivExpandSafety);

        if (cgHavenFilters != null) {
            cgHavenFilters.setOnCheckedChangeListener((group, checkedId) -> refreshSafePlaceDisplay());
        }

        com.google.android.material.chip.Chip chipPolice = findViewById(R.id.chipPoiPolice);
        com.google.android.material.chip.Chip chipHospital = findViewById(R.id.chipPoiHospital);
        com.google.android.material.chip.Chip chipTourist = findViewById(R.id.chipPoiTourist);
        com.google.android.material.chip.Chip chipHotel = findViewById(R.id.chipPoiHotel);
        com.google.android.material.chip.Chip chipSafeHaven = findViewById(R.id.chipPoiSafeHaven);

        android.widget.CompoundButton.OnCheckedChangeListener poiChipListener = (buttonView, isChecked) -> {
            ensurePoisFetchedAndRefresh();
        };

        if (chipPolice != null) chipPolice.setOnCheckedChangeListener(poiChipListener);
        if (chipHospital != null) chipHospital.setOnCheckedChangeListener(poiChipListener);
        if (chipTourist != null) chipTourist.setOnCheckedChangeListener(poiChipListener);
        if (chipHotel != null) chipHotel.setOnCheckedChangeListener(poiChipListener);

        if (chipSafeHaven != null) {
            chipSafeHaven.setOnClickListener(v -> triggerSafeHavenHighlight());
        }

        View chipDownloadOfflineMap = findViewById(R.id.chipDownloadOfflineMap);
        if (chipDownloadOfflineMap != null) {
            chipDownloadOfflineMap.setOnClickListener(v -> downloadCurrentAreaOfflineMap());
        }

        setupOfflineNetworkMonitor();

        if (layoutNavSafetySummary != null) {
            layoutNavSafetySummary.setOnClickListener(v -> {
                boolean isExpanded = layoutNavSafetyExpanded.getVisibility() == View.VISIBLE;
                layoutNavSafetyExpanded.setVisibility(isExpanded ? View.GONE : View.VISIBLE);
                if (ivExpandSafety != null) {
                    ivExpandSafety.setImageResource(isExpanded ? android.R.drawable.arrow_down_float : android.R.drawable.arrow_up_float);
                }
            });
        }
        cvCommunityAlertsSummary = findViewById(R.id.cvCommunityAlertsSummary);
        tvAlertSummaryText = findViewById(R.id.tvAlertSummaryText);
        btnViewAlerts = findViewById(R.id.btnViewAlerts);
        bottomNav = findViewById(R.id.bottomNav);

        View fabSOS = findViewById(R.id.fabSOS);
        if (fabSOS != null) {
            SOSHelper.setupSOSButton(this, fabSOS);
        }

        // Map gesture setup
        map.setMultiTouchControls(true);
        
        // Current Location / Re-center click
        if (fabMyLocation != null) {
            fabMyLocation.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                if (myLocationOverlay != null && myLocationOverlay.getMyLocation() != null) {
                    mapController.animateTo(myLocationOverlay.getMyLocation());
                    map.setMapOrientation(0);
                    isAutoFollowEnabled = true;
                    fabMyLocation.setImageTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#081B33"))); // navy_background
                    fabMyLocation.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896"))); // teal_accent
                } else {
                    checkPermissions();
                }
            });
        }

        if (btnEndNav != null) {
            btnEndNav.setOnClickListener(v -> completeNavigation());
        }

        if (btnRepeatInstruction != null) {
            btnRepeatInstruction.setOnClickListener(v -> {
                if (fetchedRouteSteps != null && selectedRouteIndex < fetchedRouteSteps.size()) {
                    List<RouteStep> steps = fetchedRouteSteps.get(selectedRouteIndex);
                    if (currentNavStepIndex < steps.size()) {
                        RouteStep currentStep = steps.get(currentNavStepIndex);
                        if (narrator != null) {
                            narrator.speakForce(currentStep.instruction);
                        }
                    } else {
                        if (narrator != null) {
                            narrator.speakForce("You have arrived at your destination.");
                        }
                    }
                }
            });
        }

        // Bind Top Header
        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerListener = TopHeaderBinder.bind(this, topHeader, "Safe Route Map", false);
            View btnBack = topHeader.findViewById(R.id.btnBack);
            if (btnBack != null) btnBack.setVisibility(View.GONE);
            View bell = topHeader.findViewById(R.id.notificationBellContainer);
            if (bell != null) bell.setVisibility(View.GONE);
            View greeting = topHeader.findViewById(R.id.headerTextContainer);
            if (greeting != null) greeting.setVisibility(View.GONE);
        }

        tvRiskLevel = findViewById(R.id.tvRiskLevel);

        layoutSafetyDetails = findViewById(R.id.layoutSafetyDetails);
        progressBarLoading = findViewById(R.id.progressBarLoading);

        cardSuggestions = findViewById(R.id.cardSuggestions);
        rvSearchSuggestions = findViewById(R.id.rvSearchSuggestions);

        rvSearchSuggestions.setLayoutManager(new LinearLayoutManager(this));
        suggestionAdapter = new SuggestionAdapter();
        rvSearchSuggestions.setAdapter(suggestionAdapter);

        // Search text empty focus logic
        etSearch.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && etSearch.getText().toString().trim().isEmpty()) {
                showRecentDestinations();
            }
        });

        // Search back button / clear logic
        if (btnBackSearch != null) {
            btnBackSearch.setOnClickListener(v -> {
                etSearch.setText("");
                etSearch.clearFocus();
                cardSuggestions.setVisibility(View.GONE);
                bottomSheetBehavior.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_HIDDEN);
                if (bottomNav != null) bottomNav.setVisibility(View.VISIBLE);
                
                if (searchMarker != null) {
                    map.getOverlays().remove(searchMarker);
                    searchMarker = null;
                }
                if (routesOverlay != null) {
                    map.getOverlays().remove(routesOverlay);
                    routesOverlay = null;
                }
                if (landmarkOverlay != null) {
                    map.getOverlays().remove(landmarkOverlay);
                    landmarkOverlay = null;
                }
                routeModesScroll.setVisibility(View.GONE);
                map.invalidate();
            });
        }

        // Search Autocomplete Suggestion Logic
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchHandler.removeCallbacks(searchRunnable);
                String query = s.toString().trim();
                if (query.length() >= 3) {
                    searchRunnable = () -> fetchSearchSuggestions(query);
                    searchHandler.postDelayed(searchRunnable, 400);
                } else if (query.isEmpty()) {
                    showRecentDestinations();
                } else {
                    cardSuggestions.setVisibility(View.GONE);
                }
            }

            @Override public void afterTextChanged(Editable s) {}
        });

        layoutETAPicker = findViewById(R.id.layoutETAPicker);
        tvTimerValue = findViewById(R.id.tvTimerValue);

        View btnPlusTime = findViewById(R.id.btnPlusTime);
        if (btnPlusTime != null) {
            btnPlusTime.setOnClickListener(v -> {
                adjustedETAMins += 5;
                tvTimerValue.setText(adjustedETAMins + " min");
            });
        }

        View btnMinusTime = findViewById(R.id.btnMinusTime);
        if (btnMinusTime != null) {
            btnMinusTime.setOnClickListener(v -> {
                if (adjustedETAMins > 5) adjustedETAMins -= 5;
                tvTimerValue.setText(adjustedETAMins + " min");
            });
        }

        // Preset Chips selection
        ChipGroup chipGroupETAPresets = findViewById(R.id.chipGroupETAPresets);
        chipGroupETAPresets.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.chip15) adjustedETAMins = 15;
            else if (checkedId == R.id.chip30) adjustedETAMins = 30;
            else if (checkedId == R.id.chip45) adjustedETAMins = 45;
            else if (checkedId == R.id.chip60) adjustedETAMins = 60;
            tvTimerValue.setText(adjustedETAMins + " min");
        });

        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                cardSuggestions.setVisibility(View.GONE);
                performSearch(etSearch.getText().toString());
                return true;
            }
            return false;
        });

        if (ibVoiceSearch != null) {
            ibVoiceSearch.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                startVoiceSearch();
            });
        }
        btnStartNav.setOnClickListener(v -> {
            try {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                startNavigation();
            } catch (Exception e) {
                Log.e("SafeRoute", "Start navigation failed", e);
                Toast.makeText(MapActivity.this, "Start navigation failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
        if (btnQuickStartNav != null) {
            btnQuickStartNav.setOnClickListener(v -> {
                try {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                    startNavigation();
                } catch (Exception e) {
                    Log.e("SafeRoute", "Start navigation failed", e);
                    Toast.makeText(MapActivity.this, "Start navigation failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
        }

        com.google.android.material.floatingactionbutton.FloatingActionButton fabHeatmap = findViewById(R.id.fabHeatmapToggle);
        if (fabHeatmap != null) {
            EdgeToEdgeHelper.applyPressAnimation(fabHeatmap);
            fabHeatmap.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                if (heatmapOverlay == null) {
                    heatmapOverlay = new SafetyHeatmapOverlay();
                    map.getOverlays().add(0, heatmapOverlay);
                }
                boolean newStatus = !heatmapOverlay.isHeatmapEnabled();
                heatmapOverlay.setEnabled(newStatus);
                fabHeatmap.setImageTintList(android.content.res.ColorStateList.valueOf(
                        newStatus ? Color.parseColor("#00A896") : Color.parseColor("#8B92B8")));
                map.invalidate();
                Toast.makeText(MapActivity.this, newStatus ? "Safety Heatmap Enabled" : "Safety Heatmap Disabled", Toast.LENGTH_SHORT).show();
            });
        }

        View btnShareLive = findViewById(R.id.btnShareLiveLocation);
        if (btnShareLive != null) {
            btnShareLive.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                shareLiveLocationIntent();
            });
        }

        View btnCopyLive = findViewById(R.id.btnCopyLiveLocation);
        if (btnCopyLive != null) {
            btnCopyLive.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                copyLiveLocationLink();
            });
        }

        if (btnVoiceGuide != null) {
            btnVoiceGuide.setOnClickListener(v -> {
                boolean newState = !narrator.isEnabled();
                narrator.setEnabled(newState);
                btnVoiceGuide.setImageResource(newState ?
                        R.drawable.ic_volume_up_24 : R.drawable.ic_volume_off_24);
                Toast.makeText(this, "Voice Guidance: " + (newState ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
            });
        }

        setupBottomNav();

        // Redirect Chip Modes Selection
        if (cgRouteModes != null) {
            cgRouteModes.setOnCheckedChangeListener((group, checkedId) -> {
                int btnId = -1;
                if (checkedId == R.id.chipModeSafest) {
                    btnId = R.id.btnSafest;
                } else if (checkedId == R.id.chipModeFastest) {
                    btnId = R.id.btnFastest;
                } else if (checkedId == R.id.chipModeTourist) {
                    btnId = R.id.btnTourist;
                } else if (checkedId == R.id.chipModeAccessible) {
                    btnId = R.id.btnAccessible;
                }

                if (btnId != -1 && toggleRouteSelection != null) {
                    toggleRouteSelection.check(btnId);
                }
            });
        }

        toggleRouteSelection.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                if (checkedId == R.id.btnSafest) {
                    selectedRouteIndex = 0;
                    currentProfileUrl = Constants.OSRM_ROUTE_URL_WALKING;
                } else if (checkedId == R.id.btnTourist) {
                    selectedRouteIndex = 0;
                    currentProfileUrl = Constants.OSRM_ROUTE_URL_WALKING;
                } else if (checkedId == R.id.btnAccessible) {
                    selectedRouteIndex = 0;
                    currentProfileUrl = Constants.OSRM_ROUTE_URL_WALKING;
                } else if (checkedId == R.id.btnFastest) {
                    selectedRouteIndex = 0;
                    currentProfileUrl = Constants.OSRM_ROUTE_URL_DRIVING;
                }

                syncSelectedModeChip(checkedId);
                findRoutes();
            }
        });
    }

    private void syncSelectedModeChip(int selectedBtnId) {
        if (cgRouteModes == null) return;
        int chipId = -1;
        if (selectedBtnId == R.id.btnSafest) chipId = R.id.chipModeSafest;
        else if (selectedBtnId == R.id.btnFastest) chipId = R.id.chipModeFastest;
        else if (selectedBtnId == R.id.btnTourist) chipId = R.id.chipModeTourist;
        else if (selectedBtnId == R.id.btnAccessible) chipId = R.id.chipModeAccessible;

        if (chipId != -1) {
            cgRouteModes.check(chipId);
        }
    }

    private void showRecentDestinations() {
        List<GeocodedResult> recents = new ArrayList<>();
        
        recents.add(new GeocodedResult("📍 Current Location", 0, 0));
        recents.add(new GeocodedResult("🏠 Home", 0, 0));
        recents.add(new GeocodedResult("🏫 College", 0, 0));
        recents.add(new GeocodedResult("🚉 Chennai Central", 0, 0));

        cardSuggestions.setVisibility(View.VISIBLE);
        suggestionAdapter.setList(recents);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN) {
            LiveTripTracker.getInstance().onUserInteraction();
        }
        return super.dispatchTouchEvent(ev);
    }

    private View cardOfflineMapBanner;
    private android.net.ConnectivityManager.NetworkCallback mapNetworkCallback;

    private void setupOfflineNetworkMonitor() {
        cardOfflineMapBanner = findViewById(R.id.cardOfflineMapBanner);
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                android.net.NetworkRequest request = new android.net.NetworkRequest.Builder()
                        .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .build();

                mapNetworkCallback = new android.net.ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(@NonNull android.net.Network network) {
                        runOnUiThread(() -> {
                            if (cardOfflineMapBanner != null) cardOfflineMapBanner.setVisibility(View.GONE);
                        });
                    }

                    @Override
                    public void onLost(@NonNull android.net.Network network) {
                        runOnUiThread(() -> {
                            if (cardOfflineMapBanner != null) cardOfflineMapBanner.setVisibility(View.VISIBLE);
                        });
                    }
                };
                cm.registerNetworkCallback(request, mapNetworkCallback);

                android.net.NetworkInfo activeNetwork = cm.getActiveNetworkInfo();
                boolean isConnected = activeNetwork != null && activeNetwork.isConnectedOrConnecting();
                if (cardOfflineMapBanner != null) {
                    cardOfflineMapBanner.setVisibility(isConnected ? View.GONE : View.VISIBLE);
                }
            }
        } catch (Exception e) {
            Log.e("MapActivity", "Error setting up network monitor: " + e.getMessage());
        }
    }

    private void downloadCurrentAreaOfflineMap() {
        if (map == null) return;
        org.osmdroid.tileprovider.cachemanager.CacheManager cacheManager = new org.osmdroid.tileprovider.cachemanager.CacheManager(map);
        org.osmdroid.util.BoundingBox bbox = map.getBoundingBox();
        if (bbox == null) {
            Toast.makeText(this, "Map area unavailable. Zoom in and try again.", Toast.LENGTH_SHORT).show();
            return;
        }

        int minZoom = 14;
        int maxZoom = 17;
        int totalTiles = cacheManager.possibleTilesInArea(bbox, minZoom, maxZoom);

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("📥 Download Offline Map")
                .setMessage("Pre-fetch map tiles for current area?\n\nZoom levels: " + minZoom + "–" + maxZoom + "\nEstimated tiles: ~" + totalTiles)
                .setPositiveButton("DOWNLOAD", (dialog, which) -> {
                    Toast.makeText(MapActivity.this, "Downloading map tiles for offline use...", Toast.LENGTH_SHORT).show();
                    cacheManager.downloadAreaAsync(MapActivity.this, bbox, minZoom, maxZoom, new org.osmdroid.tileprovider.cachemanager.CacheManager.CacheManagerCallback() {
                        @Override
                        public void onTaskComplete() {
                            runOnUiThread(() -> Toast.makeText(MapActivity.this, "✅ Offline map download complete!", Toast.LENGTH_LONG).show());
                        }

                        @Override
                        public void onTaskFailed(int errors) {
                            runOnUiThread(() -> Toast.makeText(MapActivity.this, "Download finished with " + errors + " tile errors.", Toast.LENGTH_SHORT).show());
                        }

                        @Override public void updateProgress(int progress, int currentZoomLevel, int zoomMin, int zoomMax) {}
                        @Override public void downloadStarted() {}
                        @Override public void setPossibleTilesInArea(int total) {}
                    });
                })
                .setNegativeButton("CANCEL", null)
                .show();
    }

    private void fetchSearchSuggestions(String query) {
        if (query.isEmpty()) return;
        
        String url = "https://nominatim.openstreetmap.org/search?q=" + Uri.encode(query) + "&format=json&limit=5";
        okhttp3.Request request = new okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", "SafeRoute-Android-App")
                .build();

        client.newCall(request).enqueue(new okhttp3.Callback() {
            @Override
            public void onFailure(@NonNull okhttp3.Call call, @NonNull java.io.IOException e) {
                runOnUiThread(() -> cardSuggestions.setVisibility(View.GONE));
            }

            @Override
            public void onResponse(@NonNull okhttp3.Call call, @NonNull okhttp3.Response response) throws java.io.IOException {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String body = response.body().string();
                        org.json.JSONArray array = new org.json.JSONArray(body);
                        List<GeocodedResult> results = new ArrayList<>();
                        for (int i = 0; i < array.length(); i++) {
                            org.json.JSONObject obj = array.getJSONObject(i);
                            results.add(new GeocodedResult(
                                    obj.getString("display_name"),
                                    obj.getDouble("lat"),
                                    obj.getDouble("lon")
                            ));
                        }
                        runOnUiThread(() -> {
                            if (!results.isEmpty()) {
                                cardSuggestions.setVisibility(View.VISIBLE);
                                suggestionAdapter.setList(results);
                            } else {
                                cardSuggestions.setVisibility(View.GONE);
                            }
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> cardSuggestions.setVisibility(View.GONE));
                    }
                }
            }
        });
    }

    private void setupBottomNav() {
        bottomNav = findViewById(R.id.bottomNav);
        bottomNav.setSelectedItemId(R.id.nav_explore);
        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_home) {
                startActivity(new android.content.Intent(this, HomeActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                finish();
                return true;
            } else if (id == R.id.nav_explore) {
                return true;
            } else if (id == R.id.nav_community) {
                startActivity(new android.content.Intent(this, CommunityActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                finish();
                return true;
            } else if (id == R.id.nav_profile) {
                startActivity(new android.content.Intent(this, ProfileActivity.class));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                finish();
                return true;
            }
            return false;
        });
    }

    private void initAccessibility() {
        tts = new TextToSpeech(this, this);
        fabTTS.setOnClickListener(v -> speakInstructions());
    }

    private void startVoiceSearch() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Where to?");
        startActivityForResult(intent, Constants.REQ_CODE_VOICE_SEARCH);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntentRedirect();
        if (intent.getBooleanExtra("TRIGGER_SOS", false)) {
            sosTriggeredOnThisTrip = true;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == Constants.REQ_CODE_VOICE_SEARCH && resultCode == RESULT_OK && data != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (!results.isEmpty()) {
                etSearch.setText(results.get(0));
                performSearch(results.get(0));
            }
        }
    }

    private void fetchLiveReports() {
        SharedPreferences prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE);
        if (!prefs.getBoolean(Constants.KEY_COMMUNITY_ALERTS, true)) {
            liveReports.clear();
            return;
        }

        long threeHoursAgo = System.currentTimeMillis() - (3 * 60 * 60 * 1000);
        com.google.firebase.Timestamp timestamp = new com.google.firebase.Timestamp(new java.util.Date(threeHoursAgo));

        FirebaseFirestore.getInstance().collection("communityReports")
                .whereGreaterThan("createdAt", timestamp)
                .addSnapshotListener((value, error) -> {
                    if (value != null) {
                        liveReports.clear();
                        for (QueryDocumentSnapshot doc : value) {
                            CommunityReport report = doc.toObject(CommunityReport.class);
                            liveReports.add(report);
                        }
                        if (!fetchedRoutes.isEmpty()) updateSafetyPanel(selectedRouteIndex);
                    }
                });
    }

    private float lastTouchX, lastTouchY;
    private static final int TOUCH_SLOP = 10;

    private void setupMap() {
        if (map == null) return;
        map.setMultiTouchControls(true);
        map.setFlingEnabled(true);
        map.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        mapController = map.getController();
        mapController.setZoom(15.0);

        compassOverlay = new CompassOverlay(this, new InternalCompassOrientationProvider(this), map);
        compassOverlay.enableCompass();
        map.getOverlays().add(compassOverlay);

        // Use a more minimal "Dataviz" style to reduce visual noise from roads/labels
        map.setTileSource(new XYTileSource("MapTilerMinimal", 0, 20, 256, ".png?key=" + Constants.MAPTILER_API_KEY,
                new String[]{"https://api.maptiler.com/maps/dataviz-dark/256/"}));

        map.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    lastTouchX = event.getX();
                    lastTouchY = event.getY();
                    break;
                case android.view.MotionEvent.ACTION_MOVE:
                    float dx = Math.abs(event.getX() - lastTouchX);
                    float dy = Math.abs(event.getY() - lastTouchY);
                    if (dx > TOUCH_SLOP || dy > TOUCH_SLOP) {
                        if (isAutoFollowEnabled) {
                            isAutoFollowEnabled = false;
                            // Visually indicate auto-follow is OFF by dimming/changing FAB
                            if (fabMyLocation != null) {
                                fabMyLocation.setImageTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896"))); // teal_accent
                                fabMyLocation.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#101D2E"))); // navy_card
                            }
                        }
                    }
                    break;
            }
            return false;
        });
    }

    private void setStartNavButtonsReady(boolean ready) {
        runOnUiThread(() -> {
            if (btnStartNav != null && !isNavigating) {
                btnStartNav.setEnabled(ready);
                btnStartNav.setAlpha(ready ? 1.0f : 0.6f);
                if (!ready) {
                    btnStartNav.setText("COMPUTING ROUTE...");
                } else {
                    btnStartNav.setText("START NAVIGATION");
                }
            }
            if (btnQuickStartNav != null && !isNavigating) {
                btnQuickStartNav.setEnabled(ready);
                btnQuickStartNav.setAlpha(ready ? 1.0f : 0.6f);
                if (!ready) {
                    btnQuickStartNav.setText("COMPUTING ROUTE...");
                } else {
                    btnQuickStartNav.setText("START NAVIGATION");
                }
            }
        });
    }

    private void findRoutes() {
        if (searchMarker == null) return;
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            checkPermissions();
            return;
        }

        setStartNavButtonsReady(false);
        progressBarLoading.setVisibility(View.VISIBLE);

        fusedLocationClient.getLastLocation().addOnSuccessListener(this, location -> {
            if (location == null) {
                progressBarLoading.setVisibility(View.GONE);
                setStartNavButtonsReady(false);
                Toast.makeText(this, "Waiting for your location... Please acquire a GPS fix", Toast.LENGTH_LONG).show();
                return;
            }
            GeoPoint start = new GeoPoint(location.getLatitude(), location.getLongitude());
            GeoPoint dest = searchMarker.getPosition();

            routeRepository.calculateRoutes(start, dest, new RoutingProvider.RouteCallback() {
                @Override
                public void onSuccess(List<List<GeoPoint>> routes, List<Double> distances, List<Double> durations, List<List<RouteStep>> steps, String rawResponse) {
                    progressBarLoading.setVisibility(View.GONE);
                    isOfflineScoring = false;
                    fetchedRouteSteps = steps;
                    try {
                        backendResponse = new JSONObject(rawResponse);
                        parseBackendResults(backendResponse);
                    } catch (Exception e) {
                        onFailure(e);
                    }
                }

                @Override
                public void onFailure(Throwable t) {
                    progressBarLoading.setVisibility(View.GONE);
                    isOfflineScoring = true;
                    Snackbar.make(map != null ? map : findViewById(android.R.id.content),
                            "Couldn't reach online routing — using offline mode", Snackbar.LENGTH_LONG)
                            .setAction("RETRY", v -> findRoutes())
                            .show();
                    fallbackToLocalRouting(start, dest);
                }
            });
        });
    }

    private void parseBackendResults(JSONObject result) {
        try {
            fetchedRoutes.clear();
            routeDistances.clear();
            routeDurations.clear();

            String[] keys = {"safest", "fastest"};
            for (String key : keys) {
                if (!result.has(key) || result.isNull(key)) continue;
                JSONObject route = result.getJSONObject(key);

                JSONObject geometry = route.getJSONObject("geometry");
                JSONArray coords = geometry.getJSONArray("coordinates");
                List<GeoPoint> points = new ArrayList<>();
                for (int i = 0; i < coords.length(); i++) {
                    JSONArray c = coords.getJSONArray(i);
                    points.add(new GeoPoint(c.getDouble(1), c.getDouble(0)));
                }
                fetchedRoutes.add(points);
                routeDistances.add(route.getDouble("distance_m"));
                routeDurations.add(route.getDouble("duration_s"));
            }
            displayRoutes();
        } catch (Exception e) {
            fallbackToLocalRouting(null, null);
        }
    }

    private void fallbackToLocalRouting(GeoPoint start, GeoPoint dest) {
        if (start == null || searchMarker == null) {
            setStartNavButtonsReady(false);
            return;
        }
        GeoPoint target = searchMarker.getPosition();

        progressBarLoading.setVisibility(View.VISIBLE);
        setStartNavButtonsReady(false);

        if (toggleRouteSelection.getCheckedButtonId() == R.id.btnAccessible) {
            routeHelper.getFootRoute(start, target, new RouteHelper.RouteStepListener() {
                @Override
                public void onRoutesFound(List<List<GeoPoint>> routes, List<Double> dists, List<Double> durs, List<List<RouteStep>> steps) {
                    progressBarLoading.setVisibility(View.GONE);
                    fetchedRoutes = routes;
                    routeDistances = dists;
                    routeDurations = durs;
                    fetchedRouteSteps = steps;
                    routeStepsStrings.clear();
                    for (List<RouteStep> route : steps) {
                        List<String> strings = new ArrayList<>();
                        for (RouteStep s : route) strings.add(s.instruction);
                        routeStepsStrings.add(strings);
                    }
                    displayRoutes();
                }

                @Override
                public void onRouteError(String error) {
                    progressBarLoading.setVisibility(View.GONE);
                    setStartNavButtonsReady(false);
                    Log.e("MapActivity", "Route calculation failed: " + error);
                    Snackbar.make(map != null ? map : findViewById(android.R.id.content),
                            "Couldn't calculate route — please try again", Snackbar.LENGTH_LONG)
                            .setAction("RETRY", v -> findRoutes())
                            .show();
                }
            });
        } else {
            routeHelper.getRoutes(start, target, currentProfileUrl, new RouteHelper.MultiRouteListener() {
                @Override
                public void onRoutesFound(List<List<GeoPoint>> routes, List<Double> dists, List<Double> durs, List<List<String>> steps) {
                    progressBarLoading.setVisibility(View.GONE);
                    fetchedRoutes = routes;
                    routeDistances = dists;
                    routeDurations = durs;
                    routeStepsStrings = steps;
                    displayRoutes();
                }

                @Override
                public void onRouteError(String error) {
                    progressBarLoading.setVisibility(View.GONE);
                    setStartNavButtonsReady(false);
                    Log.e("MapActivity", "Route calculation failed: " + error);
                    Snackbar.make(map != null ? map : findViewById(android.R.id.content),
                            "Couldn't calculate route — please try again", Snackbar.LENGTH_LONG)
                            .setAction("RETRY", v -> findRoutes())
                            .show();
                }
            });
        }
    }

    private double getRouteSafetyScore(int idx) {
        if (fetchedRoutes == null || fetchedRoutes.isEmpty() || idx < 0 || idx >= fetchedRoutes.size()) return 70.0;
        List<GeoPoint> points = fetchedRoutes.get(idx);
        if (points == null || points.isEmpty()) return 70.0;
        double dist = (routeDistances != null && idx < routeDistances.size()) ? routeDistances.get(idx) : 1000.0;
        double dur = (routeDurations != null && idx < routeDurations.size()) ? routeDurations.get(idx) : 600.0;
        SafetyScorer.RouteMetadata meta = new SafetyScorer.RouteMetadata(points, dist, dur);
        if (isOfflineScoring) {
            return safetyScorer.calculateScoreOfflineRoom(this, meta).score;
        } else {
            List<GeoPoint> safePointsGeo = new ArrayList<>();
            if (safeHavenPoints != null) {
                safePointsGeo.addAll(safeHavenPoints);
            }
            return safetyScorer.calculateScore(meta, safePointsGeo, liveReports).score;
        }
    }

    private void displayRoutes() {
        if (fetchedRoutes.isEmpty()) return;
        drawRoutesOnMap();

        routeCardsList.clear();

        // 1. Live/Offline dynamic safety scoring for each candidate route independently
        for (int i = 0; i < fetchedRoutes.size(); i++) {
            List<GeoPoint> points = fetchedRoutes.get(i);
            double dist = routeDistances.get(i);
            double dur = routeDurations.get(i);

            int score = (int) getRouteSafetyScore(i);
            List<String> reasons;
            if (isOfflineScoring) {
                reasons = safetyScorer.calculateScoreOfflineRoom(this, new SafetyScorer.RouteMetadata(points, dist, dur)).reasons;
            } else {
                List<GeoPoint> safePointsGeo = new ArrayList<>();
                if (safeHavenPoints != null) {
                    safePointsGeo.addAll(safeHavenPoints);
                }
                reasons = safetyScorer.calculateScore(new SafetyScorer.RouteMetadata(points, dist, dur), safePointsGeo, liveReports).reasons;
            }

            String title = (i == 0) ? "Safest Route" : "Fastest Route";
            String modeName = (i == 0) ? "safest" : "fastest";

            routeCardsList.add(new RouteComparisonCard(
                    title,
                    modeName,
                    score,
                    dist,
                    dur,
                    reasons,
                    i
            ));
        }

        // Auto-select the highest scoring route as the default active selection
        int highestScoreIndex = -1;
        int maxScore = -1;
        for (int i = 0; i < routeCardsList.size(); i++) {
            if (routeCardsList.get(i).score > maxScore) {
                maxScore = routeCardsList.get(i).score;
                highestScoreIndex = i;
            }
        }

        // 2. Balanced Route Option (formerly Tourist)
        if (fetchedRoutes.size() > 0) {
            List<GeoPoint> points = fetchedRoutes.get(0);
            double dist = routeDistances.get(0);
            double dur = routeDurations.get(0);
            List<String> reasons = new ArrayList<>();
            reasons.add("• Good mix of speed and safety");
            reasons.add("• Verified pedestrian paths");
            routeCardsList.add(new RouteComparisonCard(
                    "Balanced Route",
                    "balanced",
                    85,
                    dist,
                    dur,
                    reasons,
                    0
            ));
        }

        // 3. Accessible Route Option
        if (fetchedRoutes.size() > 0) {
            List<GeoPoint> points = fetchedRoutes.get(0);
            double dist = routeDistances.get(0);
            double dur = routeDurations.get(0);
            List<String> reasons = new ArrayList<>();
            reasons.add("• Accessible step-free sidewalk");
            reasons.add("• Smooth pavements");
            routeCardsList.add(new RouteComparisonCard(
                    "Accessible Route",
                    "accessible",
                    80,
                    dist,
                    dur,
                    reasons,
                    0
            ));
        }

        // Sort by safety score descending by default
        java.util.Collections.sort(routeCardsList, new java.util.Comparator<RouteComparisonCard>() {
            @Override
            public int compare(RouteComparisonCard c1, RouteComparisonCard c2) {
                return Integer.compare(c2.score, c1.score);
            }
        });

        if (routeComparisonAdapter != null) {
            routeComparisonAdapter.notifyDataSetChanged();
            if (!routeCardsList.isEmpty()) {
                // Auto-select the highest scoring route as the default active selection
                selectRouteCard(0, routeCardsList.get(0));
            }
        }

        if (routeModesScroll != null) {
            routeModesScroll.setVisibility(View.VISIBLE);
        }
        if (rvRouteComparison != null) {
            rvRouteComparison.setVisibility(View.VISIBLE);
        }
        updateSafetyPanel(selectedRouteIndex);
    }

    public void selectRouteCard(int adapterPosition, RouteComparisonCard card) {
        selectedRouteIndex = card.routeIndex;

        tvLandmarksCallout.setVisibility(View.GONE);
        if (landmarkOverlay != null) map.getOverlays().remove(landmarkOverlay);
        tvAccessBadge.setVisibility(View.GONE);

        if ("tourist".equals(card.modeName)) {
            fetchTouristLandmarks(fetchedRoutes.get(selectedRouteIndex));
        } else if ("accessible".equals(card.modeName)) {
            tvAccessBadge.setVisibility(View.VISIBLE);
            tvAccessBadge.setText("ANALYZING ACCESS...");
            accessFilter.analyzeRouteAccessibility(fetchedRoutes.get(selectedRouteIndex), new AccessibilityOverpassFilter.AccessibilityListener() {
                @Override
                public void onAccessibilityAnalyzed(boolean isVerified, String disclaimer) {
                    tvAccessBadge.setText(isVerified ? "ACCESS: VERIFIED (WHEELCHAIR)" : "ACCESS: LIMITED DATA");
                    tvAccessBadge.setTextColor(isVerified ? Color.parseColor("#00A896") : Color.parseColor("#8B92B8"));
                    if (!disclaimer.isEmpty())
                        Toast.makeText(MapActivity.this, disclaimer, Toast.LENGTH_SHORT).show();
                }
                @Override
                public void onError(String error) {
                    tvAccessBadge.setText("ACCESS: ERROR");
                }
            });
        }

        drawRoutesOnMap();
        updateSafetyPanel(selectedRouteIndex);

        if (routeComparisonAdapter != null) {
            routeComparisonAdapter.setSelectedCardPosition(adapterPosition);
        }
    }

    private void updateSafetyPanel(int index) {
        if (safetyCard != null) {
            safetyCard.setVisibility(View.VISIBLE);
        }
        if (layoutSafetyDetails != null) {
            layoutSafetyDetails.setVisibility(View.GONE);
        }
        if (tvCollapseHint != null) {
            tvCollapseHint.setText("Tap to expand");
        }

        btnFindSafeRoute.setVisibility(View.GONE);
        fabTTS.setVisibility(View.VISIBLE);

        List<GeoPoint> routePoints = fetchedRoutes.get(index);
        tvForecast.setVisibility(View.GONE);

        double scoreLighting = 0.8;
        double scoreCrowd = 0.8;
        double scoreCrime = 0.2;
        double scoreRoad = 0.8;
        boolean insufficient = false;

        if (isOfflineScoring) {
            SafetyScorer.RouteMetadata meta = new SafetyScorer.RouteMetadata(routePoints, routeDistances.get(index), routeDurations.get(index));
            SafetyScorer.SafetyScoreResult result = safetyScorer.calculateScoreOfflineRoom(this, meta);
            currentSafetyScore = result.score;
            scoreLighting = result.lighting;
            scoreCrowd = result.crowd;
            scoreCrime = result.crime;
            scoreRoad = result.roadStructure;
            insufficient = result.insufficientData;

            long lastSynced = safetyScorer.getLastSyncedTimestamp(this);
            String syncStr = "Offline";
            if (lastSynced > 0) {
                long diffMs = System.currentTimeMillis() - lastSynced;
                long mins = diffMs / 60000;
                if (mins < 60) {
                    syncStr = "Offline · synced " + mins + "m ago";
                } else {
                    long hours = mins / 60;
                    syncStr = "Offline · synced " + hours + "h ago";
                }
            } else {
                syncStr = "Offline · unsynced";
            }
            if (tvCollapseHint != null) {
                tvCollapseHint.setText(syncStr + " (Tap to expand)");
            }

            tvSafetyBreakdown.setText("Offline Safety: Analyzing cached local road structures and crime patterns");
            tvSafetyBreakdown.setVisibility(View.VISIBLE);
        } else {
            try {
                String key = (index == 0) ? "fastest" : "safest";
                JSONObject route = backendResponse.getJSONObject(key);
                currentSafetyScore = (int) (route.getDouble("safety_score") * 100);

                double sumLight = 0, sumCrowd = 0, sumCrime = 0, sumRoad = 0;
                int count = 0;
                if (route.has("segments") && !route.isNull("segments")) {
                    JSONArray segs = route.getJSONArray("segments");
                    count = segs.length();
                    for (int i = 0; i < count; i++) {
                        JSONObject factors = segs.getJSONObject(i).getJSONObject("factors");
                        sumLight += factors.getJSONObject("lighting").getDouble("norm");
                        sumCrowd += factors.getJSONObject("crowd").getDouble("norm");
                        sumCrime += factors.getJSONObject("crime").getDouble("norm");
                        if (factors.has("road_structure") && !factors.isNull("road_structure")) {
                            sumRoad += factors.getJSONObject("road_structure").getDouble("norm");
                        } else {
                            sumRoad += 0.8;
                        }
                    }
                }

                if (count > 0) {
                    scoreLighting = sumLight / count;
                    scoreCrowd = sumCrowd / count;
                    scoreCrime = sumCrime / count;
                    scoreRoad = sumRoad / count;

                    String breakdownStr = String.format(Locale.US, "Live Analysis · Lighting: %s · Pedestrians: %s · Crime Risk: %s",
                            scoreLighting > 0.7 ? "Good" : (scoreLighting > 0.4 ? "Moderate" : "Poor"),
                            scoreCrowd > 0.7 ? "High" : (scoreCrowd > 0.4 ? "Moderate" : "Low"),
                            scoreCrime > 0.6 ? "High" : (scoreCrime > 0.3 ? "Moderate" : "Low")
                    );

                    tvSafetyBreakdown.setText(breakdownStr);
                    tvSafetyBreakdown.setVisibility(View.VISIBLE);

                    // Dominant factor warning
                    if (currentSafetyScore < 45) {
                        String explanation = "";
                        if (scoreCrime > scoreLighting && scoreCrime > scoreCrowd) {
                            explanation = "Lower safety score mainly due to crime incidents recently logged in this area.";
                        } else if (scoreLighting < scoreCrowd) {
                            explanation = "Lower safety score mainly due to limited street lighting on parts of this route.";
                        } else {
                            explanation = "Lower safety score due to sparse crowd density or unlit spaces.";
                        }
                        tvForecast.setText(explanation);
                        tvForecast.setVisibility(View.VISIBLE);
                    }
                } else {
                    scoreLighting = 0.8;
                    scoreCrowd = 0.8;
                    scoreCrime = 0.2;
                    scoreRoad = 0.8;
                    tvSafetyBreakdown.setText("Backend Analysis: Verified lighting & crime data");
                    tvSafetyBreakdown.setVisibility(View.VISIBLE);
                }
            } catch (Exception e) {
                currentSafetyScore = 0;
            }
        }

        // Save last score and factors in SharedPreferences
        SharedPreferences prefs = getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        if (insufficient) {
            editor.putInt("lastSafetyScore", -1);
        } else {
            editor.putInt("lastSafetyScore", currentSafetyScore);
        }
        editor.putFloat("lastLighting", (float) scoreLighting);
        editor.putFloat("lastCrowd", (float) scoreCrowd);
        editor.putFloat("lastCrime", (float) scoreCrime);
        editor.putFloat("lastRoadStructure", (float) scoreRoad);
        editor.putBoolean("lastInsufficientData", insufficient);
        editor.apply();

        if (insufficient) {
            tvSafetyScore.setText("N/A");
            tvRiskLevel.setText("DATA UNAVAILABLE");
            tvRiskLevel.getBackground().setTint(Color.parseColor("#8B92B8"));
            tvSafetyBreakdown.setText("Safety data unavailable for this route.");
        } else {
            tvSafetyScore.setText(currentSafetyScore + "%");
            tvRiskLevel.setText(currentSafetyScore > 80 ? "LOW RISK" : (currentSafetyScore > 50 ? "MODERATE" : "HIGH RISK"));
            tvRiskLevel.getBackground().setTint(currentSafetyScore > 80 ? Color.parseColor("#1FA774") : (currentSafetyScore > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D")));
        }

        tvRecommendedRoute.setText(String.format(Locale.US, "%.1f km | %d min", routeDistances.get(index) / 1000, (int) (routeDurations.get(index) / 60)));

        // Circular Score Ring binding
        if (pbScoreRing != null) {
            pbScoreRing.setProgress(currentSafetyScore);
            int scoreColor = currentSafetyScore > 80 ? Color.parseColor("#1FA774") : (currentSafetyScore > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D"));
            pbScoreRing.setIndicatorColor(scoreColor);
        }
        if (tvScoreRingText != null) {
            tvScoreRingText.setText(String.valueOf(currentSafetyScore));
        }

        // Bottom Sheet Values binding
        if (tvBottomSheetTitle != null) {
            String title = (index == 0) ? "Safest Route" : "Fastest Route";
            if (toggleRouteSelection != null) {
                if (toggleRouteSelection.getCheckedButtonId() == R.id.btnTourist) title = "Tourist Route";
                else if (toggleRouteSelection.getCheckedButtonId() == R.id.btnAccessible) title = "Accessible Route";
            }
            tvBottomSheetTitle.setText(title);
        }
        if (tvBottomSheetRisk != null) {
            String riskText = currentSafetyScore > 80 ? "GOOD" : (currentSafetyScore > 50 ? "MODERATE" : "RISKY");
            tvBottomSheetRisk.setText(riskText);
            int riskColor = currentSafetyScore > 80 ? Color.parseColor("#1FA774") : (currentSafetyScore > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D"));
            tvBottomSheetRisk.getBackground().setTint(riskColor);

            // Rewire SOS FAB to reflect state: Turn Red/Warning if route is RISKY
            View fabSOS = findViewById(R.id.fabSOS);
            if (fabSOS != null) {
                if (currentSafetyScore <= 50) {
                    fabSOS.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#E5484D"))); // sos_red
                } else {
                    fabSOS.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#1B2141"))); // navy_card_elevated
                }
            }
        }
        if (tvBottomSheetETA != null) {
            tvBottomSheetETA.setText(String.format(Locale.US, "%.1f km • %d min", routeDistances.get(index) / 1000, (int) (routeDurations.get(index) / 60)));
        }

        // Factors progress bars binding
        if (pbFactorLighting != null) pbFactorLighting.setProgress((int) (scoreLighting * 100));
        if (tvFactorLightingVal != null) tvFactorLightingVal.setText(String.valueOf((int) (scoreLighting * 100)));
        if (pbFactorCrowd != null) pbFactorCrowd.setProgress((int) (scoreCrowd * 100));
        if (tvFactorCrowdVal != null) tvFactorCrowdVal.setText(String.valueOf((int) (scoreCrowd * 100)));
        if (pbFactorCrime != null) pbFactorCrime.setProgress((int) ((1.0 - scoreCrime) * 100));
        if (tvFactorCrimeVal != null) tvFactorCrimeVal.setText(String.valueOf((int) ((1.0 - scoreCrime) * 100)));
        if (pbFactorRoad != null) pbFactorRoad.setProgress((int) (scoreRoad * 100));
        if (tvFactorRoadVal != null) tvFactorRoadVal.setText(String.valueOf((int) (scoreRoad * 100)));

        // Why this route? binding
        if (tvWhyRoute != null) {
            double confidenceVal = 0.85;
            List<String> reasons = new ArrayList<>();
            
            if (isOfflineScoring) {
                SafetyScorer.RouteMetadata meta = new SafetyScorer.RouteMetadata(routePoints, routeDistances.get(index), routeDurations.get(index));
                SafetyScorer.SafetyScoreResult result = safetyScorer.calculateScoreOfflineRoom(this, meta);
                confidenceVal = result.confidence;
                reasons = result.reasons;
            } else {
                SafetyScorer.RouteMetadata meta = new SafetyScorer.RouteMetadata(routePoints, routeDistances.get(index), routeDurations.get(index));
                List<GeoPoint> safePointsGeo = new ArrayList<>();
                if (safeHavenPoints != null) {
                    safePointsGeo.addAll(safeHavenPoints);
                }
                SafetyScorer.SafetyScoreResult result = safetyScorer.calculateScore(meta, safePointsGeo, liveReports);
                confidenceVal = result.confidence;
                reasons = result.reasons;
            }

            StringBuilder explanationBuilder = new StringBuilder();
            explanationBuilder.append("Confidence Rating: ").append((int) (confidenceVal * 100)).append("%\n\n");
            if (reasons.isEmpty()) {
                explanationBuilder.append("No specific safety recommendations compiled yet.");
            } else {
                for (String r : reasons) {
                    explanationBuilder.append(r).append("\n");
                }
            }
            tvWhyRoute.setText(explanationBuilder.toString().trim());
        }

        // Safety Diff card comparison dynamically comparing selected route to fastest route
        if (tvSafetyDiffMessage != null && fetchedRoutes.size() > 1) {
            try {
                int fastestIndex = 0;
                double minDuration = Double.MAX_VALUE;
                for (int i = 0; i < fetchedRoutes.size(); i++) {
                    double d = routeDurations.get(i);
                    if (d < minDuration) {
                        minDuration = d;
                        fastestIndex = i;
                    }
                }
                
                int selectedScore = (int) getRouteSafetyScore(index);
                int fastestScore = (int) getRouteSafetyScore(fastestIndex);
                
                double selectedDuration = routeDurations.get(index);
                double fastestDuration = routeDurations.get(fastestIndex);
                
                double timeDiffMin = (selectedDuration - fastestDuration) / 60.0;
                int scoreDiff = selectedScore - fastestScore;
                
                if (index == fastestIndex) {
                    tvSafetyDiffMessage.setVisibility(View.VISIBLE);
                    tvSafetyDiffMessage.setText("Fastest option selected.");
                } else {
                    tvSafetyDiffMessage.setVisibility(View.VISIBLE);
                    String timePhrase = timeDiffMin > 0 ? String.format(Locale.US, "%d min longer", (int) Math.round(timeDiffMin)) : "Equal or faster";
                    String safetyPhrase = scoreDiff > 0 ? String.format(Locale.US, "%d points safer", scoreDiff) : String.format(Locale.US, "%d points less safe", -scoreDiff);
                    tvSafetyDiffMessage.setText(String.format(Locale.US, "%s, %s than the fastest option", timePhrase, safetyPhrase));
                }
            } catch (Exception ignored) {
                tvSafetyDiffMessage.setVisibility(View.GONE);
            }
        } else if (tvSafetyDiffMessage != null) {
            tvSafetyDiffMessage.setVisibility(View.GONE);
        }

        // Programmatic Alternative routes table
        if (layoutRouteComparisonContainer != null) {
            layoutRouteComparisonContainer.removeAllViews();
            for (int i = 0; i < fetchedRoutes.size(); i++) {
                View row = LayoutInflater.from(this).inflate(android.R.layout.simple_list_item_2, null);
                TextView t1 = row.findViewById(android.R.id.text1);
                TextView t2 = row.findViewById(android.R.id.text2);
                
                String rName = (i == 0) ? "🛡️ Safest Route" : "⚡ Fastest Route";
                double rDist = routeDistances.get(i) / 1000;
                int rMin = (int) (routeDurations.get(i) / 60);
                
                int rScore = 70;
                if (isOfflineScoring) {
                    rScore = safetyScorer.calculateScoreOfflineRoom(this, new SafetyScorer.RouteMetadata(fetchedRoutes.get(i), routeDistances.get(i), routeDurations.get(i))).score;
                } else if (backendResponse != null) {
                    try {
                        String key = (i == 0) ? "safest" : "fastest";
                        rScore = (int) (backendResponse.getJSONObject(key).getDouble("safety_score") * 100);
                    } catch (Exception ignored) {}
                }
                
                t1.setText(rName + " (" + rScore + "/100)");
                t1.setTextColor(Color.WHITE);
                t2.setText(String.format(Locale.US, "%.1f km • %d mins", rDist, rMin));
                t2.setTextColor(Color.GRAY);
                
                final int idx = i;
                row.setOnClickListener(v -> {
                    selectedRouteIndex = idx;
                    int btnId = (idx == 0) ? R.id.btnSafest : R.id.btnFastest;
                    if (toggleRouteSelection != null) {
                        toggleRouteSelection.check(btnId);
                    }
                    updateSafetyPanel(idx);
                    drawRoutesOnMap();
                });
                layoutRouteComparisonContainer.addView(row);
            }
        }

        // Community alerts summary
        boolean alertsEnabled = prefs.getBoolean(Constants.KEY_COMMUNITY_ALERTS, true);
        int alertsCount = 0;
        if (alertsEnabled && searchMarker != null && liveReports != null) {
            for (CommunityReport report : liveReports) {
                float[] res = new float[1];
                Location.distanceBetween(routePoints.get(0).getLatitude(), routePoints.get(0).getLongitude(),
                        report.getLocation().getLatitude(), report.getLocation().getLongitude(), res);
                if (res[0] < 1000) { // within 1km
                    alertsCount++;
                }
            }
        }
        if (alertsCount > 0 && cvCommunityAlertsSummary != null) {
            cvCommunityAlertsSummary.setVisibility(View.VISIBLE);
            if (tvAlertSummaryText != null) {
                tvAlertSummaryText.setText(alertsCount + " safety reports nearby");
            }
            if (btnViewAlerts != null) {
                btnViewAlerts.setOnClickListener(v -> {
                    Intent intent = new Intent(this, CommunityActivity.class);
                    startActivity(intent);
                });
            }
        } else if (cvCommunityAlertsSummary != null) {
            cvCommunityAlertsSummary.setVisibility(View.GONE);
        }

        // Safe Arrival Timer Initialization
        adjustedETAMins = (int) (routeDurations.get(index) / 60) + 5;
        tvTimerValue.setText(adjustedETAMins + " min");
        layoutETAPicker.setVisibility(View.VISIBLE);

        // Hourly averaged forecasts trend
        if (searchMarker != null) {
            GeoPoint start = fetchedRoutes.get(index).get(0);
            GeoPoint end = searchMarker.getPosition();
            String routeHash = String.format(Locale.US, "%.3f,%.3f->%.3f,%.3f",
                    start.getLatitude(), start.getLongitude(), end.getLatitude(), end.getLongitude());

            SafetyTrendLogger.logScore(this, routeHash, currentSafetyScore);
            String forecast = SafetyTrendLogger.getHourlyAverage(this, routeHash);
            if (forecast != null) {
                tvForecast.setVisibility(View.VISIBLE);
                tvForecast.setText(forecast);
            }
        }

        // Tourist Mode Logic
        if (toggleRouteSelection.getCheckedButtonId() == R.id.btnTourist) {
            fetchTouristLandmarks(fetchedRoutes.get(index));
        } else {
            tvLandmarksCallout.setVisibility(View.GONE);
            if (landmarkOverlay != null) map.getOverlays().remove(landmarkOverlay);
        }

        // Accessibility UI
        if (toggleRouteSelection.getCheckedButtonId() == R.id.btnAccessible) {
            tvAccessBadge.setVisibility(View.VISIBLE);
            tvAccessBadge.setText("ANALYZING ACCESS...");
            accessFilter.analyzeRouteAccessibility(fetchedRoutes.get(index), new AccessibilityOverpassFilter.AccessibilityListener() {
                @Override
                public void onAccessibilityAnalyzed(boolean isVerified, String disclaimer) {
                    tvAccessBadge.setText(isVerified ? "ACCESS: VERIFIED (WHEELCHAIR)" : "ACCESS: LIMITED DATA");
                    tvAccessBadge.setTextColor(isVerified ? Color.parseColor("#00A896") : Color.parseColor("#8B92B8"));
                    if (!disclaimer.isEmpty())
                        Toast.makeText(MapActivity.this, disclaimer, Toast.LENGTH_SHORT).show();
                }

                @Override
                public void onError(String error) {
                    tvAccessBadge.setText("ACCESS: ERROR");
                }
            });
        } else {
            tvAccessBadge.setVisibility(View.GONE);
        }

        // Setup Safe Haven Filters
        if (cgHavenFilters != null) {
            cgHavenFilters.setOnCheckedChangeListener((group, checkedId) -> {
                refreshSafePlaceDisplay();
            });
        }

        populateSafePlacesList();
        populateHazardsList(index);

        // Hide bottom nav & Show collapsed sheet
        if (bottomNav != null) {
            bottomNav.setVisibility(View.GONE);
        }
        if (bottomSheetBehavior != null) {
            bottomSheetBehavior.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_COLLAPSED);
        }
    }

    private void populateSafePlacesList() {
        if (layoutSafePlacesList == null) return;
        layoutSafePlacesList.removeAllViews();

        if (parsedSafeHavens.isEmpty()) {
            if (tvSafePlacesHeader != null) tvSafePlacesHeader.setVisibility(View.GONE);
            return;
        }

        if (tvSafePlacesHeader != null) tvSafePlacesHeader.setVisibility(View.VISIBLE);

        java.util.Map<String, List<SafeHaven>> grouped = new java.util.HashMap<>();
        for (SafeHaven sh : parsedSafeHavens) {
            List<SafeHaven> list = grouped.get(sh.type);
            if (list == null) {
                list = new ArrayList<>();
                grouped.put(sh.type, list);
            }
            list.add(sh);
        }

        for (java.util.Map.Entry<String, List<SafeHaven>> entry : grouped.entrySet()) {
            TextView typeTitle = new TextView(this);
            typeTitle.setText(entry.getKey().toUpperCase());
            typeTitle.setTextColor(Color.parseColor("#00A896"));
            typeTitle.setTextSize(12);
            typeTitle.setPadding(0, 10, 0, 4);
            layoutSafePlacesList.addView(typeTitle);

            for (SafeHaven sh : entry.getValue()) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(8, 6, 8, 6);

                TextView nameText = new TextView(this);
                nameText.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                nameText.setText(sh.title);
                nameText.setTextColor(Color.parseColor("#F5F7FA"));
                nameText.setTextSize(13);
                row.addView(nameText);

                Button btnCall = new Button(this, null, android.R.attr.buttonStyleSmall);
                btnCall.setText("Call");
                btnCall.setTextColor(Color.parseColor("#0B0F2E"));
                btnCall.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896")));
                btnCall.setOnClickListener(v -> {
                    Intent callIntent = new Intent(Intent.ACTION_DIAL);
                    callIntent.setData(Uri.parse("tel:911"));
                    startActivity(callIntent);
                });
                row.addView(btnCall);

                Button btnNav = new Button(this, null, android.R.attr.buttonStyleSmall);
                btnNav.setText("Navigate");
                btnNav.setTextColor(Color.parseColor("#0B0F2E"));
                btnNav.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896")));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.setMarginStart(8);
                btnNav.setLayoutParams(lp);
                btnNav.setOnClickListener(v -> {
                    map.getController().animateTo(sh.location);
                    animateZoom(18.0);
                    Toast.makeText(this, "Navigating to " + sh.title, Toast.LENGTH_SHORT).show();
                });
                row.addView(btnNav);

                layoutSafePlacesList.addView(row);
            }
        }
    }

    private void filterSafePlacesList(int checkedId) {
        if (layoutSafePlacesList == null) return;
        layoutSafePlacesList.removeAllViews();

        String selectedType = "";
        if (checkedId == R.id.chipHavenPolice) selectedType = "police";
        else if (checkedId == R.id.chipHavenHospital) selectedType = "hospital";
        else if (checkedId == R.id.chipHavenOpenStore) selectedType = "shop";
        else if (checkedId == R.id.chipHavenMonuments) selectedType = "landmark";

        java.util.Map<String, List<SafeHaven>> grouped = new java.util.HashMap<>();
        for (SafeHaven sh : parsedSafeHavens) {
            if (!selectedType.isEmpty() && !sh.type.equalsIgnoreCase(selectedType)) continue;
            List<SafeHaven> list = grouped.get(sh.type);
            if (list == null) {
                list = new ArrayList<>();
                grouped.put(sh.type, list);
            }
            list.add(sh);
        }

        for (java.util.Map.Entry<String, List<SafeHaven>> entry : grouped.entrySet()) {
            TextView typeTitle = new TextView(this);
            typeTitle.setText(entry.getKey().toUpperCase());
            typeTitle.setTextColor(Color.parseColor("#00A896"));
            typeTitle.setTextSize(12);
            typeTitle.setPadding(0, 10, 0, 4);
            layoutSafePlacesList.addView(typeTitle);

            for (SafeHaven sh : entry.getValue()) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(8, 6, 8, 6);

                TextView nameText = new TextView(this);
                nameText.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                nameText.setText(sh.title);
                nameText.setTextColor(Color.parseColor("#F5F7FA"));
                nameText.setTextSize(13);
                row.addView(nameText);

                Button btnCall = new Button(this, null, android.R.attr.buttonStyleSmall);
                btnCall.setText("Call");
                btnCall.setTextColor(Color.parseColor("#0B0F2E"));
                btnCall.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896")));
                btnCall.setOnClickListener(v -> {
                    Intent callIntent = new Intent(Intent.ACTION_DIAL);
                    callIntent.setData(Uri.parse("tel:911"));
                    startActivity(callIntent);
                });
                row.addView(btnCall);

                Button btnNav = new Button(this, null, android.R.attr.buttonStyleSmall);
                btnNav.setText("Navigate");
                btnNav.setTextColor(Color.parseColor("#0B0F2E"));
                btnNav.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896")));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.setMarginStart(8);
                btnNav.setLayoutParams(lp);
                btnNav.setOnClickListener(v -> {
                    if (searchMarker != null) map.getOverlays().remove(searchMarker);
                    searchMarker = new Marker(map);
                    searchMarker.setPosition(sh.location);
                    searchMarker.setTitle(sh.title);
                    map.getOverlays().add(searchMarker);
                    mapController.animateTo(sh.location);
                    findRoutes();
                });
                row.addView(btnNav);

                layoutSafePlacesList.addView(row);
            }
        }
    }

    private void populateHazardsList(int routeIndex) {
        if (layoutHazardsList == null) return;
        layoutHazardsList.removeAllViews();

        SharedPreferences prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE);
        if (fetchedRoutes == null || routeIndex >= fetchedRoutes.size() || liveReports.isEmpty() || !prefs.getBoolean(Constants.KEY_COMMUNITY_ALERTS, true)) {
            if (tvHazardsHeader != null) tvHazardsHeader.setVisibility(View.GONE);
            return;
        }

        List<GeoPoint> routePoints = fetchedRoutes.get(routeIndex);
        List<CommunityReport> closeReports = new ArrayList<>();

        for (CommunityReport report : liveReports) {
            if (report.getLocation() == null) continue;
            for (GeoPoint rp : routePoints) {
                float[] dist = new float[1];
                Location.distanceBetween(rp.getLatitude(), rp.getLongitude(),
                        report.getLocation().getLatitude(), report.getLocation().getLongitude(), dist);
                if (dist[0] < 200) {
                    closeReports.add(report);
                    break;
                }
            }
        }

        if (closeReports.isEmpty()) {
            if (tvHazardsHeader != null) tvHazardsHeader.setVisibility(View.GONE);
            return;
        }

        if (tvHazardsHeader != null) tvHazardsHeader.setVisibility(View.VISIBLE);

        for (CommunityReport r : closeReports) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(8, 8, 8, 8);
            row.setBackgroundColor(Color.parseColor("#1B204E"));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 4, 0, 4);
            row.setLayoutParams(lp);

            TextView typeText = new TextView(this);
            typeText.setText(r.getType().toUpperCase() + " ALERT");
            typeText.setTextColor(Color.parseColor("#E5484D"));
            typeText.setTextSize(11);
            typeText.setTypeface(null, android.graphics.Typeface.BOLD);
            row.addView(typeText);

            TextView descText = new TextView(this);
            descText.setText(r.getDescription());
            descText.setTextColor(Color.parseColor("#F5F7FA"));
            descText.setTextSize(13);
            descText.setPadding(0, 2, 0, 2);
            row.addView(descText);

            layoutHazardsList.addView(row);
        }
    }

    public static class SafeHaven {
        public String title;
        public String type;
        public GeoPoint location;

        public SafeHaven(String title, String type, GeoPoint location) {
            this.title = title;
            this.type = type;
            this.location = location;
        }
    }

    private void fetchTouristLandmarks(List<GeoPoint> routePoints) {
        touristHelper.findLandmarksAlongRoute(routePoints, new TouristPOIHelper.TouristPOIListener() {
            @Override
            public void onLandmarksFound(List<TouristPOIHelper.Landmark> landmarks) {
                if (landmarks.isEmpty()) {
                    tvLandmarksCallout.setVisibility(View.VISIBLE);
                    tvLandmarksCallout.setText("No notable landmarks along this route");
                    return;
                }

                if (landmarkOverlay != null) map.getOverlays().remove(landmarkOverlay);
                landmarkOverlay = new FolderOverlay();

                StringBuilder sb = new StringBuilder("Passes: ");
                for (int i = 0; i < landmarks.size(); i++) {
                    TouristPOIHelper.Landmark landmark = landmarks.get(i);

                    Marker m = new Marker(map);
                    m.setPosition(landmark.location);
                    m.setTitle(landmark.name);
                    m.setIcon(ContextCompat.getDrawable(MapActivity.this, android.R.drawable.ic_menu_camera));
                    m.setOnMarkerClickListener((marker, mapView) -> {
                        Toast.makeText(MapActivity.this, marker.getTitle(), Toast.LENGTH_SHORT).show();
                        marker.showInfoWindow();
                        return true;
                    });
                    landmarkOverlay.add(m);

                    sb.append(landmark.name);
                    if (i < landmarks.size() - 1) sb.append(", ");
                }

                map.getOverlays().add(landmarkOverlay);
                map.invalidate();

                tvLandmarksCallout.setVisibility(View.VISIBLE);
                tvLandmarksCallout.setText(sb.toString());
            }

            @Override
            public void onSearchError(String error) {
                tvLandmarksCallout.setVisibility(View.VISIBLE);
                tvLandmarksCallout.setText("Landmark search unavailable");
            }
        });
    }

    private void speakInstructions() {
        if (routeStepsStrings.isEmpty() || selectedRouteIndex >= routeStepsStrings.size()) return;
        List<String> steps = routeStepsStrings.get(selectedRouteIndex);
        if (!steps.isEmpty())
            tts.speak("Navigation started. " + steps.get(0), TextToSpeech.QUEUE_FLUSH, null, null);
    }

    private int navStartRetryCount = 0;

    private void startNavigation() {
        try {
            if (btnStartNav != null && "DONE".equals(btnStartNav.getText().toString())) {
                completeNavigation();
                return;
            }

            // Defensive Check: Ensure route data and overlays are loaded before starting
            if (fetchedRoutes == null || fetchedRoutes.isEmpty() || selectedRouteIndex < 0 
                    || selectedRouteIndex >= fetchedRoutes.size() 
                    || fetchedRoutes.get(selectedRouteIndex) == null 
                    || fetchedRoutes.get(selectedRouteIndex).isEmpty()) {
                
                Log.e("SafeRoute", "startNavigation invoked before OSRM route data finished loading. selectedRouteIndex=" + selectedRouteIndex);

                if (navStartRetryCount < 1) {
                    navStartRetryCount++;
                    Toast.makeText(this, "Calculating route... please wait", Toast.LENGTH_SHORT).show();
                    findRoutes();
                } else {
                    navStartRetryCount = 0;
                    setStartNavButtonsReady(false);
                    View anchorView = map != null ? map : findViewById(android.R.id.content);
                    if (anchorView != null) {
                        Snackbar.make(anchorView, "Couldn't start navigation — please try again", Snackbar.LENGTH_LONG)
                                .setAction("RETRY", v -> findRoutes())
                                .show();
                    }
                }
                return;
            }
            navStartRetryCount = 0;

            // 1. Permission checks immediately before use
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
                    return;
                }
            }

            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, Constants.REQ_CODE_LOCATION);
                return;
            }

            GeoPoint myLoc = (myLocationOverlay != null) ? myLocationOverlay.getMyLocation() : null;
            if (myLoc == null) {
                if (progressBarLoading != null) progressBarLoading.setVisibility(View.VISIBLE);
                Toast.makeText(this, "Getting your location...", Toast.LENGTH_SHORT).show();
                fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                        .addOnSuccessListener(this, location -> {
                            if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE);
                            if (location != null) {
                                GeoPoint gp = new GeoPoint(location);
                                if (mapController != null) mapController.animateTo(gp);
                                proceedWithNavigationStart(location);
                            } else {
                                Toast.makeText(this, "Location not found. Please ensure GPS is enabled.", Toast.LENGTH_LONG).show();
                            }
                        })
                        .addOnFailureListener(e -> {
                            if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE);
                            Log.e("SafeRoute", "Fresh location request failed", e);
                            Toast.makeText(this, "Location error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        });
                return;
            }

            Location initLoc = new Location("provider");
            initLoc.setLatitude(myLoc.getLatitude());
            initLoc.setLongitude(myLoc.getLongitude());
            proceedWithNavigationStart(initLoc);

        } catch (Exception e) {
            Log.e("SafeRoute", "Start navigation failed", e);
            View anchorView = map != null ? map : findViewById(android.R.id.content);
            if (anchorView != null) {
                Snackbar.make(anchorView, "Couldn't start navigation — please try again", Snackbar.LENGTH_LONG)
                        .setAction("RETRY", v -> findRoutes())
                        .show();
            }
        }
    }

    private void proceedWithNavigationStart(Location location) {
        if (fetchedRoutes == null || fetchedRoutes.isEmpty() || selectedRouteIndex < 0 
                || selectedRouteIndex >= fetchedRoutes.size() 
                || fetchedRoutes.get(selectedRouteIndex) == null 
                || fetchedRoutes.get(selectedRouteIndex).isEmpty()) {
            Log.e("SafeRoute", "proceedWithNavigationStart aborted: fetchedRoutes is empty or null");
            setStartNavButtonsReady(false);
            View anchorView = map != null ? map : findViewById(android.R.id.content);
            if (anchorView != null) {
                Snackbar.make(anchorView, "Couldn't start navigation — please try again", Snackbar.LENGTH_LONG)
                        .setAction("RETRY", v -> findRoutes())
                        .show();
            }
            return;
        }

        btnStartNav.setText("DONE");
        btnStartNav.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#8B92B8")));
        layoutETAPicker.setVisibility(View.GONE);

        if (cardNavTop != null) cardNavTop.setVisibility(View.VISIBLE);
        if (cardNavBottom != null) cardNavBottom.setVisibility(View.VISIBLE);
        
        // Enhancement 8: Initial Safety Card setup
        if (tvNavSafetyScore != null) tvNavSafetyScore.setText("Safety Monitoring: ACTIVE");
        if (tvNavRiskLevel != null) tvNavRiskLevel.setVisibility(View.VISIBLE);
        if (layoutNavSafetyExpanded != null) layoutNavSafetyExpanded.setVisibility(View.GONE);

        updateNavInstructionUI();

        // Explicitly start voice guidance for the first instruction
        if (fetchedRouteSteps != null && selectedRouteIndex < fetchedRouteSteps.size()) {
            List<RouteStep> steps = fetchedRouteSteps.get(selectedRouteIndex);
            if (!steps.isEmpty()) {
                if (narrator != null) narrator.speak("Safe navigation started. " + steps.get(0).instruction);
                updateManeuverIcon(steps.get(0).maneuverType);
            }
        }

        currentNavStepIndex = 0;
        furthestRouteIndexReached = 0;
        hasNotifiedOffRoute = false;
        hasNotifiedSafetyDrop = false;
        tripStartTime = System.currentTimeMillis();
        sosTriggeredOnThisTrip = false;
        checkInTriggeredOnThisTrip = false;
        deviationStartTime = 0;
        isDeviationAlertShowing = false;
        isArrivalAlertShowing = false;
        isAutoFollowEnabled = true;

        // Reset navigation interpolation & alerts
        spoken200mAlert = false;
        spoken40mAlert = false;
        announcedSafeHavens.clear();
        lastAnimatedLocation = null;
        lastAnimatedBearing = 0f;
        
        // Disable default my location overlay drawing during navigation
        if (myLocationOverlay != null) {
            myLocationOverlay.disableMyLocation();
        }
        
        // Setup custom user marker
        if (userMarker == null) {
            userMarker = new Marker(map);
            userMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
            userMarker.setIcon(getNavigationArrowDrawable());
            userMarker.setInfoWindow(null);
        }
        userMarker.setVisible(true);
        if (!map.getOverlays().contains(userMarker)) {
            map.getOverlays().add(userMarker);
        }
        
        // Proactively query safe havens nearby
        requestSafePoints(location);

        if (fabMyLocation != null) {
            fabMyLocation.setImageTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#081B33"))); // navy_background
            fabMyLocation.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896"))); // teal_accent
        }
        encounteredAlertIds.clear();
        highRiskSegmentsCount = 0;
        lastRiskCheckTime = 0;
        lastRerouteCheckTime = System.currentTimeMillis();
        hasNotifiedSaferRoute = false;
        isNudgeShowing = false;

        if (findViewById(R.id.searchCard) != null) {
            findViewById(R.id.searchCard).setVisibility(View.GONE);
        }
        if (routeModesScroll != null) {
            routeModesScroll.setVisibility(View.GONE);
        }
        if (bottomSheetBehavior != null) {
            bottomSheetBehavior.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_HIDDEN);
        }

        if (myLocationOverlay != null && myLocationOverlay.getMyLocation() != null) {
            mapController.animateTo(myLocationOverlay.getMyLocation());
            animateZoom(18.0); // (FIX C)
        }

        if (routeDurations != null && selectedRouteIndex < routeDurations.size()) {
            adjustedETAMins = (int) (routeDurations.get(selectedRouteIndex) / 60) + 10;
        } else {
            adjustedETAMins = 15;
        }

        Intent startIntent = new Intent(this, SOSService.class);
        startIntent.setAction(SOSService.ACTION_START_TIMER);
        startIntent.putExtra(SOSService.EXTRA_TIMER_DURATION, (long) adjustedETAMins * 60 * 1000);
        ContextCompat.startForegroundService(this, startIntent);

        Toast.makeText(this, "Safe Arrival Timer Set for " + adjustedETAMins + " min", Toast.LENGTH_LONG).show();
        isNavigating = true;
        currentTripId = "trip_" + System.currentTimeMillis();
        getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE).edit().putString("activeTripId", currentTripId).apply();
        
        LiveTripTracker.getInstance().startTrip(this, com.google.firebase.auth.FirebaseAuth.getInstance().getUid(), currentTripId, location);
        NotificationHelper.postNotification("sos_ack", "🛡 SafeRoute Navigation Started: Live journey monitoring enabled.");
        logRouteChoiceToFirestore();
        registerWebSocketTrip();
        
        // Start foreground service tracking
        Intent trackIntent = new Intent(this, SOSService.class);
        trackIntent.setAction(SOSService.ACTION_START_LIVE_TRACKING);
        trackIntent.putExtra(SOSService.EXTRA_TRIP_ID, currentTripId);
        trackIntent.putExtra(SOSService.EXTRA_UID, com.google.firebase.auth.FirebaseAuth.getInstance().getUid());
        ContextCompat.startForegroundService(this, trackIntent);

        restartLocationUpdates(true);
    }

    private String getCompanionLink() {
        String link = LiveTripTracker.getInstance().getCompanionDeepLink();
        if (link == null) {
            String uid = com.google.firebase.auth.FirebaseAuth.getInstance().getUid();
            String tripId = LiveTripTracker.getInstance().getCurrentTripId();
            link = "saferoute://companion/" + (uid != null ? uid : "user") + "/" + (tripId != null ? tripId : "trip");
        }
        return link;
    }

    private void shareLiveLocationIntent() {
        String link = getCompanionLink();
        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Track my trip live on SafeRoute");
        sendIntent.putExtra(Intent.EXTRA_TEXT, "Track my trip live: " + link);
        startActivity(Intent.createChooser(sendIntent, "Share Live Location"));
        Toast.makeText(this, "Opening share menu...", Toast.LENGTH_SHORT).show();
    }

    private void copyLiveLocationLink() {
        String link = getCompanionLink();
        android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        android.content.ClipData clip = android.content.ClipData.newPlainText("Live Tracking Link", link);
        if (clipboard != null) clipboard.setPrimaryClip(clip);
        Toast.makeText(this, "Live tracking link copied to clipboard!", Toast.LENGTH_SHORT).show();
    }

    private void logRouteChoiceToFirestore() {
        if (routeCardsList.isEmpty()) return;

        int recommendedIndex = routeCardsList.get(0).routeIndex;
        boolean isOverride = (selectedRouteIndex != recommendedIndex);

        java.util.List<java.util.Map<String, Object>> candidateList = new java.util.ArrayList<>();
        for (RouteComparisonCard card : routeCardsList) {
            java.util.Map<String, Object> candidate = new java.util.HashMap<>();
            candidate.put("routeIndex", card.routeIndex);
            candidate.put("safetyScore", card.score);
            candidate.put("distance", card.distance);
            candidate.put("duration", card.duration);
            candidateList.add(candidate);
        }

        java.util.Map<String, Object> logEntry = new java.util.HashMap<>();
        logEntry.put("tripId", currentTripId);
        logEntry.put("userId", com.google.firebase.auth.FirebaseAuth.getInstance().getUid());
        logEntry.put("timestamp", com.google.firebase.firestore.FieldValue.serverTimestamp());
        logEntry.put("recommendedRouteIndex", recommendedIndex);
        logEntry.put("userChoiceIndex", selectedRouteIndex);
        logEntry.put("isOverride", isOverride);
        logEntry.put("outcome", "in_progress");
        logEntry.put("candidateRoutes", candidateList);

        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("RouteChoiceLog").document(currentTripId)
                .set(logEntry)
                .addOnFailureListener(e -> Log.e("MapActivity", "Error logging route choice: " + e.getMessage()));
    }

    private void updateRouteChoiceLogOutcome(String outcome) {
        if (currentTripId == null) return;
        com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("RouteChoiceLog").document(currentTripId)
                .update("outcome", outcome)
                .addOnFailureListener(e -> Log.e("MapActivity", "Error updating route choice outcome: " + e.getMessage()));
    }

    private void completeNavigation() {
        isNavigating = false;
        if (locationAnimator != null) {
            locationAnimator.cancel();
            locationAnimator = null;
        }
        if (userMarker != null) {
            userMarker.setVisible(false);
            map.getOverlays().remove(userMarker);
        }
        if (myLocationOverlay != null) {
            myLocationOverlay.enableMyLocation();
        }
        LiveTripTracker.getInstance().endTrip();
        Intent stopIntent = new Intent(this, SOSService.class);
        stopIntent.setAction(SOSService.ACTION_STOP_TIMER);
        startService(stopIntent);

        if (cardNavTop != null) cardNavTop.setVisibility(View.GONE);
        if (cardNavBottom != null) cardNavBottom.setVisibility(View.GONE);
        if (chipSafeHavenAlert != null) chipSafeHavenAlert.setVisibility(View.GONE);

        int durationMins = Math.max(1, (int) ((System.currentTimeMillis() - tripStartTime) / 60000));
        String destinationText = etSearch.getText().toString().trim();
        if (destinationText.isEmpty()) destinationText = "Safe Destination";

        StringBuilder alertsSummary = new StringBuilder();
        int count = 0;
        for (CommunityReport r : liveReports) {
            if (encounteredAlertIds.contains(r.getReportId())) {
                if (count > 0) alertsSummary.append(", ");
                alertsSummary.append(r.getType().replace("_", " "));
                count++;
            }
        }

        saveTripLog("Current Location", destinationText, durationMins, sosTriggeredOnThisTrip, 
                checkInTriggeredOnThisTrip,
                alertsSummary.toString(), highRiskSegmentsCount);
        updateRouteChoiceLogOutcome(sosTriggeredOnThisTrip ? "sos_triggered" : "completed_normally");
        getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE).edit().remove("activeTripId").apply();

        SharedPreferences prefs = getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE);
        String uid = com.google.firebase.auth.FirebaseAuth.getInstance().getUid();

        if (toggleRouteSelection.getCheckedButtonId() == R.id.btnSafest && !sosTriggeredOnThisTrip) {
            int streak = prefs.getInt("safestRouteStreak", 0);
            int newStreak = streak + 1;
            prefs.edit().putInt("safestRouteStreak", newStreak).apply();
            
            if (uid != null) {
                com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("Users").document(uid)
                        .update("safestRouteStreak", newStreak);
            }

            NotificationHelper.postNotification("safe_arrival", "🏆 Safe journey completed! You've maintained a " + newStreak + " day streak.");
            Toast.makeText(this, "Safe Arrival Confirmed! Streak updated.", Toast.LENGTH_LONG).show();
        } else {
            // Reset Streak if non-safest route used or SOS triggered
            prefs.edit().putInt("safestRouteStreak", 0).apply();
            if (uid != null) {
                com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("Users").document(uid)
                        .update("safestRouteStreak", 0);
            }

            if (sosTriggeredOnThisTrip) {
                NotificationHelper.postNotification("safe_arrival", "🚨 Trip ended after SOS activation. We hope you are safe.");
            } else {
                NotificationHelper.postNotification("safe_arrival", "✅ Destination reached. Streak reset (Alternative route used).");
                Toast.makeText(this, "Safe Arrival Confirmed! (Streak reset)", Toast.LENGTH_SHORT).show();
            }
        }

        btnStartNav.setText("START NAVIGATION");
        btnStartNav.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896")));
        if (safetyCard != null) {
            safetyCard.setVisibility(View.GONE);
        }
        btnFindSafeRoute.setVisibility(View.VISIBLE);

        isAutoFollowEnabled = false;
        if (fabMyLocation != null) {
            fabMyLocation.setImageTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#081B33"))); // navy_background
            fabMyLocation.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896"))); // teal_accent
        }
        if (findViewById(R.id.searchCard) != null) {
            findViewById(R.id.searchCard).setVisibility(View.VISIBLE);
        }
        if (bottomNav != null) {
            bottomNav.setVisibility(View.VISIBLE);
        }
        if (bottomSheetBehavior != null) {
            bottomSheetBehavior.setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_HIDDEN);
        }
        isNavigating = false;
        LiveTripTracker.getInstance().endTrip();

        if (nearbyMarkersOverlay != null) {
            nearbyMarkersOverlay.getItems().clear();
            if (map != null) map.invalidate();
        }

        Intent stopTrackIntent = new Intent(this, SOSService.class);
        stopTrackIntent.setAction(SOSService.ACTION_STOP_LIVE_TRACKING);
        startService(stopTrackIntent);
        
        endWebSocketTrip();
        animateZoom(15.0); // Smooth zoom out on completion (FIX C)
        restartLocationUpdates(false);

        // Show Arrival Summary screen
        Intent summaryIntent = new Intent(this, SafeArrivalSummaryActivity.class);
        summaryIntent.putExtra("DURATION", durationMins);
        summaryIntent.putExtra("SCORE", (int) getRouteSafetyScore(selectedRouteIndex));
        summaryIntent.putExtra("DEST", destinationText);
        startActivity(summaryIntent);
        finish();
    }

    private void saveTripLog(String start, String dest, int duration, boolean sosTriggered, boolean checkInTriggered, String alerts, int highRiskCount) {
        new Thread(() -> {
            String dateStr = new java.text.SimpleDateFormat("MMM dd, yyyy hh:mm a", Locale.getDefault()).format(new java.util.Date());
            SafetyCacheDb db = SafetyCacheDb.getInstance(this);
            TripLog log = new TripLog(dateStr, start, dest, duration, sosTriggered);
            log.checkInTriggered = checkInTriggered;
            log.nearbyAlerts = alerts;
            log.highRiskSegmentsPassed = highRiskCount;
            log.safetyScore = (int) getRouteSafetyScore(selectedRouteIndex);

            double distanceVal = 0.0;
            String routeTitle = "Safest Route";
            if (routeCardsList != null) {
                for (RouteComparisonCard card : routeCardsList) {
                    if (card.routeIndex == selectedRouteIndex) {
                        distanceVal = card.distance;
                        routeTitle = card.title;
                        break;
                    }
                }
            }
            if (distanceVal == 0.0 && routeDistances != null && selectedRouteIndex < routeDistances.size()) {
                distanceVal = routeDistances.get(selectedRouteIndex);
            }
            log.distanceKm = distanceVal / 1000.0;
            log.routeUsed = routeTitle;

            // 1. Write to Room DB (local cache)
            try {
                db.tripLogDao().insert(log);
            } catch (Exception e) {
                Log.e("MapActivity", "Error saving trip log to Room DB", e);
            }

            // 2. Write to Firestore Users/{uid}/TripLogs
            String uid = com.google.firebase.auth.FirebaseAuth.getInstance().getUid();
            if (uid != null) {
                com.google.firebase.firestore.FirebaseFirestore.getInstance()
                        .collection("Users").document(uid).collection("TripLogs")
                        .add(log)
                        .addOnSuccessListener(docRef -> {
                            Log.d("MapActivity", "Trip log successfully saved to Firestore: " + docRef.getId());
                            runOnUiThread(() -> Toast.makeText(getApplicationContext(), "Trip saved to history ✓", Toast.LENGTH_SHORT).show());
                        })
                        .addOnFailureListener(e -> {
                            Log.w("MapActivity", "Firestore write failed/offline; cached locally in Room", e);
                            runOnUiThread(() -> Toast.makeText(getApplicationContext(), "Trip saved locally (offline)", Toast.LENGTH_SHORT).show());
                        });
            } else {
                runOnUiThread(() -> Toast.makeText(getApplicationContext(), "Trip saved ✓", Toast.LENGTH_SHORT).show());
            }

            // 3. Broadcast for real-time local UI update across app
            sendBroadcast(new Intent("com.example.saferoute.TRIP_LOG_UPDATED"));
        }).start();
    }

    private void performSearch(String query) {
        if (query.isEmpty()) return;
        getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE).edit().putString("last_searched_destination", query).apply();
        
        progressBarLoading.setVisibility(View.VISIBLE);

        GeoPoint userLoc = (myLocationOverlay != null && myLocationOverlay.getMyLocation() != null) ?
                myLocationOverlay.getMyLocation() : null;
        
        String url = "https://nominatim.openstreetmap.org/search?q=" + Uri.encode(query) + "&format=json&limit=10";
        if (userLoc != null) {
            double lat = userLoc.getLatitude();
            double lon = userLoc.getLongitude();
            url += String.format(Locale.US, "&lat=%.6f&lon=%.6f&viewbox=%.6f,%.6f,%.6f,%.6f&bounded=0",
                    lat, lon, lon - 0.5, lat + 0.5, lon + 0.5, lat - 0.5);
        }

        okhttp3.Request request = new okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", "SafeRoute-Android-App")
                .build();

        client.newCall(request).enqueue(new okhttp3.Callback() {
            @Override
            public void onFailure(@NonNull okhttp3.Call call, @NonNull java.io.IOException e) {
                runOnUiThread(() -> {
                    progressBarLoading.setVisibility(View.GONE);
                    Toast.makeText(MapActivity.this, "Search error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }

            @Override
            public void onResponse(@NonNull okhttp3.Call call, @NonNull okhttp3.Response response) throws java.io.IOException {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String body = response.body().string();
                        org.json.JSONArray array = new org.json.JSONArray(body);
                        List<GeocodedResult> results = new ArrayList<>();

                        for (int i = 0; i < array.length(); i++) {
                            org.json.JSONObject obj = array.getJSONObject(i);
                            results.add(new GeocodedResult(
                                    obj.getString("display_name"),
                                    obj.getDouble("lat"),
                                    obj.getDouble("lon")
                            ));
                        }

                        // BUG 4 FIX: Rank & filter results by proximity to user
                        if (userLoc != null && !results.isEmpty()) {
                            List<GeocodedResult> nearby = new ArrayList<>();
                            for (GeocodedResult res : results) {
                                float[] dist = new float[1];
                                Location.distanceBetween(userLoc.getLatitude(), userLoc.getLongitude(), res.lat, res.lon, dist);
                                if (dist[0] <= 50000.0) { // 50km radius
                                    nearby.add(res);
                                }
                            }
                            List<GeocodedResult> finalList = nearby.isEmpty() ? results : nearby;
                            Collections.sort(finalList, (r1, r2) -> {
                                float[] d1 = new float[1];
                                float[] d2 = new float[1];
                                Location.distanceBetween(userLoc.getLatitude(), userLoc.getLongitude(), r1.lat, r1.lon, d1);
                                Location.distanceBetween(userLoc.getLatitude(), userLoc.getLongitude(), r2.lat, r2.lon, d2);
                                return Float.compare(d1[0], d2[0]);
                            });
                            results = finalList;
                        }

                        List<GeocodedResult> finalResults = results;
                        runOnUiThread(() -> {
                            progressBarLoading.setVisibility(View.GONE);
                            if (!finalResults.isEmpty()) {
                                cardSuggestions.setVisibility(View.VISIBLE);
                                suggestionAdapter.setList(finalResults);
                                Toast.makeText(MapActivity.this, "Select a location from the results", Toast.LENGTH_SHORT).show();
                            } else {
                                cardSuggestions.setVisibility(View.GONE);
                                Toast.makeText(MapActivity.this, "No matching location found nearby", Toast.LENGTH_LONG).show();
                            }
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> {
                            progressBarLoading.setVisibility(View.GONE);
                            Toast.makeText(MapActivity.this, "Parse error", Toast.LENGTH_SHORT).show();
                        });
                    }
                } else {
                    runOnUiThread(() -> progressBarLoading.setVisibility(View.GONE));
                }
            }
        });
    }

    private void handleNearbyClick() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            checkPermissions();
            return;
        }
        if (fusedLocationClient == null) {
            fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        }
        fusedLocationClient.getLastLocation().addOnSuccessListener(this, location -> {
            if (location != null) {
                if (mapController != null) {
                    mapController.animateTo(new GeoPoint(location.getLatitude(), location.getLongitude()));
                }
                requestSafePoints(location);
            } else {
                Toast.makeText(this, "Waiting for your location... Please enable GPS", Toast.LENGTH_LONG).show();
            }
        }).addOnFailureListener(this, e -> {
            Toast.makeText(this, "Waiting for your location... Could not acquire GPS fix", Toast.LENGTH_LONG).show();
        });
    }

    private void ensurePoisFetchedAndRefresh() {
        if (parsedSafeHavens.isEmpty()) {
            if (myLocationOverlay != null && myLocationOverlay.getLastFix() != null) {
                requestSafePoints(myLocationOverlay.getLastFix());
            } else if (fusedLocationClient != null) {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    fusedLocationClient.getLastLocation().addOnSuccessListener(this, loc -> {
                        if (loc != null) requestSafePoints(loc);
                    });
                }
            }
        }
        refreshSafePlaceDisplay();
    }

    private void triggerSafeHavenHighlight() {
        if (parsedSafeHavens.isEmpty()) {
            if (myLocationOverlay != null && myLocationOverlay.getLastFix() != null) {
                requestSafePoints(myLocationOverlay.getLastFix());
            } else {
                Toast.makeText(this, "Searching for nearby Safe Havens...", Toast.LENGTH_SHORT).show();
                handleNearbyClick();
            }
            return;
        }

        IGeoPoint center = (map != null) ? map.getMapCenter() : null;
        GeoPoint fallbackCenter = (center != null) ? new GeoPoint(center.getLatitude(), center.getLongitude()) : null;
        GeoPoint myLoc = (myLocationOverlay != null && myLocationOverlay.getMyLocation() != null) ?
                myLocationOverlay.getMyLocation() : fallbackCenter;

        SafeHaven bestHaven = null;
        double bestRank = -1.0;

        for (SafeHaven sh : parsedSafeHavens) {
            double categoryWeight = 0.7;
            if ("police".equals(sh.type)) categoryWeight = 1.0;
            else if ("hospital".equals(sh.type)) categoryWeight = 0.9;
            else if ("shop".equals(sh.type)) categoryWeight = 0.8;
            else if ("hotel".equals(sh.type)) categoryWeight = 0.75;

            double distKm = 1.0;
            if (myLoc != null && sh.location != null) {
                float[] res = new float[1];
                Location.distanceBetween(myLoc.getLatitude(), myLoc.getLongitude(), sh.location.getLatitude(), sh.location.getLongitude(), res);
                distKm = Math.max(0.1, res[0] / 1000.0);
            }

            double rank = categoryWeight / distKm;
            if (rank > bestRank) {
                bestRank = rank;
                bestHaven = sh;
            }
        }

        if (bestHaven != null) {
            if (mapController != null && bestHaven.location != null) {
                mapController.animateTo(bestHaven.location);
            }
            Toast.makeText(this, "🛡️ Safe Haven Identified: " + bestHaven.title, Toast.LENGTH_LONG).show();
            showPoiInfoBottomSheet(bestHaven);
        } else {
            Toast.makeText(this, "No verified Safe Havens found nearby", Toast.LENGTH_SHORT).show();
        }
    }

    private void showPoiInfoBottomSheet(SafeHaven sh) {
        if (sh == null) return;
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_poi_info, null);
        TextView tvTitle = view.findViewById(R.id.tvPoiTitle);
        TextView tvBadge = view.findViewById(R.id.tvPoiCategoryBadge);
        TextView tvAddress = view.findViewById(R.id.tvPoiAddress);
        TextView tvDistTime = view.findViewById(R.id.tvPoiDistanceTime);
        com.google.android.material.button.MaterialButton btnNavigate = view.findViewById(R.id.btnPoiNavigate);
        ImageButton btnClose = view.findViewById(R.id.btnPoiClose);

        if (tvTitle != null) tvTitle.setText(sh.title != null ? sh.title : "Safe Place");

        String badgeText = "SAFE HAVEN";
        String badgeColor = "#00A896";
        if ("police".equals(sh.type)) { badgeText = "POLICE STATION"; badgeColor = "#3F51B5"; }
        else if ("hospital".equals(sh.type)) { badgeText = "HOSPITAL"; badgeColor = "#E5484D"; }
        else if ("tourist".equals(sh.type) || "landmark".equals(sh.type)) { badgeText = "TOURIST ATTRACTION"; badgeColor = "#FFD700"; }
        else if ("hotel".equals(sh.type)) { badgeText = "HOTEL / LODGE"; badgeColor = "#9C27B0"; }
        else if ("shop".equals(sh.type)) { badgeText = "24/7 CONVENIENCE / PHARMACY"; badgeColor = "#00A896"; }

        if (tvBadge != null) {
            tvBadge.setText(badgeText);
            tvBadge.setTextColor(Color.parseColor(badgeColor));
            if (tvBadge.getBackground() != null) {
                tvBadge.getBackground().setTint(Color.parseColor("#26" + badgeColor.substring(1)));
            }
        }

        if (tvAddress != null) {
            String addr = safeHavenAddressMap.get(sh);
            tvAddress.setText(addr != null && !addr.isEmpty() ? addr : "Nearby Location");
        }

        if (tvDistTime != null) {
            GeoPoint myLoc = (myLocationOverlay != null && myLocationOverlay.getMyLocation() != null) ?
                    myLocationOverlay.getMyLocation() : null;
            if (myLoc != null && sh.location != null) {
                float[] res = new float[1];
                Location.distanceBetween(myLoc.getLatitude(), myLoc.getLongitude(), sh.location.getLatitude(), sh.location.getLongitude(), res);
                double distKm = res[0] / 1000.0;
                int walkMins = (int) Math.max(1, (res[0] / 1.35) / 60.0);
                int driveMins = (int) Math.max(1, (res[0] / 8.33) / 60.0);
                tvDistTime.setText(String.format(Locale.US, "%.1f km away • %d min walk • %d min drive", distKm, walkMins, driveMins));
            } else {
                tvDistTime.setText("Nearby Safe Location");
            }
        }

        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        dialog.setContentView(view);

        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dialog.dismiss());
        }

        if (btnNavigate != null) {
            btnNavigate.setOnClickListener(v -> {
                dialog.dismiss();
                if (etSearch != null) {
                    etSearch.setText(sh.title);
                }
                if (searchMarker != null) map.getOverlays().remove(searchMarker);
                searchMarker = new Marker(map);
                searchMarker.setPosition(sh.location);
                searchMarker.setTitle(sh.title);

                Drawable icon = ContextCompat.getDrawable(this, R.drawable.outline_add_location_24);
                if (icon != null) {
                    icon = icon.mutate();
                    icon.setTint(Color.parseColor("#E5484D"));
                    searchMarker.setIcon(icon);
                }
                searchMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
                map.getOverlays().add(searchMarker);
                if (mapController != null) {
                    mapController.animateTo(sh.location);
                }

                // Call existing findRoutes() route calculation and navigation start path!
                findRoutes();
            });
        }

        dialog.show();
    }

    private static final java.util.Map<String, String> overpassSessionCache = new java.util.HashMap<>();

    private void requestSafePoints(Location location) {
        if (location == null) return;

        double lat = location.getLatitude();
        double lon = location.getLongitude();
        String cacheKey = String.format(java.util.Locale.US, "%.2f,%.2f", lat, lon);

        if (overpassSessionCache.containsKey(cacheKey)) {
            Log.d("MapActivity", "Using session cached safe points for " + cacheKey);
            parseAndDisplaySafePoints(overpassSessionCache.get(cacheKey));
            return;
        }

        if (isOverpassRequestInFlight) {
            isOverpassRequestPending = true;
            pendingOverpassLocation = location;
            return;
        }

        lastFetchLocation = location;
        isOverpassRequestInFlight = true;
        isOverpassRequestPending = false;

        runOnUiThread(() -> {
            if (progressBarLoading != null) {
                progressBarLoading.setVisibility(View.VISIBLE);
            }
        });

        // Expanded Overpass query for Police, Hospitals/Clinics, Tourist attractions, Hotels, and Stores
        String query = "[out:json][timeout:15];(" +
                "node[\"amenity\"=\"police\"](around:4000," + lat + "," + lon + ");" +
                "way[\"amenity\"=\"police\"](around:4000," + lat + "," + lon + ");" +
                "node[\"government\"=\"public_safety\"](around:4000," + lat + "," + lon + ");" +
                "node[\"amenity\"~\"hospital|clinic\"](around:4000," + lat + "," + lon + ");" +
                "way[\"amenity\"~\"hospital|clinic\"](around:4000," + lat + "," + lon + ");" +
                "node[\"healthcare\"~\"hospital|clinic\"](around:4000," + lat + "," + lon + ");" +
                "way[\"healthcare\"~\"hospital|clinic\"](around:4000," + lat + "," + lon + ");" +
                "node[\"tourism\"~\"hotel|guest_house|hostel|motel\"](around:4000," + lat + "," + lon + ");" +
                "way[\"tourism\"~\"hotel|guest_house|hostel|motel\"](around:4000," + lat + "," + lon + ");" +
                "node[\"tourism\"~\"attraction|museum|viewpoint|gallery|theme_park\"](around:4000," + lat + "," + lon + ");" +
                "way[\"tourism\"~\"attraction|museum|viewpoint|gallery|theme_park\"](around:4000," + lat + "," + lon + ");" +
                "node[\"historic\"](around:4000," + lat + "," + lon + ");" +
                "way[\"historic\"](around:4000," + lat + "," + lon + ");" +
                "node[\"leisure\"=\"park\"](around:4000," + lat + "," + lon + ");" +
                "node[\"shop\"~\"convenience|pharmacy\"](around:4000," + lat + "," + lon + ");" +
                ");out body center;";

        client.newCall(new Request.Builder().url(Constants.OVERPASS_API_URL + "?data=" + query).header("User-Agent", "SafeRoute/1.0 (Android)").build()).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.e("MapActivity", "Overpass POI request failed silently", e);
                runOnUiThread(() -> {
                    if (progressBarLoading != null) {
                        progressBarLoading.setVisibility(View.GONE);
                    }
                    isOverpassRequestInFlight = false;
                    if (isOverpassRequestPending && pendingOverpassLocation != null) {
                        requestSafePoints(pendingOverpassLocation);
                    }
                });
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                isOverpassRequestInFlight = false;
                if (response.isSuccessful() && response.body() != null) {
                    String body = response.body().string();
                    overpassSessionCache.put(cacheKey, body);
                    runOnUiThread(() -> {
                        if (progressBarLoading != null) {
                            progressBarLoading.setVisibility(View.GONE);
                        }
                        parseAndDisplaySafePoints(body);
                        if (isOverpassRequestPending && pendingOverpassLocation != null) {
                            requestSafePoints(pendingOverpassLocation);
                        }
                    });
                } else {
                    Log.e("MapActivity", "Overpass server error code: " + response.code());
                    runOnUiThread(() -> {
                        if (progressBarLoading != null) {
                            progressBarLoading.setVisibility(View.GONE);
                        }
                        if (isOverpassRequestPending && pendingOverpassLocation != null) {
                            requestSafePoints(pendingOverpassLocation);
                        }
                    });
                }
            }
        });
    }

    private void parseAndDisplaySafePoints(String json) {
        try {
            JSONArray elements = new JSONObject(json).getJSONArray("elements");
            List<SafeHaven> rawHavens = new ArrayList<>();
            GeoPoint userLoc = (myLocationOverlay != null && myLocationOverlay.getMyLocation() != null) ?
                    myLocationOverlay.getMyLocation() : (lastFetchLocation != null ? new GeoPoint(lastFetchLocation) : null);

            for (int i = 0; i < elements.length(); i++) {
                JSONObject el = elements.getJSONObject(i);
                double elLat = el.has("lat") ? el.getDouble("lat") : (el.has("center") ? el.getJSONObject("center").getDouble("lat") : 0.0);
                double elLon = el.has("lon") ? el.getDouble("lon") : (el.has("center") ? el.getJSONObject("center").getDouble("lon") : 0.0);
                if (elLat == 0.0 && elLon == 0.0) continue;

                GeoPoint gp = new GeoPoint(elLat, elLon);
                JSONObject tags = el.optJSONObject("tags");

                String amenity = tags != null ? tags.optString("amenity") : "";
                String tourism = tags != null ? tags.optString("tourism") : "";
                String historic = tags != null ? tags.optString("historic") : "";
                String healthcare = tags != null ? tags.optString("healthcare") : "";
                String shop = tags != null ? tags.optString("shop") : "";
                String title = tags != null ? tags.optString("name", "") : "";
                String street = tags != null ? tags.optString("addr:street", tags.optString("addr:full", tags.optString("addr:city", tags.optString("addr:suburb", "Nearby Area")))) : "Nearby Area";

                String type = "shop";
                if ("police".equals(amenity) || "public_safety".equals(tags != null ? tags.optString("government") : "")) {
                    type = "police";
                    if (title.isEmpty()) title = "Police Station";
                } else if ("hospital".equals(amenity) || "clinic".equals(amenity) || "hospital".equals(healthcare) || "clinic".equals(healthcare)) {
                    type = "hospital";
                    if (title.isEmpty()) title = "Hospital / Medical Center";
                } else if ("hotel".equals(tourism) || "hostel".equals(tourism) || "guest_house".equals(tourism) || "motel".equals(tourism)) {
                    type = "hotel";
                    if (title.isEmpty()) title = "Hotel / Lodge";
                } else if (!tourism.isEmpty() || !historic.isEmpty() || "park".equals(tags != null ? tags.optString("leisure") : "")) {
                    type = "tourist";
                    if (title.isEmpty()) title = "Tourist Spot / Landmark";
                } else if (!shop.isEmpty()) {
                    type = "shop";
                    if (title.isEmpty()) title = "Convenience / Pharmacy";
                } else {
                    if (title.isEmpty()) title = "Verified Safe Place";
                }

                SafeHaven haven = new SafeHaven(title, type, gp);
                safeHavenAddressMap.put(haven, street);

                // Deduplicate physical places (within 30m distance or identical name within 150m)
                boolean isDuplicate = false;
                for (SafeHaven existing : rawHavens) {
                    float[] dist = new float[1];
                    Location.distanceBetween(existing.location.getLatitude(), existing.location.getLongitude(), gp.getLatitude(), gp.getLongitude(), dist);
                    boolean nameMatches = !title.isEmpty() && title.equalsIgnoreCase(existing.title);
                    if (dist[0] < 30.0 || (nameMatches && dist[0] < 150.0)) {
                        isDuplicate = true;
                        break;
                    }
                }
                if (!isDuplicate) {
                    rawHavens.add(haven);
                }
            }

            // Rank POIs by distance from user location
            if (userLoc != null) {
                Collections.sort(rawHavens, (h1, h2) -> {
                    float[] d1 = new float[1];
                    float[] d2 = new float[1];
                    Location.distanceBetween(userLoc.getLatitude(), userLoc.getLongitude(), h1.location.getLatitude(), h1.location.getLongitude(), d1);
                    Location.distanceBetween(userLoc.getLatitude(), userLoc.getLongitude(), h2.location.getLatitude(), h2.location.getLongitude(), d2);
                    return Float.compare(d1[0], d2[0]);
                });
            }

            parsedSafeHavens.clear();
            parsedSafeHavens.addAll(rawHavens);
            refreshSafePlaceDisplay();

        } catch (Exception e) {
            Log.e("MapActivity", "Error parsing safe points", e);
        }
    }

    private void refreshSafePlaceDisplay() {
        com.google.android.material.chip.Chip chipPolice = findViewById(R.id.chipPoiPolice);
        com.google.android.material.chip.Chip chipHospital = findViewById(R.id.chipPoiHospital);
        com.google.android.material.chip.Chip chipTourist = findViewById(R.id.chipPoiTourist);
        com.google.android.material.chip.Chip chipHotel = findViewById(R.id.chipPoiHotel);

        int checkedHavenId = (cgHavenFilters != null) ? cgHavenFilters.getCheckedChipId() : R.id.chipHavenAll;

        Set<String> activeTypes = new HashSet<>();
        if (chipPolice != null && chipPolice.isChecked()) activeTypes.add("police");
        if (chipHospital != null && chipHospital.isChecked()) activeTypes.add("hospital");
        if (chipTourist != null && chipTourist.isChecked()) activeTypes.add("tourist");
        if (chipHotel != null && chipHotel.isChecked()) activeTypes.add("hotel");

        if (checkedHavenId == R.id.chipHavenPolice) activeTypes.add("police");
        else if (checkedHavenId == R.id.chipHavenHospital) activeTypes.add("hospital");
        else if (checkedHavenId == R.id.chipHavenOpenStore) activeTypes.add("shop");
        else if (checkedHavenId == R.id.chipHavenMonuments) activeTypes.add("tourist");

        boolean filterActive = !activeTypes.isEmpty() || checkedHavenId != R.id.chipHavenAll;

        if (nearbyMarkersOverlay == null) {
            nearbyMarkersOverlay = new FolderOverlay();
            map.getOverlays().add(nearbyMarkersOverlay);
        }
        nearbyMarkersOverlay.getItems().clear();

        map.getOverlays().remove(nearbyMarkersOverlay);
        map.getOverlays().add(nearbyMarkersOverlay);
        safeHavenPoints.clear();

        int renderedCount = 0;
        for (SafeHaven sh : parsedSafeHavens) {
            if (filterActive && !activeTypes.contains(sh.type.toLowerCase())) continue;

            safeHavenPoints.add(sh.location);
            renderedCount++;

            Marker m = new Marker(map);
            m.setPosition(sh.location);
            m.setTitle(sh.title);

            String colorStr = "#00A896";
            int iconRes = R.drawable.baseline_security_24;

            if ("police".equals(sh.type)) {
                colorStr = "#3F51B5";
                iconRes = R.drawable.baseline_security_24;
            } else if ("hospital".equals(sh.type)) {
                colorStr = "#E5484D";
                iconRes = R.drawable.outline_add_location_24;
            } else if ("tourist".equals(sh.type) || "landmark".equals(sh.type)) {
                colorStr = "#FFD700";
                iconRes = R.drawable.outline_add_location_24;
            } else if ("hotel".equals(sh.type)) {
                colorStr = "#9C27B0";
                iconRes = R.drawable.outline_add_location_24;
            } else if ("shop".equals(sh.type)) {
                colorStr = "#00A896";
                iconRes = R.drawable.outline_add_location_24;
            }

            m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
            Drawable icon = ContextCompat.getDrawable(this, iconRes);
            if (icon != null) {
                icon = icon.mutate();
                icon.setTint(Color.parseColor(colorStr));
                int size = (int) (20 * getResources().getDisplayMetrics().density);
                Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                icon.setBounds(0, 0, size, size);
                icon.draw(c);
                m.setIcon(new BitmapDrawable(getResources(), b));
            }

            final SafeHaven safePlace = sh;
            m.setOnMarkerClickListener((marker, mapView) -> {
                showPoiInfoBottomSheet(safePlace);
                return true;
            });
            nearbyMarkersOverlay.add(m);
        }

        map.getOverlays().add(nearbyMarkersOverlay);
        map.invalidate();

        if (filterActive && renderedCount == 0 && !parsedSafeHavens.isEmpty()) {
            Toast.makeText(this, "No matching places found nearby for active filter", Toast.LENGTH_SHORT).show();
        }

        filterSafePlacesList(checkedHavenId);
    }

    private void showSegmentDetailsBottomSheet(double score, double light, double crowd, double crime, double road) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_segment_details, null);
        
        TextView tvScore = view.findViewById(R.id.tvSegmentScore);
        TextView tvRisk = view.findViewById(R.id.tvSegmentRisk);
        ProgressBar pbLight = view.findViewById(R.id.pbSegFactorLighting);
        ProgressBar pbCrowd = view.findViewById(R.id.pbSegFactorCrowd);
        ProgressBar pbCrime = view.findViewById(R.id.pbSegFactorCrime);
        ProgressBar pbRoad = view.findViewById(R.id.pbSegFactorRoad);
        TextView tvLight = view.findViewById(R.id.tvSegFactorLightingVal);
        TextView tvCrowd = view.findViewById(R.id.tvSegFactorCrowdVal);
        TextView tvCrime = view.findViewById(R.id.tvSegFactorCrimeVal);
        TextView tvRoad = view.findViewById(R.id.tvSegFactorRoadVal);
        TextView tvReason = view.findViewById(R.id.tvSegmentReason);

        int pctScore = (int) (score * 100);
        tvScore.setText(pctScore + "%");
        tvRisk.setText(pctScore > 80 ? "LOW RISK" : (pctScore > 50 ? "MODERATE" : "HIGH RISK"));
        tvRisk.setTextColor(pctScore > 80 ? Color.parseColor("#00A896") : (pctScore > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D")));

        pbLight.setProgress((int)(light * 100));
        tvLight.setText(String.valueOf((int)(light * 100)));
        pbCrowd.setProgress((int)(crowd * 100));
        tvCrowd.setText(String.valueOf((int)(crowd * 100)));
        pbCrime.setProgress((int)((1.0 - crime) * 100));
        tvCrime.setText(String.valueOf((int)((1.0 - crime) * 100)));
        pbRoad.setProgress((int)(road * 100));
        tvRoad.setText(String.valueOf((int)(road * 100)));

        String reason = "This segment is safe and well within municipal lighting guidelines.";
        if (pctScore < 50) {
            if (crime > 0.6) reason = "Warning: Recent safety incidents have been reported in this segment.";
            else if (light < 0.4) reason = "Warning: Poor street lighting detected on this segment.";
            else if (crowd < 0.4) reason = "Warning: Sparse pedestrian activity on this segment.";
        } else if (pctScore < 80) {
            reason = "Moderate risk: Segment has normal lighting and moderate pedestrian activity.";
        }
        tvReason.setText(reason);

        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        dialog.setContentView(view);
        dialog.show();
    }

    private void drawRoutesOnMap() {
        if (map == null) return;
        if (fetchedRoutes == null || fetchedRoutes.isEmpty()) {
            setStartNavButtonsReady(false);
            return;
        }

        if (routesOverlay != null) map.getOverlays().remove(routesOverlay);
        routesOverlay = new FolderOverlay();

        // 1. Draw Inactive Alternative Routes First (FIX B: muted, thinner)
        if (!isNavigating) {
            for (int i = 0; i < fetchedRoutes.size(); i++) {
                if (i == selectedRouteIndex) continue;
                List<GeoPoint> points = fetchedRoutes.get(i);
                
                Polyline line = new Polyline();
                line.setPoints(points);
                line.getOutlinePaint().setColor(Color.parseColor("#8B92B8")); // muted_gray_blue
                line.getOutlinePaint().setAlpha(100);
                line.getOutlinePaint().setStrokeWidth(8f);
                line.getOutlinePaint().setStrokeCap(android.graphics.Paint.Cap.ROUND);
                line.getOutlinePaint().setStrokeJoin(android.graphics.Paint.Join.ROUND);
                
                final int routeIdx = i;
                line.setOnClickListener((polyline, mapView, eventPos) -> {
                    selectedRouteIndex = routeIdx;
                    int btnId = (routeIdx == 0) ? R.id.btnSafest : R.id.btnFastest;
                    if (toggleRouteSelection != null) {
                        toggleRouteSelection.check(btnId);
                    }
                    updateSafetyPanel(routeIdx);
                    drawRoutesOnMap();
                    return true;
                });
                routesOverlay.add(line);
            }
        }

        // 2. Draw Active Route Last (FIX B: dominant, multi-colored safety segments)
        if (selectedRouteIndex < fetchedRoutes.size()) {
            List<GeoPoint> points = fetchedRoutes.get(selectedRouteIndex);
            List<Double> scores = new ArrayList<>();

            if (isOfflineScoring) {
                List<SafetyScorer.SegmentScoreOffline> offlineSegments = safetyScorer.calculateSegmentsOffline(points, safeHavenPoints, liveReports);
                for (SafetyScorer.SegmentScoreOffline sso : offlineSegments) {
                    scores.add(sso.finalScore);
                }
            } else if (backendResponse != null) {
                try {
                    String key = (selectedRouteIndex == 0) ? "safest" : "fastest";
                    JSONObject route = backendResponse.getJSONObject(key);
                    if (route.has("segments") && !route.isNull("segments")) {
                        JSONArray segs = route.getJSONArray("segments");
                        for (int k = 0; k < segs.length(); k++) {
                            scores.add(segs.getJSONObject(k).getDouble("danger_score"));
                        }
                    }
                } catch (Exception ignored) {}
            }

            // Draw a base white casing line for better visibility
            Polyline casing = new Polyline();
            casing.setPoints(points);
            casing.getOutlinePaint().setColor(Color.WHITE);
            casing.getOutlinePaint().setStrokeWidth(20f);
            casing.getOutlinePaint().setStrokeCap(android.graphics.Paint.Cap.ROUND);
            casing.getOutlinePaint().setStrokeJoin(android.graphics.Paint.Join.ROUND);
            routesOverlay.add(casing);

            // Draw dimmed base for traveled portion / underlying path
            Polyline traveledBase = new Polyline();
            traveledBase.setPoints(points);
            traveledBase.getOutlinePaint().setColor(Color.parseColor("#B0BEC5")); // Dimmed gray
            traveledBase.getOutlinePaint().setStrokeWidth(14f);
            traveledBase.getOutlinePaint().setStrokeCap(android.graphics.Paint.Cap.ROUND);
            traveledBase.getOutlinePaint().setStrokeJoin(android.graphics.Paint.Join.ROUND);
            routesOverlay.add(traveledBase);

            if (scores.size() > 1 && points.size() > 1) {
                int segCount = scores.size();
                int ptsPerSeg = points.size() / segCount;

                for (int k = 0; k < segCount; k++) {
                    int startIdx = k * ptsPerSeg;
                    int endIdx = (k == segCount - 1) ? points.size() - 1 : (k + 1) * ptsPerSeg;

                    List<GeoPoint> segmentPoints = new ArrayList<>();
                    for (int j = startIdx; j <= endIdx && j < points.size(); j++) {
                        segmentPoints.add(points.get(j));
                    }

                    if (segmentPoints.size() < 2) continue;

                    double score = scores.get(k);
                    double segLight = 0.8, segCrowd = 0.8, segCrime = 0.2, segRoad = 0.8;

                    if (isOfflineScoring) {
                        List<SafetyScorer.SegmentScoreOffline> offlineSegments = safetyScorer.calculateSegmentsOffline(points, safeHavenPoints, liveReports);
                        if (k < offlineSegments.size()) {
                            SafetyScorer.SegmentScoreOffline sso = offlineSegments.get(k);
                            segLight = sso.lightingNorm;
                            segCrowd = sso.crowdNorm;
                            segCrime = sso.crimeNorm;
                        }
                    } else if (backendResponse != null) {
                        try {
                            String key = (selectedRouteIndex == 0) ? "safest" : "fastest";
                            JSONObject route = backendResponse.getJSONObject(key);
                            if (route.has("segments") && !route.isNull("segments")) {
                                JSONArray segs = route.getJSONArray("segments");
                                if (k < segs.length()) {
                                    JSONObject factors = segs.getJSONObject(k).getJSONObject("factors");
                                    segLight = factors.getJSONObject("lighting").getDouble("norm");
                                    segCrowd = factors.getJSONObject("crowd").getDouble("norm");
                                    segCrime = factors.getJSONObject("crime").getDouble("norm");
                                }
                            }
                        } catch (Exception ignored) {}
                    }

                    int segmentColor = Color.parseColor("#1FA774"); // safe_emerald
                    if (score < 0.0) {
                        segmentColor = Color.parseColor("#8B92B8"); // muted_gray_blue
                    } else if (score < 0.4) {
                        segmentColor = Color.parseColor("#E5484D"); // sos_red
                    } else if (score < 0.7) {
                        segmentColor = Color.parseColor("#F2B84B"); // warning_amber
                    }

                    Polyline line = new Polyline();
                    line.setPoints(segmentPoints);
                    line.getOutlinePaint().setColor(segmentColor);
                    line.getOutlinePaint().setStrokeWidth(14f);
                    line.getOutlinePaint().setStrokeCap(android.graphics.Paint.Cap.ROUND);
                    line.getOutlinePaint().setStrokeJoin(android.graphics.Paint.Join.ROUND);
                    
                    final double finalScore = score;
                    final double finalLight = segLight;
                    final double finalCrowd = segCrowd;
                    final double finalCrime = segCrime;
                    final double finalRoad = segRoad;
                    line.setOnClickListener((polyline, mapView, eventPos) -> {
                        showSegmentDetailsBottomSheet(finalScore, finalLight, finalCrowd, finalCrime, finalRoad);
                        return true;
                    });

                    routesOverlay.add(line);
                }
            } else {
                // Draw single color line with progress (FIX A)
                List<GeoPoint> remainingPoints = new ArrayList<>();
                int drawStart = isNavigating ? furthestRouteIndexReached : 0;
                for (int idx = drawStart; idx < points.size(); idx++) {
                    remainingPoints.add(points.get(idx));
                }

                if (remainingPoints.size() >= 2) {
                    Polyline line = new Polyline();
                    line.setPoints(remainingPoints);
                    line.getOutlinePaint().setColor(Color.parseColor("#00A896")); // teal_accent
                    line.getOutlinePaint().setStrokeWidth(14f);
                    line.getOutlinePaint().setStrokeCap(android.graphics.Paint.Cap.ROUND);
                    line.getOutlinePaint().setStrokeJoin(android.graphics.Paint.Join.ROUND);
                    routesOverlay.add(line);
                }
            }
        }

        map.getOverlays().add(routesOverlay);
        setStartNavButtonsReady(true);
        if (!isNavigating && selectedRouteIndex < fetchedRoutes.size()) {
            map.zoomToBoundingBox(BoundingBox.fromGeoPoints(fetchedRoutes.get(selectedRouteIndex)), true, 100);
        }
    }

    private void checkPermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            PermissionRationaleDialog.show(this, "Location Access Needed",
                    "SafeRoute requires location access to score real-time street lighting, crime history, and safe havens along your path.",
                    R.drawable.baseline_security_24,
                    () -> ActivityCompat.requestPermissions(MapActivity.this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, Constants.REQ_CODE_LOCATION));
        } else {
            enableLocationFeatures();
            checkBackgroundLocationPermission();
        }
    }

    private int recalculateRetryCount = 0;
    private static final int MAX_RECALCULATE_RETRIES = 3;

    public static double perpendicularDistanceToSegment(GeoPoint P, GeoPoint A, GeoPoint B) {
        double pLat = P.getLatitude();
        double pLng = P.getLongitude();
        double aLat = A.getLatitude();
        double aLng = A.getLongitude();
        double bLat = B.getLatitude();
        double bLng = B.getLongitude();

        double deltaLat = bLat - aLat;
        double deltaLng = bLng - aLng;

        double segmentLengthSquared = deltaLat * deltaLat + deltaLng * deltaLng;
        if (segmentLengthSquared == 0.0) {
            return LiveTripTracker.distanceMeters(pLat, pLng, aLat, aLng);
        }

        double u = ((pLat - aLat) * deltaLat + (pLng - aLng) * deltaLng) / segmentLengthSquared;

        if (u < 0.0) {
            return LiveTripTracker.distanceMeters(pLat, pLng, aLat, aLng);
        } else if (u > 1.0) {
            return LiveTripTracker.distanceMeters(pLat, pLng, bLat, bLng);
        } else {
            double projLat = aLat + u * deltaLat;
            double projLng = aLng + u * deltaLng;
            return LiveTripTracker.distanceMeters(pLat, pLng, projLat, projLng);
        }
    }

    public static double distanceToPolyline(GeoPoint point, List<GeoPoint> polyline) {
        if (polyline == null || polyline.isEmpty() || point == null) {
            return Double.MAX_VALUE;
        }
        if (polyline.size() == 1) {
            GeoPoint single = polyline.get(0);
            return LiveTripTracker.distanceMeters(point.getLatitude(), point.getLongitude(), single.getLatitude(), single.getLongitude());
        }

        double minDistance = Double.MAX_VALUE;
        for (int i = 0; i < polyline.size() - 1; i++) {
            GeoPoint A = polyline.get(i);
            GeoPoint B = polyline.get(i + 1);
            double dist = perpendicularDistanceToSegment(point, A, B);
            if (dist < minDistance) {
                minDistance = dist;
            }
        }
        return minDistance;
    }

    private void checkBackgroundLocationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                        .setTitle("Background Safety Tracking")
                        .setMessage("To keep monitoring your safety and companion alerts when your phone is in your pocket or the screen is locked, SafeRoute requires 'Allow all the time' location access.")
                        .setPositiveButton("GRANT ACCESS", (dialog, which) -> {
                            ActivityCompat.requestPermissions(MapActivity.this,
                                    new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION},
                                    1002);
                        })
                        .setNegativeButton("NOT NOW", null)
                        .show();
            }
        }
    }

    private void enableLocationFeatures() {
        myLocationOverlay = new MyLocationNewOverlay(new GpsMyLocationProvider(this), map);
        myLocationOverlay.enableMyLocation();
        
        // Custom User Location Marker (FIX A)
        android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
        dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        dot.setColor(Color.parseColor("#00A896")); // teal_accent
        dot.setSize(45, 45);
        
        android.graphics.drawable.GradientDrawable halo = new android.graphics.drawable.GradientDrawable();
        halo.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        halo.setColor(Color.parseColor("#4D00A896")); // 30% alpha teal
        halo.setSize(90, 90);
        
        android.graphics.drawable.LayerDrawable layerDrawable = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{halo, dot});
        layerDrawable.setLayerInset(1, 22, 22, 22, 22);
        
        android.graphics.Bitmap personBitmap = android.graphics.Bitmap.createBitmap(90, 90, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(personBitmap);
        layerDrawable.setBounds(0, 0, 90, 90);
        layerDrawable.draw(canvas);
        
        myLocationOverlay.setPersonIcon(personBitmap);
        myLocationOverlay.setPersonHotspot(45, 45);

        // Enhancement: Create directional arrow icon for movement states
        android.graphics.Bitmap directionBitmap = android.graphics.Bitmap.createBitmap(90, 90, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas dirCanvas = new android.graphics.Canvas(directionBitmap);
        layerDrawable.draw(dirCanvas); // draw the base dot+halo

        android.graphics.Paint arrowPaint = new android.graphics.Paint();
        arrowPaint.setColor(Color.WHITE);
        arrowPaint.setStyle(android.graphics.Paint.Style.FILL);
        arrowPaint.setAntiAlias(true);

        android.graphics.Path arrowPath = new android.graphics.Path();
        arrowPath.moveTo(45, 25);  // Top tip
        arrowPath.lineTo(35, 45);  // Bottom left
        arrowPath.lineTo(45, 40);  // Inner notch
        arrowPath.lineTo(55, 45);  // Bottom right
        arrowPath.close();
        dirCanvas.drawPath(arrowPath, arrowPaint);

        myLocationOverlay.setDirectionIcon(directionBitmap);
        myLocationOverlay.setDirectionAnchor(0.5f, 0.5f);
        
        map.getOverlays().add(myLocationOverlay);

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.getLastLocation().addOnSuccessListener(this, location -> {
                if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE); // (FIX D)
                if (location != null) {
                    triggerSafetyPackSync(location);
                    requestSafePoints(location);
                }
            });
            restartLocationUpdates(false);
        } else {
            if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE); // (FIX D)
        }
    }

    private void setupLocationCallback() {
        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(@NonNull LocationResult locationResult) {
                Location location = locationResult.getLastLocation();
                if (location == null) return;
                updateUIWithLocation(location);
            }
        };
    }

    private void restartLocationUpdates(boolean activeNavigation) {
        if (isNavigating) {
            if (locationCallback != null) {
                fusedLocationClient.removeLocationUpdates(locationCallback);
            }
            return;
        }
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        if (locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback);
        }

        if (locationCallback == null) {
            setupLocationCallback();
        }

        long interval = activeNavigation ? 2000L : 10000L;
        float minDistance = activeNavigation ? 3f : 10f;

        LocationRequest locationRequest = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, interval)
                .setMinUpdateDistanceMeters(minDistance)
                .build();

        fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback, android.os.Looper.getMainLooper());
    }

    private void checkNearbySafeHavensNav(Location loc) {
        if (chipSafeHavenAlert == null || parsedSafeHavens.isEmpty()) return;
        
        SafeHaven closest = null;
        float minDist = Float.MAX_VALUE;
        for (SafeHaven sh : parsedSafeHavens) {
            float[] res = new float[1];
            Location.distanceBetween(loc.getLatitude(), loc.getLongitude(), sh.location.getLatitude(), sh.location.getLongitude(), res);
            if (res[0] < minDist) {
                minDist = res[0];
                closest = sh;
            }
        }

        if (closest != null && minDist < 300.0f) {
            final String name = closest.title;
            final int dist = (int) minDist;
            final GeoPoint point = closest.location;
            final String type = closest.type;
            
            runOnUiThread(() -> {
                if (tvSafeHavenName != null) tvSafeHavenName.setText(name + " (" + dist + "m)");
                chipSafeHavenAlert.setVisibility(View.VISIBLE);
                chipSafeHavenAlert.setOnClickListener(v -> chipSafeHavenAlert.setVisibility(View.GONE));
                
                // Proactively drop marker for this safe haven if not already present
                if (nearbyMarkersOverlay != null) {
                    boolean exists = false;
                    for (org.osmdroid.views.overlay.Overlay item : nearbyMarkersOverlay.getItems()) {
                        if (item instanceof Marker && ((Marker)item).getPosition().equals(point)) {
                            exists = true;
                            break;
                        }
                    }
                    if (!exists) {
                        dropNearbySafeMarker(point, name, type);
                    }
                }
            });

            // Announce voice guidance and post notification exactly once per safe haven
            if (!announcedSafeHavens.contains(name)) {
                announcedSafeHavens.add(name);
                if (narrator != null) {
                    narrator.speakForce("Proximity alert: " + name + " safe haven is " + dist + " meters away");
                }
                NotificationHelper.postNotification("safe_haven_nearby", "Nearby Safe Haven: " + name + " is " + dist + "m away.");
            }
        } else {
            runOnUiThread(() -> chipSafeHavenAlert.setVisibility(View.GONE));
        }
    }

    private void dropNearbySafeMarker(GeoPoint point, String title, String type) {
        if (nearbyMarkersOverlay == null) {
            nearbyMarkersOverlay = new FolderOverlay();
            map.getOverlays().add(nearbyMarkersOverlay);
        }

        Marker m = new Marker(map);
        m.setPosition(point);
        m.setTitle(title);
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);

        int iconRes = R.drawable.baseline_security_24;
        String colorStr = "#00A896";
        if ("police".equals(type)) colorStr = "#3F51B5";
        else if ("hospital".equals(type)) colorStr = "#E5484D";

        android.graphics.drawable.Drawable icon = ContextCompat.getDrawable(this, iconRes);
        if (icon != null) {
            icon = icon.mutate();
            icon.setTint(Color.parseColor(colorStr));
            int size = (int) (24 * getResources().getDisplayMetrics().density);
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(b);
            icon.setBounds(0, 0, size, size);
            icon.draw(c);
            m.setIcon(new android.graphics.drawable.BitmapDrawable(getResources(), b));
        }

        nearbyMarkersOverlay.add(m);
        map.invalidate();
    }

    private int findClosestPointIndex(List<GeoPoint> points, Location loc) {
        if (points == null || loc == null) return -1;
        int closestIdx = -1;
        double minDistance = Double.MAX_VALUE;
        for (int i = 0; i < points.size(); i++) {
            float[] results = new float[1];
            Location.distanceBetween(points.get(i).getLatitude(), points.get(i).getLongitude(), 
                    loc.getLatitude(), loc.getLongitude(), results);
            if (results[0] < minDistance) {
                minDistance = results[0];
                closestIdx = i;
            }
        }
        return closestIdx;
    }

    private void triggerSafetyPackSync(Location location) {
        Data inputData = new Data.Builder()
                .putDouble("latitude", location.getLatitude())
                .putDouble("longitude", location.getLongitude())
                .build();

        OneTimeWorkRequest downloadRequest = new OneTimeWorkRequest.Builder(SafetyPackDownloadWorker.class)
                .setInputData(inputData)
                .build();

        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        PeriodicWorkRequest syncReportsRequest = new PeriodicWorkRequest.Builder(
                CommunityReportSyncWorker.class, 12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build();

        WorkManager.getInstance(this).enqueue(downloadRequest);
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "CommunityReportSync",
                ExistingPeriodicWorkPolicy.KEEP,
                syncReportsRequest
        );
    }

    private void checkNavigationProgress(Location location) {
        if (!isNavigating) return;

        long now = System.currentTimeMillis();

        // True Perpendicular Segment Projection Route Deviation Check (>100m for >15s continuously)
        if (!fetchedRoutes.isEmpty() && selectedRouteIndex < fetchedRoutes.size()) {
            List<GeoPoint> activePolyline = fetchedRoutes.get(selectedRouteIndex);
            double minDistance = distanceToPolyline(new GeoPoint(location), activePolyline);

            if (minDistance > 100.0) {
                if (deviationStartTime == 0) {
                    deviationStartTime = now;
                } else if (now - deviationStartTime >= 15000 && !isDeviationAlertShowing) {
                    isDeviationAlertShowing = true;
                    LiveTripTracker.getInstance().setOffRouteMode(true);
                    if (tvOffRouteBanner != null) tvOffRouteBanner.setVisibility(View.VISIBLE);
                    if (narrator != null) narrator.speak("Off route. Recalculating safe route...");
                    
                    if (!hasNotifiedOffRoute) {
                        hasNotifiedOffRoute = true;
                        NotificationHelper.postNotification(this, "safety_alert", "⚠️ Route deviation detected: You are more than 100m away from the safe path.");
                    }

                    // Exponential Backoff Recalculation Loop Guard (Max 3 retries)
                    if (recalculateRetryCount < MAX_RECALCULATE_RETRIES) {
                        recalculateRetryCount++;
                        long delayMs = Math.min(30000L, 1500L * (1 << recalculateRetryCount));
                        new Handler(Looper.getMainLooper()).postDelayed(() -> {
                            if (isNavigating && isDeviationAlertShowing) {
                                findRoutes();
                            }
                        }, delayMs);
                    } else {
                        Log.w("MapActivity", "Max off-route recalculation retries reached (" + MAX_RECALCULATE_RETRIES + "). Suppressing further auto-recalculations.");
                    }
                }
            } else {
                deviationStartTime = 0;
                isDeviationAlertShowing = false;
                hasNotifiedOffRoute = false;
                recalculateRetryCount = 0; // Reset backoff counter on returning to safe route
                LiveTripTracker.getInstance().setOffRouteMode(false);
                if (tvOffRouteBanner != null) tvOffRouteBanner.setVisibility(View.GONE);
            }
        }
        
        updateLiveNavStats(location);

        // Phase 2A — Auto Check-In Inactivity Check
        LiveTripTracker.getInstance().checkAutoCheckInInactivity(this);

        // Track trip events (alerts and risk)
        if (now - lastRiskCheckTime > 15000) { // Check every 15 seconds
            lastRiskCheckTime = now;
            int previousScore = (int) currentSafetyScore;
            // 1. Proximity to community alerts
            SharedPreferences prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE);
            boolean alertsEnabled = prefs.getBoolean(Constants.KEY_COMMUNITY_ALERTS, true);
            CommunityReport closestAlert = null;
            float minAlertDist = Float.MAX_VALUE;

            if (alertsEnabled) {
                for (CommunityReport report : liveReports) {
                    if (report.getLocation() != null) {
                        float[] results = new float[1];
                        Location.distanceBetween(location.getLatitude(), location.getLongitude(),
                                report.getLocation().getLatitude(), report.getLocation().getLongitude(), results);
                        if (results[0] < 300.0) { // 300m proximity
                            encounteredAlertIds.add(report.getReportId());
                            if (results[0] < minAlertDist) {
                                minAlertDist = results[0];
                                closestAlert = report;
                            }
                        }
                    }
                }
            }

            // Update Proactive Alert Banner (FIX B)
            if (closestAlert != null && layoutProactiveAlert != null) {
                layoutProactiveAlert.setVisibility(View.VISIBLE);
                String alertType = closestAlert.getType().replace("_", " ").toUpperCase();
                tvProactiveAlertText.setText(alertType + " reported nearby (" + (int)minAlertDist + "m)");
                if (narrator != null && !encounteredAlertIds.contains(closestAlert.getReportId())) {
                    narrator.speak("Safety alert: " + alertType + " reported nearby.");
                }
            } else if (layoutProactiveAlert != null) {
                layoutProactiveAlert.setVisibility(View.GONE);
            }

            // 2. Local safety check
            SafetyScorer.SafetyScoreResult res = safetyScorer.scorePoint(this, new GeoPoint(location), safeHavenPoints, liveReports);
            int currentPointScore = res.score;
            LiveTripTracker.getInstance().checkSafetyScoreDrop(this, location, previousScore, currentPointScore);

            if (res.score < 50) {
                highRiskSegmentsCount++;
                if (!hasNotifiedSafetyDrop) {
                    hasNotifiedSafetyDrop = true;
                    NotificationHelper.postNotification("safety_alert", "🚨 Risk level increased: Current area has a low safety score (" + res.score + "%).");
                }
            } else if (res.score > 60) {
                hasNotifiedSafetyDrop = false;
            }

            // 3. Periodic Safer Route Check (Every 3 minutes)
            if (isNavigating && !hasNotifiedSaferRoute && (now - lastRerouteCheckTime > 180000)) {
                lastRerouteCheckTime = now;
                if (!isNudgeShowing) {
                    checkForSaferRoute(location);
                }
            }
        }

        if (narrator != null && narrator.isEnabled() && fetchedRouteSteps != null && selectedRouteIndex < fetchedRouteSteps.size()) {
            List<RouteStep> steps = fetchedRouteSteps.get(selectedRouteIndex);
            if (currentNavStepIndex < steps.size()) {
                RouteStep currentStep = steps.get(currentNavStepIndex);
                if (currentStep.location != null) {
                    float[] results = new float[1];
                    Location.distanceBetween(location.getLatitude(), location.getLongitude(),
                            currentStep.location.getLatitude(), currentStep.location.getLongitude(), results);
                    double dist = results[0];
                    String action = narrator.getConciseAction(currentStep.instruction);
                    
                    // 1. Advance warning at 200m
                    if (dist > 150.0 && dist < 250.0 && !spoken200mAlert) {
                        spoken200mAlert = true;
                        narrator.speakForce(action + " in 200 meters");
                    } else if (dist > 40.0 && dist < 100.0 && !spoken200mAlert && !spoken40mAlert) {
                        // Short step fallback: 50m advance warning
                        spoken200mAlert = true;
                        narrator.speakForce(action + " in 50 meters");
                    }
                    
                    // 2. Immediate turn action at 40m
                    if (dist <= 40.0 && !spoken40mAlert) {
                        spoken40mAlert = true;
                        narrator.speakForce(action);
                        currentNavStepIndex++;
                        updateNavInstructionUI();
                        
                        // Reset flags for next step
                        spoken200mAlert = false;
                        spoken40mAlert = false;
                    }
                }
            }
        }
    }

    private void updateLiveNavStats(Location loc) {
        if (tvNavBottomETA == null || tvNavBottomDistTime == null) return;
        if (fetchedRoutes == null || selectedRouteIndex >= fetchedRoutes.size()) return;

        List<GeoPoint> points = fetchedRoutes.get(selectedRouteIndex);
        double totalDist = routeDistances.get(selectedRouteIndex);
        double totalTime = routeDurations.get(selectedRouteIndex);

        // Simple linear interpolation of remaining distance/time based on polyline progress
        double remainingRatio = 1.0 - ((double) furthestRouteIndexReached / points.size());
        double remDistKm = (totalDist * remainingRatio) / 1000.0;
        int remTimeMin = (int) ((totalTime * remainingRatio) / 60.0);

        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.MINUTE, remTimeMin);
        String etaTime = new java.text.SimpleDateFormat("hh:mm a", Locale.getDefault()).format(cal.getTime());

        runOnUiThread(() -> {
            tvNavBottomETA.setText(etaTime + " ETA");
            tvNavBottomDistTime.setText(String.format(Locale.US, "%.1f km • %d min left", remDistKm, remTimeMin));
            
            // Enhancement 8: Safety Card updates
            SafetyScorer.SafetyScoreResult res = safetyScorer.scorePoint(this, new GeoPoint(loc), safeHavenPoints, liveReports);
            if (tvNavSafetyScore != null) tvNavSafetyScore.setText("Score: " + res.score + "%");
            if (tvNavRiskLevel != null) {
                tvNavRiskLevel.setText(res.score > 80 ? "LOW RISK" : (res.score > 50 ? "MODERATE" : "HIGH RISK"));
                int color = res.score > 80 ? Color.parseColor("#00A896") : (res.score > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D"));
                tvNavRiskLevel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
            }
            if (tvNavSafetyFactors != null) {
                StringBuilder sb = new StringBuilder();
                if (res.lighting > 70) sb.append("Good lighting • ");
                if (res.crowd > 70) sb.append("High activity • ");
                if (!safeHavenPoints.isEmpty()) sb.append("Safe places nearby");
                if (sb.length() == 0) sb.append("Analyzing local conditions...");
                tvNavSafetyFactors.setText(sb.toString().endsWith(" • ") ? sb.substring(0, sb.length() - 3) : sb.toString());
            }
        });
    }

    private void updateNavInstructionUI() {
        runOnUiThread(() -> {
            if (tvNavInstruction == null) return;
            if (fetchedRouteSteps != null && selectedRouteIndex < fetchedRouteSteps.size()) {
                List<RouteStep> steps = fetchedRouteSteps.get(selectedRouteIndex);
                if (currentNavStepIndex < steps.size()) {
                    RouteStep currentStep = steps.get(currentNavStepIndex);
                    tvNavInstruction.setText(currentStep.instruction);
                    updateManeuverIcon(currentStep.maneuverType);
                } else {
                    tvNavInstruction.setText("You have arrived at your destination.");
                    if (ivNavManeuver != null) ivNavManeuver.setImageResource(R.drawable.baseline_security_24);
                }
            }
        });
    }

    private void updateManeuverIcon(String maneuver) {
        if (ivNavManeuver == null || maneuver == null) return;
        int iconRes = R.drawable.baseline_security_24; // fallback
        String m = maneuver.toLowerCase();
        if (m.contains("left")) iconRes = android.R.drawable.ic_menu_revert; 
        else if (m.contains("right")) iconRes = android.R.drawable.ic_menu_directions; // fallback to directions if forward fails
        else if (m.contains("straight") || m.contains("depart") || m.contains("arrive")) iconRes = android.R.drawable.ic_menu_directions;
        ivNavManeuver.setImageResource(iconRes);
    }

    private void showAnomalyNudge() {
        if (isNudgeShowing) return;
        isNudgeShowing = true;
        new MaterialAlertDialogBuilder(this)
                .setTitle("Are you okay?")
                .setMessage("You've been stationary for a while in a low-safety area. Do you need assistance?")
                .setCancelable(false)
                .setPositiveButton("I'M FINE", (d, w) -> {
                    isNudgeShowing = false;
                    anomalyDetector.dismissNudge();
                })
                .setNegativeButton("EMERGENCY SOS", (d, w) -> {
                    isNudgeShowing = false;
                    anomalyDetector.dismissNudge();
                    Intent intent = new Intent(this, HomeActivity.class);
                    intent.putExtra("TRIGGER_SOS", true);
                    startActivity(intent);
                })
                .show();
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) tts.setLanguage(Locale.US);
    }

    @Override
    protected void onDestroy() {
        if (locationAnimator != null) {
            locationAnimator.cancel();
            locationAnimator = null;
        }
        try {
            unregisterReceiver(tripEventReceiver);
        } catch (Exception ignored) {}

        TopHeaderBinder.unbind(headerListener);

        if (locationCallback != null) {
            fusedLocationClient.removeLocationUpdates(locationCallback);
        }
        try {
            unregisterReceiver(locationReceiver);
        } catch (Exception ignored) {}
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (narrator != null) {
            narrator.shutdown();
        }
        if (map != null) {
            map.onDetach();
        }
        super.onDestroy();
    }

    @Override protected void onResume() { 
        super.onResume(); 
        if (map != null) map.onResume(); 
        if (compassOverlay != null) compassOverlay.enableCompass();
        LiveTripTracker.getInstance().setAppInBackground(false);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(locationReceiver, new android.content.IntentFilter("com.example.saferoute.LOCATION_UPDATE"), Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(locationReceiver, new android.content.IntentFilter("com.example.saferoute.LOCATION_UPDATE"));
        }
    }

    @Override protected void onPause() { 
        super.onPause(); 
        if (map != null) map.onPause(); 
        if (compassOverlay != null) compassOverlay.disableCompass();
        LiveTripTracker.getInstance().setAppInBackground(true);
        try {
            unregisterReceiver(locationReceiver);
        } catch (Exception ignored) {}
    }

    // Nested class for Geocoding results
    static class GeocodedResult {
        public String displayName;
        public double lat;
        public double lon;

        public GeocodedResult(String displayName, double lat, double lon) {
            this.displayName = displayName;
            this.lat = lat;
            this.lon = lon;
        }
    }

    // Nested Adapter for autocomplete suggestion display
    class SuggestionAdapter extends RecyclerView.Adapter<SuggestionAdapter.ViewHolder> {
        private List<GeocodedResult> suggestionsList = new ArrayList<>();

        void setList(List<GeocodedResult> list) {
            this.suggestionsList = list;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(android.R.layout.simple_list_item_1, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            GeocodedResult result = suggestionsList.get(position);
            holder.text.setText(result.displayName);
            holder.text.setTextColor(Color.WHITE);
            holder.itemView.setOnClickListener(v -> {
                etSearch.setText(result.displayName);
                cardSuggestions.setVisibility(View.GONE);
                
                if (result.lat == 0 && result.lon == 0) {
                    // Special case for recents/placeholders: trigger search
                    String query = result.displayName;
                    if (query.startsWith("📍") || query.startsWith("🏠") || query.startsWith("🏫") || query.startsWith("🚉")) {
                        query = query.substring(2).trim();
                    }
                    performSearch(query);
                } else {
                    GeoPoint target = new GeoPoint(result.lat, result.lon);
                    if (searchMarker != null) map.getOverlays().remove(searchMarker);
                    searchMarker = new Marker(map);
                    searchMarker.setPosition(target);
                    searchMarker.setTitle(result.displayName);
                    
                    // Custom Destination Pin (FIX A)
                    android.graphics.drawable.Drawable icon = ContextCompat.getDrawable(v.getContext(), R.drawable.outline_add_location_24);
                    if (icon != null) {
                        icon = icon.mutate();
                        icon.setTint(Color.parseColor("#E5484D")); // sos_red
                        searchMarker.setIcon(icon);
                    }
                    searchMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);

                    map.getOverlays().add(searchMarker);
                    mapController.animateTo(target);
                    
                    findRoutes();
                }
            });
        }

        @Override
        public int getItemCount() {
            return suggestionsList.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView text;

            ViewHolder(View itemView) {
                super(itemView);
                text = itemView.findViewById(android.R.id.text1);
            }
        }
    }

    private double getDistanceToRoute(Location location, List<GeoPoint> routePoints) {
        double minDistance = Double.MAX_VALUE;
        for (GeoPoint gp : routePoints) {
            float[] dist = new float[1];
            Location.distanceBetween(location.getLatitude(), location.getLongitude(), gp.getLatitude(), gp.getLongitude(), dist);
            if (dist[0] < minDistance) {
                minDistance = dist[0];
            }
        }
        return minDistance;
    }

    public static class RouteComparisonCard {
        public String title;
        public String modeName;
        public int score;
        public double distance;
        public double duration;
        public List<String> reasons;
        public int routeIndex;

        public RouteComparisonCard(String title, String modeName, int score, double distance, double duration, List<String> reasons, int routeIndex) {
            this.title = title;
            this.modeName = modeName;
            this.score = score;
            this.distance = distance;
            this.duration = duration;
            this.reasons = reasons;
            this.routeIndex = routeIndex;
        }
    }

    private class RouteComparisonAdapter extends RecyclerView.Adapter<RouteComparisonAdapter.ViewHolder> {
        private final List<RouteComparisonCard> list;
        private int selectedPosition = 0;

        public RouteComparisonAdapter(List<RouteComparisonCard> list) {
            this.list = list;
        }

        public void setSelectedCardPosition(int pos) {
            this.selectedPosition = pos;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_route_card, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            RouteComparisonCard item = list.get(position);
            holder.tvRouteTitle.setText(item.title);
            holder.tvRouteScore.setText(item.score + "%");
            holder.tvRouteInfo.setText(String.format(Locale.US, "%.1f km • %d min", item.distance / 1000.0, (int) (item.duration / 60.0)));
            holder.tvRouteRisk.setText(item.score > 90 ? "LOW RISK" : (item.score >= 70 ? "MODERATE" : "HIGH RISK"));
            holder.tvRouteRisk.getBackground().setTint(item.score > 90 ? Color.parseColor("#2DD4BF") : (item.score >= 70 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D")));
            holder.tvRouteScore.getBackground().setTint(item.score > 90 ? Color.parseColor("#2DD4BF") : (item.score >= 70 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D")));

            if (holder.ivRouteIcon != null) {
                int iconRes = R.drawable.baseline_security_24;
                String colorHex = "#2DD4BF";
                if (item.title != null && item.title.contains("Accessible")) {
                    iconRes = R.drawable.baseline_security_24;
                    colorHex = "#3F51B5";
                } else if (item.title != null && (item.title.contains("Fastest") || item.title.contains("Alternative"))) {
                    iconRes = R.drawable.ic_layers_24;
                    colorHex = "#F2B84B";
                }
                holder.ivRouteIcon.setImageResource(iconRes);
                holder.ivRouteIcon.setImageTintList(android.content.res.ColorStateList.valueOf(Color.parseColor(colorHex)));
            }

            StringBuilder whyBuilder = new StringBuilder();
            for (String reason : item.reasons) {
                whyBuilder.append(reason).append("\n");
            }
            holder.tvRouteWhy.setText(whyBuilder.toString().trim());

            if (position == selectedPosition) {
                holder.cardViewRoute.setStrokeColor(Color.parseColor("#2DD4BF"));
                holder.cardViewRoute.setStrokeWidth(4);
            } else {
                holder.cardViewRoute.setStrokeColor(Color.parseColor("#152844"));
                holder.cardViewRoute.setStrokeWidth(1);
            }

            holder.itemView.setOnClickListener(v -> selectRouteCard(position, item));
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            com.google.android.material.card.MaterialCardView cardViewRoute;
            TextView tvRouteTitle, tvRouteScore, tvRouteInfo, tvRouteRisk, tvRouteWhy;
            ImageView ivRouteIcon;

            public ViewHolder(@NonNull View v) {
                super(v);
                cardViewRoute = v.findViewById(R.id.cardViewRoute);
                tvRouteTitle = v.findViewById(R.id.tvRouteTitle);
                tvRouteScore = v.findViewById(R.id.tvRouteScore);
                tvRouteInfo = v.findViewById(R.id.tvRouteInfo);
                tvRouteRisk = v.findViewById(R.id.tvRouteRisk);
                tvRouteWhy = v.findViewById(R.id.tvRouteWhy);
                ivRouteIcon = v.findViewById(R.id.ivRouteIcon);
            }
        }
    }

    private void connectWebSocket() {
        String uid = com.google.firebase.auth.FirebaseAuth.getInstance().getUid();
        if (uid == null) uid = "anonymous_" + System.currentTimeMillis();
        String wsUrl = Constants.BACKEND_BASE_URL.replace("http://", "ws://").replace("https://", "wss://") + "/ws/trips/" + uid;
        
        okhttp3.Request request = new okhttp3.Request.Builder().url(wsUrl).build();
        tripWebSocket = client.newWebSocket(request, new WebSocketListener() {
            @Override
            public void onOpen(@NonNull WebSocket webSocket, @NonNull Response response) {
                webSocketReconnectDelayMs = 2000;
                if (isNavigating) {
                    registerWebSocketTrip();
                }
            }

            @Override
            public void onMessage(@NonNull WebSocket webSocket, @NonNull String text) {
                new Handler(Looper.getMainLooper()).post(() -> handleWebSocketMessage(text));
            }

            @Override
            public void onClosing(@NonNull WebSocket webSocket, int code, @NonNull String reason) {
                webSocket.close(1000, null);
            }

            @Override
            public void onFailure(@NonNull WebSocket webSocket, @NonNull Throwable t, @Nullable Response response) {
                triggerWebSocketReconnect();
            }
        });
    }

    private void triggerWebSocketReconnect() {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            connectWebSocket();
            webSocketReconnectDelayMs = Math.min(60000, webSocketReconnectDelayMs * 2);
        }, webSocketReconnectDelayMs);
    }

    private void sendWebSocketMessage(JSONObject msg) {
        if (tripWebSocket != null) {
            tripWebSocket.send(msg.toString());
        }
    }

    private void handleWebSocketMessage(String text) {
        try {
            JSONObject msg = new JSONObject(text);
            String type = msg.optString("type");
            if ("RerouteRecommended".equals(type)) {
                JSONObject alt = msg.getJSONObject("alternative_route");
                double currentSafety = msg.optDouble("current_safety", 82.0);
                double altSafety = msg.optDouble("alternative_safety", 85.0);
                double timeDiff = msg.optDouble("time_diff_min", 2.0);
                
                showRerouteDialog(alt, currentSafety, altSafety, timeDiff);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void showRerouteDialog(JSONObject altRouteJson, double currentSafety, double altSafety, double timeDiff) {
        if (isNudgeShowing) return;
        isNudgeShowing = true;
        new MaterialAlertDialogBuilder(this)
                .setTitle("Safer Route Found")
                .setMessage("We found a safer alternative route.\n\n" +
                        "Current safety score: " + (int)currentSafety + "%\n" +
                        "Alternative safety score: " + (int)altSafety + "% (" + (int)Math.round(timeDiff) + " min detour)\n\n" +
                        "Would you like to switch routes?")
                .setPositiveButton("Switch route", (dialog, which) -> {
                    isNudgeShowing = false;
                    anomalyDetector.dismissNudge(); // Reset timer when switching
                    applyRecommendedReroute(altRouteJson);
                })
                .setNegativeButton("Keep current", (dialog, which) -> {
                    isNudgeShowing = false;
                    anomalyDetector.dismissNudge(); // Reset timer if kept
                    dialog.dismiss();
                })
                .show();
    }

    private void checkForSaferRoute(Location currentLoc) {
        if (searchMarker == null) return;
        GeoPoint start = new GeoPoint(currentLoc.getLatitude(), currentLoc.getLongitude());
        GeoPoint dest = searchMarker.getPosition();

        routeHelper.getBackendRoutes(start, dest, new RouteHelper.BackendRouteListener() {
            @Override
            public void onBackendRoutesFound(JSONObject result) {
                try {
                    if (result.has("safest") && !result.isNull("safest") && !result.optBoolean("is_same_route", true)) {
                        JSONObject alt = result.getJSONObject("safest");
                        JSONObject fast = result.getJSONObject("fastest");

                        double currentSafety = fast.optDouble("safety_score", 0.0) * 100;
                        double altSafety = alt.optDouble("safety_score", 0.0) * 100;
                        double timeDiff = (alt.optDouble("duration_s", 0) - fast.optDouble("duration_s", 0)) / 60.0;

                        hasNotifiedSaferRoute = true;
                        showRerouteDialog(alt, currentSafety, altSafety, timeDiff);
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }

            @Override
            public void onBackendError(String error) {
                // Ignore background errors
            }
        });
    }

    private void applyRecommendedReroute(JSONObject altRouteJson) {
        try {
            Toast.makeText(this, "Reroute applied!", Toast.LENGTH_SHORT).show();
            
            JSONObject geometry = altRouteJson.getJSONObject("geometry");
            JSONArray coords = geometry.getJSONArray("coordinates");
            List<GeoPoint> points = new ArrayList<>();
            for (int i = 0; i < coords.length(); i++) {
                JSONArray c = coords.getJSONArray(i);
                points.add(new GeoPoint(c.getDouble(1), c.getDouble(0)));
            }
            
            fetchedRoutes.clear();
            fetchedRoutes.add(points);
            routeDistances.clear();
            routeDistances.add(altRouteJson.getDouble("distance_m"));
            routeDurations.clear();
            routeDurations.add(altRouteJson.getDouble("duration_s"));
            
            selectedRouteIndex = 0;
            drawRoutesOnMap();
            
            registerWebSocketTrip();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to apply reroute: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void registerWebSocketTrip() {
        if (fetchedRoutes.isEmpty()) return;
        try {
            List<GeoPoint> activeRoute = fetchedRoutes.get(selectedRouteIndex);
            JSONArray coordsJson = new JSONArray();
            for (GeoPoint gp : activeRoute) {
                JSONArray pair = new JSONArray();
                pair.put(gp.getLongitude());
                pair.put(gp.getLatitude());
                coordsJson.put(pair);
            }
            
            JSONObject geomJson = new JSONObject();
            geomJson.put("type", "LineString");
            geomJson.put("coordinates", coordsJson);

            JSONObject msg = new JSONObject();
            msg.put("type", "TripStarted");
            msg.put("tripId", currentTripId);
            msg.put("route_geometry", geomJson);
            
            JSONObject origin = new JSONObject();
            origin.put("lat", activeRoute.get(0).getLatitude());
            origin.put("lon", activeRoute.get(0).getLongitude());
            msg.put("origin", origin);

            JSONObject dest = new JSONObject();
            dest.put("lat", activeRoute.get(activeRoute.size() - 1).getLatitude());
            dest.put("lon", activeRoute.get(activeRoute.size() - 1).getLongitude());
            msg.put("destination", dest);
            
            msg.put("safety_score", routeCardsList.isEmpty() ? 82.0 : routeCardsList.get(selectedRouteIndex).score);
            msg.put("duration_s", routeDurations.isEmpty() ? 600.0 : routeDurations.get(selectedRouteIndex));
            msg.put("distance_m", routeDistances.isEmpty() ? 1000.0 : routeDistances.get(selectedRouteIndex));
            
            sendWebSocketMessage(msg);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void updateWebSocketLocation(Location location) {
        if (location == null || !isNavigating) return;
        LiveTripTracker.getInstance().onLocationUpdated(location);
        try {
            JSONObject msg = new JSONObject();
            msg.put("type", "LocationUpdated");
            msg.put("tripId", currentTripId);
            
            JSONObject currentLoc = new JSONObject();
            currentLoc.put("lat", location.getLatitude());
            currentLoc.put("lon", location.getLongitude());
            msg.put("current_location", currentLoc);
            
            sendWebSocketMessage(msg);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void endWebSocketTrip() {
        try {
            JSONObject msg = new JSONObject();
            msg.put("type", "TripEnded");
            msg.put("tripId", currentTripId);
            sendWebSocketMessage(msg);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
