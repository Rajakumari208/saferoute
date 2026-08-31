package com.example.saferoute;

import java.util.Collections;
import java.util.List;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.Color;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import org.json.JSONArray;
import org.json.JSONObject;
import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.XYTileSource;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.CustomZoomButtonsController;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.FolderOverlay;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider;
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MapFragment extends Fragment implements TextToSpeech.OnInitListener {

    private MapView map;
    private org.osmdroid.views.MapController mapController;
    private MyLocationNewOverlay myLocationOverlay;
    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback locationCallback;
    private Marker searchMarker;
    private FolderOverlay routesOverlay;

    private EditText etSearch;
    private ImageButton ibVoiceSearch, btnBackSearch, btnMuteNav;
    private android.widget.CheckBox cbPolice, cbHospital, cbTourist, cbHotel;
    private ProgressBar progressBarLoading;
    private FloatingActionButton fabMyLocation, fabNearbyPlaces, btnZoomIn, btnZoomOut;
    private CardView cardSuggestions, cardNavTop, cardNavBottom, cardSafetyAlert, cardCompanionActive, cardOfflineMode, chipSafeHavenAlert;
    private View cardPoiFilters;
    private View viewCompanionPulse;
    private final java.util.Set<String> activeFilters = new java.util.HashSet<>();
    private TextView tvNavInstruction, tvNavETA, tvNavDistance, tvWhyRoute, tvBottomSheetTitle, tvSafetyScore, tvRiskLevel, tvAlertDetails, tvGpsStatus, tvOffRouteBanner, tvSafeHavenName;
    private ImageView ivNavManeuver;
    private MaterialButton btnQuickStartNav, btnSwitchRoute, btnEndTrip, btnNavSOS;
    private BottomSheetBehavior<View> bottomSheetBehavior;
    private RecyclerView rvSearchSuggestions, rvRouteComparison;

    private RouteRepository routeRepository;
    private RouteNarrator narrator;
    private SafetyScorer safetyScorer;
    private SafeHavenProvider safeHavenProvider;
    private TouristPOIHelper touristPOIHelper;
    private SafetyHeatmapOverlay heatmapOverlay;
    
    private final List<CommunityReport> liveReports = new ArrayList<>();
    private final List<GeoPoint> allSafePoints = new ArrayList<>();
    private List<List<GeoPoint>> fetchedRoutes = new ArrayList<>();
    private List<List<RouteStep>> fetchedRouteSteps = new ArrayList<>();
    private List<Double> routeDistances = new ArrayList<>();
    private List<Double> routeDurations = new ArrayList<>();
    private final List<RouteComparisonCard> routeCardsList = new ArrayList<>();
    private Marker userMarker, startMarker;
    private FolderOverlay poiOverlay;
    
    private android.animation.ValueAnimator locationAnimator;
    private GeoPoint lastAnimatedLocation;
    private float lastAnimatedBearing = 0f;
    private boolean spoken200mAlert = false;
    private boolean spoken40mAlert = false;
    private final List<String> announcedSafeHavens = new ArrayList<>();

    private float lastTouchX, lastTouchY;
    private static final int TOUCH_SLOP = 10;

    private int selectedRouteIndex = 0;
    private int currentStepIndex = -1;
    private int highestSafetyScore = 0;
    private boolean hasWarnedNonSafest = false;
    private boolean isNavigating = false;
    private boolean hasNotifiedOffRoute = false;
    private boolean hasNotifiedSafetyDrop = false;
    private boolean isAutoFollowEnabled = true;
    private int adjustedETAMins = 15;
    private int lastSafetyScore = 100;
    private Location lastPoiFetchLocation;
    private Location currentUserLocation = null;
    private int furthestRouteIndexReached = 0;
    private long lastLocationUpdateTime = 0;
    private final Handler gpsSignalHandler = new Handler(Looper.getMainLooper());
    private final Runnable gpsSignalRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isNavigating) return;
            long diff = System.currentTimeMillis() - lastLocationUpdateTime;
            if (diff > 30000) {
                updateGpsStatus("🔴 No GPS signal", Color.parseColor("#E5484D"));
            } else if (diff > 10000) {
                updateGpsStatus("🟡 Weak GPS signal", Color.parseColor("#F2B84B"));
            } else {
                updateGpsStatus("🟢 GPS Active", Color.parseColor("#00A896"));
            }
            gpsSignalHandler.postDelayed(this, 5000);
        }
    };

    private void updateGpsStatus(String status, int color) {
        if (tvGpsStatus != null && isNavigating) {
            tvGpsStatus.setText(status);
            tvGpsStatus.setTextColor(color);
        }
    }

    private SuggestionAdapter suggestionAdapter;
    private RouteComparisonAdapter routeComparisonAdapter;
    private final okhttp3.OkHttpClient client = new okhttp3.OkHttpClient();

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

    private void updateUIWithLocation(Location loc) {
        if (!isAdded()) return;
        currentUserLocation = loc;
        lastLocationUpdateTime = System.currentTimeMillis();
        GeoPoint geoPoint = new GeoPoint(loc);
        
        if (!isNavigating) {
            if (isAutoFollowEnabled && mapController != null) {
                mapController.animateTo(geoPoint);
            }
            if (startMarker != null) {
                startMarker.setPosition(geoPoint);
            }
            map.invalidate();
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
                    if (!isAdded() || !isNavigating || map == null) return;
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
                    
                    // Eased camera follow with smoother rotation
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

            checkNavigationProgress(loc);
            checkVoiceGuidance(geoPoint);
            updatePersistentNavBottomBar();
            checkNearbySafeHavensNav(loc);
            
            // Step 3: Refresh POIs every 500m
            if (lastPoiFetchLocation == null || loc.distanceTo(lastPoiFetchLocation) > 500) {
                lastPoiFetchLocation = loc;
                autoFetchNearbyPois(geoPoint);
            }
        }
    }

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

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        Configuration.getInstance().load(requireContext(), PreferenceManager.getDefaultSharedPreferences(requireContext()));
        return inflater.inflate(R.layout.fragment_map, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        routeRepository = new RouteRepository(new DefaultRoutingProvider());
        narrator = new RouteNarrator(requireContext());
        safetyScorer = new SafetyScorer();
        safeHavenProvider = new OverpassSafeHavenProvider();
        touristPOIHelper = new TouristPOIHelper();
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity());

        bindUI(view);
        if (progressBarLoading != null) progressBarLoading.setVisibility(View.VISIBLE); // Show loader for map init (FIX D)
        setupMap();
        setupSearch();
        setupBottomSheet(view);
        setupLocationCallback();
        fetchLiveReports();

        checkLocationPermissions();
        getUserLocation();

        updateCompanionBanner(isNavigating);
        handleIncomingIntents();
    }

    private void bindUI(View view) {
        map = view.findViewById(R.id.map);
        etSearch = view.findViewById(R.id.etSearch);
        ibVoiceSearch = view.findViewById(R.id.ibVoiceSearch);
        btnBackSearch = view.findViewById(R.id.btnBackSearch);
        btnMuteNav = view.findViewById(R.id.btnMuteNav);
        progressBarLoading = view.findViewById(R.id.progressBarLoading);
        fabMyLocation = view.findViewById(R.id.fabMyLocation);
        fabNearbyPlaces = view.findViewById(R.id.fabNearbyPlaces);
        btnZoomIn = view.findViewById(R.id.btnZoomIn);
        btnZoomOut = view.findViewById(R.id.btnZoomOut);
        cardSuggestions = view.findViewById(R.id.cardSuggestions);
        cardNavTop = view.findViewById(R.id.cardNavTop);
        cardNavBottom = view.findViewById(R.id.cardActiveNav); // Reusing bottom card ID
        tvNavInstruction = view.findViewById(R.id.tvNavInstruction);
        ivNavManeuver = view.findViewById(R.id.ivNavManeuver);
        tvOffRouteBanner = view.findViewById(R.id.tvOffRouteBanner);
        chipSafeHavenAlert = view.findViewById(R.id.chipSafeHavenAlert);
        tvSafeHavenName = view.findViewById(R.id.tvSafeHavenName);

        cardSafetyAlert = view.findViewById(R.id.cardSafetyAlert);
        cardCompanionActive = view.findViewById(R.id.cardCompanionActive);
        cardPoiFilters = view.findViewById(R.id.cardPoiFilters);
        cardOfflineMode = view.findViewById(R.id.cardOfflineMode);
        viewCompanionPulse = view.findViewById(R.id.viewCompanionPulse);
        tvNavInstruction = view.findViewById(R.id.tvNavInstruction);
        tvNavETA = view.findViewById(R.id.tvNavETA);
        tvNavDistance = view.findViewById(R.id.tvNavDistance);
        tvOffRouteBanner = view.findViewById(R.id.tvOffRouteBanner);
        btnEndTrip = view.findViewById(R.id.btnEndTrip);
        btnNavSOS = view.findViewById(R.id.btnNavSOS);
        btnQuickStartNav = view.findViewById(R.id.btnQuickStartNav);
        btnSwitchRoute = view.findViewById(R.id.btnSwitchRoute);
        rvSearchSuggestions = view.findViewById(R.id.rvSearchSuggestions);
        rvRouteComparison = view.findViewById(R.id.rvRouteComparison);
        
        tvWhyRoute = view.findViewById(R.id.tvWhyRoute);
        tvBottomSheetTitle = view.findViewById(R.id.tvBottomSheetTitle);
        tvSafetyScore = view.findViewById(R.id.tvSafetyScore);
        tvRiskLevel = view.findViewById(R.id.tvRiskLevel);
        tvAlertDetails = view.findViewById(R.id.tvAlertDetails);
        tvGpsStatus = view.findViewById(R.id.tvGpsStatus);

        cbPolice = view.findViewById(R.id.cbPolice);
        cbHospital = view.findViewById(R.id.cbHospital);
        cbTourist = view.findViewById(R.id.cbTourist);
        cbHotel = view.findViewById(R.id.cbHotel);

        if (cbPolice != null) {
            cbPolice.setChecked(true);
            activeFilters.add("police");
            cbPolice.setOnCheckedChangeListener((v, isChecked) -> updateFilter("police", isChecked));
        }
        if (cbHospital != null) {
            cbHospital.setChecked(true);
            activeFilters.add("hospital");
            cbHospital.setOnCheckedChangeListener((v, isChecked) -> updateFilter("hospital", isChecked));
        }
        if (cbTourist != null) {
            cbTourist.setChecked(true);
            activeFilters.add("tourist");
            cbTourist.setOnCheckedChangeListener((v, isChecked) -> updateFilter("tourist", isChecked));
        }
        if (cbHotel != null) {
            cbHotel.setChecked(true);
            activeFilters.add("hotel");
            cbHotel.setOnCheckedChangeListener((v, isChecked) -> updateFilter("hotel", isChecked));
        }

        EdgeToEdgeHelper.applyTopInset(view.findViewById(R.id.floatingHeaderArea));
        EdgeToEdgeHelper.applyBottomMarginInset(fabMyLocation);
        EdgeToEdgeHelper.applyBottomMarginInset(view.findViewById(R.id.fabSOS));
        EdgeToEdgeHelper.applyBottomMarginInset(fabNearbyPlaces);
        EdgeToEdgeHelper.applyBottomMarginInset(cardNavBottom);

        EdgeToEdgeHelper.applyPressAnimation(fabMyLocation);
        EdgeToEdgeHelper.applyPressAnimation(fabNearbyPlaces);
        EdgeToEdgeHelper.applyPressAnimation(btnQuickStartNav);
        EdgeToEdgeHelper.applyPressAnimation(btnEndTrip);
        EdgeToEdgeHelper.applyPressAnimation(btnMuteNav);
        EdgeToEdgeHelper.applyPressAnimation(btnSwitchRoute);
        EdgeToEdgeHelper.applyPressAnimation(btnBackSearch);
        EdgeToEdgeHelper.applyPressAnimation(ibVoiceSearch);

        if (btnEndTrip != null) btnEndTrip.setOnClickListener(v -> finishTrip());
        if (btnNavSOS != null) SOSHelper.setupSOSButton(requireActivity(), btnNavSOS);
        if (btnMuteNav != null) {
            btnMuteNav.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                boolean nextState = !narrator.isEnabled();
                narrator.setEnabled(nextState);
                btnMuteNav.setImageResource(nextState ? R.drawable.ic_volume_up_24 : R.drawable.ic_volume_off_24);
                Toast.makeText(requireContext(), nextState ? "Voice Guidance ON" : "Voice Guidance MUTED", Toast.LENGTH_SHORT).show();
            });
        }

        if (btnZoomIn != null) {
            btnZoomIn.setOnClickListener(v -> {
                if (mapController != null) mapController.zoomIn();
            });
        }
        if (btnZoomOut != null) {
            btnZoomOut.setOnClickListener(v -> {
                if (mapController != null) mapController.zoomOut();
            });
        }

        rvSearchSuggestions.setLayoutManager(new LinearLayoutManager(requireContext()));
        suggestionAdapter = new SuggestionAdapter();
        rvSearchSuggestions.setAdapter(suggestionAdapter);

        rvRouteComparison.setLayoutManager(new LinearLayoutManager(requireContext()));
        routeComparisonAdapter = new RouteComparisonAdapter(routeCardsList);
        rvRouteComparison.setAdapter(routeComparisonAdapter);

        fabNearbyPlaces.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            if (cardPoiFilters != null) {
                int visibility = cardPoiFilters.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE;
                cardPoiFilters.setVisibility(visibility);
            }
        });
        btnSwitchRoute.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            cardSafetyAlert.setVisibility(View.GONE);
            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        });

        View fabSOS = view.findViewById(R.id.fabSOS);
        SOSHelper.setupSOSButton(requireActivity(), fabSOS);

        View topHeader = view.findViewById(R.id.topHeaderLayout);
        if (topHeader != null) headerRegistration = TopHeaderBinder.bind(requireActivity(), topHeader, "Explore", false);
        
        view.findViewById(R.id.btnQuickStartNav).setOnClickListener(v -> {
            try {
                startNavigation();
            } catch (Exception e) {
                Log.e("SafeRoute", "Start navigation failed", e);
                if (getContext() != null) {
                    Toast.makeText(getContext(), "Start navigation failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
        });

        FloatingActionButton fabHeatmap = view.findViewById(R.id.fabHeatmapToggle);
        if (fabHeatmap != null) {
            EdgeToEdgeHelper.applyPressAnimation(fabHeatmap);
            fabHeatmap.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                if (heatmapOverlay == null) {
                    heatmapOverlay = new SafetyHeatmapOverlay();
                    if (map != null) {
                        // Add heatmap at the bottom (index 0) but above tiles
                        map.getOverlays().add(0, heatmapOverlay);
                    }
                }
                
                boolean newStatus = !heatmapOverlay.isHeatmapEnabled();
                heatmapOverlay.setEnabled(newStatus);
                
                // Also update heatmap with current POI/Report data before enabling
                if (newStatus) {
                    heatmapOverlay.updateDataSources(allSafePoints, allSafePoints, liveReports);
                }

                fabHeatmap.setImageTintList(android.content.res.ColorStateList.valueOf(
                        newStatus ? Color.parseColor("#00A896") : Color.parseColor("#8B92B8")));
                
                if (map != null) {
                    map.invalidate();
                }
                
                if (getContext() != null) {
                    Toast.makeText(getContext(), newStatus ? "Safety Heatmap Enabled" : "Safety Heatmap Disabled", Toast.LENGTH_SHORT).show();
                }
            });
        }

        View btnShareLive = view.findViewById(R.id.btnShareLiveLocation);
        if (btnShareLive != null) {
            btnShareLive.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                shareLiveLocationIntent();
            });
        }

        View btnCopyLive = view.findViewById(R.id.btnCopyLiveLocation);
        if (btnCopyLive != null) {
            btnCopyLive.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                copyLiveLocationLink();
            });
        }
    }

    private void updateFilter(String category, boolean isChecked) {
        if (isChecked) activeFilters.add(category);
        else activeFilters.remove(category);
        refreshPois();
    }

    private void refreshPois() {
        GeoPoint myLoc = (myLocationOverlay != null) ? myLocationOverlay.getMyLocation() : null;
        if (myLoc == null) {
            // Try to get from fused location if overlay is null
            if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                fusedLocationClient.getLastLocation().addOnSuccessListener(loc -> {
                    if (loc != null) refreshPoisAtLocation(new GeoPoint(loc));
                });
            }
            return;
        }
        refreshPoisAtLocation(myLoc);
    }

    private void refreshPoisAtLocation(GeoPoint myLoc) {
        if (poiOverlay == null) {
            poiOverlay = new FolderOverlay();
            map.getOverlays().add(poiOverlay);
        }
        poiOverlay.getItems().clear();
        
        // Ensure POI overlay is always at the top of the stack
        map.getOverlays().remove(poiOverlay);
        map.getOverlays().add(poiOverlay);

        if (activeFilters.isEmpty()) {
            map.invalidate();
            return;
        }

        if (progressBarLoading != null) progressBarLoading.setVisibility(View.VISIBLE);

        // Combined query logic could be here, but using existing providers for now
        if (activeFilters.contains("tourist")) {
            List<GeoPoint> singleList = new ArrayList<>(); singleList.add(myLoc);
            touristPOIHelper.findLandmarksAlongRoute(singleList, new TouristPOIHelper.TouristPOIListener() {
                @Override public void onLandmarksFound(List<TouristPOIHelper.Landmark> landmarks) {
                    if (!isAdded()) return;
                    requireActivity().runOnUiThread(() -> {
                        for (TouristPOIHelper.Landmark lm : landmarks) {
                            SafetyScorer.SafeHavenPoint p = new SafetyScorer.SafeHavenPoint(lm.location, "tourist", lm.name);
                            if (!allSafePoints.contains(p)) allSafePoints.add(p);
                            dropPoiMarker(lm.location, lm.name, R.drawable.ic_logo_shield_pin, Color.parseColor("#F2B84B")); // Gold/Amber
                        }
                        map.invalidate();
                    });
                }
                @Override public void onSearchError(String error) {}
            });
        }

        if (activeFilters.contains("police") || activeFilters.contains("hospital") || activeFilters.contains("hotel")) {
            safeHavenProvider.queryNearbySafeHavens(myLoc, 2000, new SafeHavenProvider.SafeHavenCallback() {
                @Override public void onSuccess(List<SafetyScorer.SafeHavenPoint> points) {
                    if (!isAdded()) return;
                    requireActivity().runOnUiThread(() -> {
                        if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE);
                        for (SafetyScorer.SafeHavenPoint p : points) {
                            if (!allSafePoints.contains(p)) allSafePoints.add(p);
                            
                            String type = p.getType();
                            // Normalize types for filtering
                            boolean match = activeFilters.contains(type);
                            if (!match && "attraction".equals(type) && activeFilters.contains("tourist")) match = true;
                            
                            if (match) {
                                int icon = R.drawable.outline_add_location_24;
                                int color = Color.parseColor("#00A896");
                                if ("police".equals(type)) {
                                    icon = R.drawable.baseline_security_24;
                                    color = Color.parseColor("#00A896");
                                } else if ("hospital".equals(type)) {
                                    color = Color.parseColor("#E5484D");
                                } else if ("hotel".equals(type)) {
                                    color = Color.parseColor("#3F51B5"); // Blue for Hotels
                                } else if ("attraction".equals(type) || "tourist".equals(type)) {
                                    icon = R.drawable.ic_logo_shield_pin;
                                    color = Color.parseColor("#F2B84B");
                                }
                                dropPoiMarker(p, p.getName(), icon, color);
                            }
                        }
                        map.invalidate();
                        
                        // If we just fetched new points, re-score routes to update UI with real-time data
                        if (isAdded() && !fetchedRoutes.isEmpty()) {
                             scoreAndDisplayRoutes();
                        }
                    });
                }
                @Override public void onFailure(Throwable t) {
                    if (isAdded()) requireActivity().runOnUiThread(() -> { if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE); });
                }
            });
        } else {
             if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE);
        }
    }

    private void setupMap() {
        if (map == null) return;
        map.setMultiTouchControls(true);
        map.setFlingEnabled(true);
        map.getZoomController().setVisibility(CustomZoomButtonsController.Visibility.NEVER);
        mapController = (org.osmdroid.views.MapController) map.getController();
        mapController.setZoom(15.0);
        map.setTileSource(new XYTileSource("MapTilerMinimal", 0, 20, 256, ".png?key=" + Constants.MAPTILER_API_KEY,
                new String[]{"https://api.maptiler.com/maps/dataviz-dark/256/"}));

        // Enable hardware acceleration
        map.setLayerType(View.LAYER_TYPE_HARDWARE, null);

        myLocationOverlay = new MyLocationNewOverlay(new GpsMyLocationProvider(requireContext()), map);
        myLocationOverlay.enableMyLocation();
        myLocationOverlay.setDrawAccuracyEnabled(true);
        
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
        
        map.getOverlays().add(myLocationOverlay);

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
                        isAutoFollowEnabled = false;
                    }
                    break;
            }
            return false;
        });

        // Add Map Click Listener for Destination Selection
        org.osmdroid.views.overlay.MapEventsOverlay mapEventsOverlay = new org.osmdroid.views.overlay.MapEventsOverlay(new org.osmdroid.events.MapEventsReceiver() {
            @Override
            public boolean singleTapConfirmedHelper(GeoPoint p) {
                if (!isNavigating) {
                    setDestination(p, "Pinned Location");
                    return true;
                }
                return false;
            }

            @Override
            public boolean longPressHelper(GeoPoint p) {
                if (!isNavigating) {
                    setDestination(p, "Pinned Location");
                    return true;
                }
                return false;
            }
        });
        map.getOverlays().add(0, mapEventsOverlay);

        if (fabMyLocation != null) {
            fabMyLocation.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                if (myLocationOverlay.getMyLocation() != null) {
                    mapController.animateTo(myLocationOverlay.getMyLocation());
                    isAutoFollowEnabled = true;
                } else {
                    checkLocationPermissions();
                    getUserLocation();
                }
            });
        }
    }

    private void checkLocationPermissions() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(requireActivity(), new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 100);
        }
    }

    private void setupSearch() {
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) { performSearch(etSearch.getText().toString()); return true; }
            return false;
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            private Handler handler = new Handler(Looper.getMainLooper());
            private Runnable runnable;
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (runnable != null) handler.removeCallbacks(runnable);
                if (s.length() > 2) { runnable = () -> fetchSearchSuggestions(s.toString()); handler.postDelayed(runnable, 500); }
                else cardSuggestions.setVisibility(View.GONE);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        ibVoiceSearch.setOnClickListener(v -> {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            startActivityForResult(intent, Constants.REQ_CODE_VOICE_SEARCH);
        });

        btnBackSearch.setOnClickListener(v -> { etSearch.setText(""); cardSuggestions.setVisibility(View.GONE); });
    }

    private void setupBottomSheet(View view) {
        View bottomSheet = view.findViewById(R.id.routeBottomSheet);
        bottomSheetBehavior = BottomSheetBehavior.from(bottomSheet);
        bottomSheetBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);
    }

    private void handleIncomingIntents() {
        Intent intent = requireActivity().getIntent();
        if (intent == null) return;
        
        String openMode = intent.getStringExtra("OPEN_MODE");
        if ("SEARCH".equalsIgnoreCase(openMode) || intent.getBooleanExtra("autoStartSearch", false)) {
            checkLocationPermissions();
            getUserLocation(); // Detect and pin current location immediately
            etSearch.requestFocus();
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) requireContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(etSearch, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            }, 300);
        }

        if ("SAFE_PLACES".equalsIgnoreCase(openMode) || intent.getBooleanExtra("SHOW_NEARBY", false)) {
            getUserLocation();
            showSafePlacesDialog();
        }

        double lat = intent.getDoubleExtra("DEST_LAT", 0.0);
        double lng = intent.getDoubleExtra("DEST_LNG", 0.0);
        String name = intent.getStringExtra("DEST_NAME");
        if (lat != 0.0 && lng != 0.0) setDestination(new GeoPoint(lat, lng), name != null ? name : "Destination");
        
        intent.removeExtra("OPEN_MODE");
        intent.removeExtra("autoStartSearch");
        intent.removeExtra("SHOW_NEARBY");
        intent.removeExtra("DEST_LAT");
        intent.removeExtra("DEST_LNG");
        intent.removeExtra("DEST_NAME");
    }

    private void setDestination(GeoPoint target, String name) {
        if (searchMarker != null) map.getOverlays().remove(searchMarker);
        searchMarker = new Marker(map); 
        searchMarker.setPosition(target); 
        searchMarker.setTitle(name);
        
        // Custom Destination Pin (FIX A)
        android.graphics.drawable.Drawable icon = ContextCompat.getDrawable(requireContext(), R.drawable.outline_add_location_24);
        if (icon != null) {
            icon = icon.mutate();
            icon.setTint(Color.parseColor("#E5484D")); // sos_red
            searchMarker.setIcon(icon);
        }
        searchMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        
        map.getOverlays().add(searchMarker); 
        mapController.animateTo(target); 
        etSearch.setText(name);
        
        // Fetch real-time safety data around the destination to ensure accurate scoring
        refreshPoisAtLocation(target);

        findRoutes();
    }

    private void performSearch(String query) {
        if (query.isEmpty()) return;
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

        okhttp3.Request req = new okhttp3.Request.Builder().url(url).header("User-Agent", "SafeRoute-Android-App").build();
        client.newCall(req).enqueue(new okhttp3.Callback() {
            @Override public void onFailure(@NonNull okhttp3.Call call, @NonNull java.io.IOException e) { if (isAdded()) requireActivity().runOnUiThread(() -> progressBarLoading.setVisibility(View.GONE)); }
            @Override public void onResponse(@NonNull okhttp3.Call call, @NonNull okhttp3.Response response) throws java.io.IOException {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        org.json.JSONArray array = new org.json.JSONArray(response.body().string());
                        List<GeocodedResult> results = new ArrayList<>();
                        for (int i = 0; i < array.length(); i++) {
                            org.json.JSONObject obj = array.getJSONObject(i);
                            results.add(new GeocodedResult(obj.getString("display_name"), obj.getDouble("lat"), obj.getDouble("lon")));
                        }

                        if (userLoc != null && !results.isEmpty()) {
                            List<GeocodedResult> nearby = new ArrayList<>();
                            for (GeocodedResult res : results) {
                                float[] dist = new float[1];
                                Location.distanceBetween(userLoc.getLatitude(), userLoc.getLongitude(), res.lat, res.lon, dist);
                                if (dist[0] <= 50000.0) nearby.add(res);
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
                        if (isAdded()) requireActivity().runOnUiThread(() -> {
                            progressBarLoading.setVisibility(View.GONE);
                            if (!finalResults.isEmpty()) { cardSuggestions.setVisibility(View.VISIBLE); suggestionAdapter.setList(finalResults); }
                            else Toast.makeText(requireContext(), "No matching location found nearby", Toast.LENGTH_SHORT).show();
                        });
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    private void fetchSearchSuggestions(String query) {
        GeoPoint userLoc = (myLocationOverlay != null && myLocationOverlay.getMyLocation() != null) ?
                myLocationOverlay.getMyLocation() : null;

        String url = "https://nominatim.openstreetmap.org/search?q=" + Uri.encode(query) + "&format=json&limit=10";
        if (userLoc != null) {
            double lat = userLoc.getLatitude();
            double lon = userLoc.getLongitude();
            url += String.format(Locale.US, "&lat=%.6f&lon=%.6f&viewbox=%.6f,%.6f,%.6f,%.6f&bounded=0",
                    lat, lon, lon - 0.5, lat + 0.5, lon + 0.5, lat - 0.5);
        }

        okhttp3.Request req = new okhttp3.Request.Builder().url(url).header("User-Agent", "SafeRoute-Android-App").build();
        client.newCall(req).enqueue(new okhttp3.Callback() {
            @Override public void onFailure(@NonNull okhttp3.Call call, @NonNull java.io.IOException e) {}
            @Override public void onResponse(@NonNull okhttp3.Call call, @NonNull okhttp3.Response response) throws java.io.IOException {
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        org.json.JSONArray array = new org.json.JSONArray(response.body().string());
                        List<GeocodedResult> results = new ArrayList<>();
                        for (int i = 0; i < array.length(); i++) {
                            org.json.JSONObject obj = array.getJSONObject(i);
                            results.add(new GeocodedResult(obj.getString("display_name"), obj.getDouble("lat"), obj.getDouble("lon")));
                        }

                        if (userLoc != null && !results.isEmpty()) {
                            List<GeocodedResult> nearby = new ArrayList<>();
                            for (GeocodedResult res : results) {
                                float[] dist = new float[1];
                                Location.distanceBetween(userLoc.getLatitude(), userLoc.getLongitude(), res.lat, res.lon, dist);
                                if (dist[0] <= 50000.0) nearby.add(res);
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
                        if (isAdded()) requireActivity().runOnUiThread(() -> { suggestionAdapter.setList(finalResults); cardSuggestions.setVisibility(finalResults.isEmpty() ? View.GONE : View.VISIBLE); });
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    private void findRoutes() {
        if (searchMarker == null) return;
        progressBarLoading.setVisibility(View.VISIBLE);
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            checkLocationPermissions();
            return;
        }
        fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
            if (location == null) {
                fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).addOnSuccessListener(freshLoc -> {
                    if (freshLoc != null) proceedToFindRoutes(freshLoc);
                    else {
                        progressBarLoading.setVisibility(View.GONE);
                        Toast.makeText(requireContext(), "Unable to determine current location", Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
                proceedToFindRoutes(location);
            }
        });
    }

    private void proceedToFindRoutes(Location location) {
        GeoPoint start = new GeoPoint(location.getLatitude(), location.getLongitude());
        
        // Add clearly visible START marker
        if (startMarker != null) map.getOverlays().remove(startMarker);
        startMarker = new Marker(map);
        startMarker.setPosition(start);
        startMarker.setTitle("Current Location");
        startMarker.setIcon(ContextCompat.getDrawable(requireContext(), R.drawable.ic_logo_shield_pin));
        if (startMarker.getIcon() != null) startMarker.getIcon().setTint(Color.parseColor("#00A896"));
        map.getOverlays().add(startMarker);

        routeRepository.calculateRoutes(start, searchMarker.getPosition(), new RoutingProvider.RouteCallback() {
            @Override public void onSuccess(List<List<GeoPoint>> routes, List<Double> distances, List<Double> durations, List<List<RouteStep>> steps, String rawResponse) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    progressBarLoading.setVisibility(View.GONE);
                    fetchedRoutes = routes; routeDistances = distances; routeDurations = durations; fetchedRouteSteps = steps;
                    scoreAndDisplayRoutes();
                });
            }
            @Override public void onFailure(Throwable t) { 
                if (isAdded()) requireActivity().runOnUiThread(() -> {
                    progressBarLoading.setVisibility(View.GONE);
                    Toast.makeText(requireContext(), "Route calculation failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
                    Log.e("MapFragment", "Routing Error", t);
                }); 
            }
        });
    }

    private void scoreAndDisplayRoutes() {
        if (fetchedRoutes.isEmpty()) return;
        routeCardsList.clear();

        for (int i = 0; i < fetchedRoutes.size(); i++) {
            List<GeoPoint> points = fetchedRoutes.get(i);
            double dist = routeDistances.get(i);
            double dur = routeDurations.get(i);
            
            SafetyScorer.RouteMetadata meta = new SafetyScorer.RouteMetadata(points, dist, dur);
            SafetyScorer.SafetyScoreResult result = safetyScorer.calculateScore(meta, allSafePoints, liveReports);
            
            String label = "Route " + (i + 1);
            routeCardsList.add(new RouteComparisonCard(label, label.toLowerCase(), result.score, dist, dur, result.reasons, i));
        }

        // Sort candidate routes descending by safety score
        java.util.Collections.sort(routeCardsList, (c1, c2) -> Integer.compare(c2.score, c1.score));

        // Auto-select the top-scoring route as the recommended "Safest Route"
        if (!routeCardsList.isEmpty()) {
            routeCardsList.get(0).title = "Safest Route ⭐";
            routeCardsList.get(0).modeName = "safest";
            highestSafetyScore = routeCardsList.get(0).score;
        }

        selectedRouteIndex = routeCardsList.isEmpty() ? 0 : routeCardsList.get(0).routeIndex;
        hasWarnedNonSafest = false;

        drawRoutesOnMap();
        updateSafetyPanel(0);
        routeComparisonAdapter.notifyDataSetChanged();
        bottomSheetBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    private void drawRoutesOnMap() {
        if (routesOverlay != null) map.getOverlays().remove(routesOverlay);
        routesOverlay = new FolderOverlay();
        
        // Ensure routes are below markers and other interactive elements (FIX B)
        map.getOverlays().remove(routesOverlay);
        int myLocIndex = map.getOverlays().indexOf(myLocationOverlay);
        if (myLocIndex > 0) {
            map.getOverlays().add(myLocIndex, routesOverlay);
        } else {
            map.getOverlays().add(routesOverlay);
        }

        // 1. Draw non-selected alternative routes first (FIX B: muted, thinner)
        if (!isNavigating) {
            for (int i = 0; i < fetchedRoutes.size(); i++) {
                if (i != selectedRouteIndex) {
                    List<GeoPoint> routePoints = fetchedRoutes.get(i);
                    Polyline line = new Polyline();
                    line.setPoints(routePoints);
                    line.getOutlinePaint().setColor(Color.parseColor("#8B92B8")); // muted_gray_blue
                    line.getOutlinePaint().setAlpha(100);
                    line.getOutlinePaint().setStrokeWidth(8f); 
                    line.getOutlinePaint().setStrokeCap(android.graphics.Paint.Cap.ROUND);
                    line.getOutlinePaint().setStrokeJoin(android.graphics.Paint.Join.ROUND);
                    routesOverlay.add(line);
                }
            }
        }

        // 2. Draw selected route on top (FIX B: dominant, multi-colored safety segments)
        if (selectedRouteIndex >= 0 && selectedRouteIndex < fetchedRoutes.size()) {
            List<GeoPoint> routePoints = fetchedRoutes.get(selectedRouteIndex);
            List<SafetyScorer.SegmentScoreOffline> segments = safetyScorer.calculateSegmentsOffline(routePoints, allSafePoints, liveReports);
            
            // Draw a base white casing line for better visibility
            Polyline casing = new Polyline();
            casing.setPoints(routePoints);
            casing.getOutlinePaint().setColor(Color.WHITE);
            casing.getOutlinePaint().setStrokeWidth(20f);
            casing.getOutlinePaint().setStrokeCap(android.graphics.Paint.Cap.ROUND);
            casing.getOutlinePaint().setStrokeJoin(android.graphics.Paint.Join.ROUND);
            routesOverlay.add(casing);

            // Draw dimmed base for traveled portion / underlying path
            Polyline traveledBase = new Polyline();
            traveledBase.setPoints(routePoints);
            traveledBase.getOutlinePaint().setColor(Color.parseColor("#B0BEC5")); // Dimmed gray
            traveledBase.getOutlinePaint().setStrokeWidth(14f);
            traveledBase.getOutlinePaint().setStrokeCap(android.graphics.Paint.Cap.ROUND);
            traveledBase.getOutlinePaint().setStrokeJoin(android.graphics.Paint.Join.ROUND);
            routesOverlay.add(traveledBase);

            int step = Math.max(1, routePoints.size() / 15);
            
            for (int j = 0; j < segments.size(); j++) {
                int startIdx = j * step;
                int endIdx = Math.min(startIdx + step, routePoints.size() - 1);
                if (startIdx >= routePoints.size() - 1) break;

                // Skip segments already passed (FIX A)
                if (isNavigating && endIdx <= furthestRouteIndexReached) continue;

                int drawStart = startIdx;
                if (isNavigating && startIdx < furthestRouteIndexReached) {
                    drawStart = furthestRouteIndexReached;
                }
                
                Polyline segmentLine = new Polyline();
                segmentLine.setPoints(routePoints.subList(drawStart, endIdx + 1));
                
                if (segmentLine.getPoints().size() < 2) continue;
                
                double score = segments.get(j).finalScore * 100;
                int color;
                if (score > 80) {
                    color = Color.parseColor("#1FA774"); // safe_emerald
                } else if (score >= 60) {
                    color = Color.parseColor("#F2B84B"); // warning_amber
                } else {
                    color = Color.parseColor("#E5484D"); // sos_red
                }
                
                segmentLine.getOutlinePaint().setColor(color);
                segmentLine.getOutlinePaint().setStrokeWidth(14f); 
                segmentLine.getOutlinePaint().setStrokeCap(android.graphics.Paint.Cap.ROUND);
                segmentLine.getOutlinePaint().setStrokeJoin(android.graphics.Paint.Join.ROUND);
                routesOverlay.add(segmentLine);
            }
        }

        map.invalidate();
    }

    private void updateSafetyPanel(int index) {
        if (routeCardsList.isEmpty() || index >= routeCardsList.size()) return;
        RouteComparisonCard card = routeCardsList.get(index);
        
        if (tvBottomSheetTitle != null) {
            String title = card.title;
            if (card.score == highestSafetyScore) title = "🛡️ Recommended: " + card.title;
            tvBottomSheetTitle.setText(title);
        }
        if (tvSafetyScore != null) tvSafetyScore.setText(card.score + "%");
        
        String risk = card.score > 80 ? "LOW RISK" : (card.score > 50 ? "MODERATE" : "HIGH RISK");
        if (tvRiskLevel != null) {
            tvRiskLevel.setText(risk);
            tvRiskLevel.setTextColor(card.score > 80 ? Color.parseColor("#00A896") : (card.score > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D")));
        }

        StringBuilder explanation = new StringBuilder();
        if (fetchedRoutes.size() > 1) {
            int fastestIndex = -1;
            double minDur = Double.MAX_VALUE;
            for (int i = 0; i < routeCardsList.size(); i++) {
                if (routeCardsList.get(i).duration < minDur) {
                    minDur = routeCardsList.get(i).duration;
                    fastestIndex = i;
                }
            }

            if (index == fastestIndex) {
                explanation.append("This is your fastest option. ");
            } else {
                double timeDiff = (card.duration - routeCardsList.get(fastestIndex).duration) / 60.0;
                int scoreDiff = card.score - routeCardsList.get(fastestIndex).score;
                explanation.append(String.format(Locale.US, "+%d mins, but %+d safety points. ", (int)Math.round(timeDiff), scoreDiff));
            }
        }

        if (card.reasons != null && !card.reasons.isEmpty()) {
            explanation.append("\n\nInsights:\n");
            for (String r : card.reasons) explanation.append(r).append("\n");
        } else {
            explanation.append("\nMinimal safety data available for this path.");
        }

        if (tvWhyRoute != null) tvWhyRoute.setText(explanation.toString().trim());
        adjustedETAMins = (int)(card.duration / 60) + 5;
    }

    private int navStartRetryCount = 0;

    private void startNavigation() {
        try {
            if (isNavigating) {
                finishTrip();
                return;
            }

            // Defensive Check (BUG 1): Ensure route data and overlays are loaded before starting
            if (fetchedRoutes == null || fetchedRoutes.isEmpty() || selectedRouteIndex < 0 
                    || selectedRouteIndex >= fetchedRoutes.size() 
                    || fetchedRoutes.get(selectedRouteIndex) == null 
                    || fetchedRoutes.get(selectedRouteIndex).isEmpty()) {
                
                Log.e("SafeRoute", "startNavigation invoked before OSRM route data finished loading. selectedRouteIndex=" + selectedRouteIndex);

                if (navStartRetryCount < 1) {
                    navStartRetryCount++;
                    if (getContext() != null) {
                        Toast.makeText(requireContext(), "Calculating safe route... please wait", Toast.LENGTH_SHORT).show();
                    }
                    findRoutes();
                } else {
                    navStartRetryCount = 0;
                    View anchorView = getView() != null ? getView() : (getActivity() != null ? getActivity().findViewById(android.R.id.content) : null);
                    if (anchorView != null) {
                        com.google.android.material.snackbar.Snackbar.make(anchorView, "Couldn't start navigation — please try again", com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                                .setAction("RETRY", v -> findRoutes())
                                .show();
                    }
                }
                return;
            }
            navStartRetryCount = 0;

            // 1. Permission checks immediately before use
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, Constants.REQ_CODE_NOTIFICATIONS);
                    return;
                }
            }

            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 100);
                return;
            }

            GeoPoint myLoc = (myLocationOverlay != null) ? myLocationOverlay.getMyLocation() : null;
            if (myLoc == null && fetchedRoutes != null && !fetchedRoutes.isEmpty() && !fetchedRoutes.get(selectedRouteIndex).isEmpty()) {
                myLoc = fetchedRoutes.get(selectedRouteIndex).get(0);
            }
            if (myLoc == null) {
                if (getContext() != null) {
                    Toast.makeText(getContext(), "Waiting for your location... Please acquire a GPS fix before starting navigation", Toast.LENGTH_LONG).show();
                }
                return;
            }

            Location location = new Location("provider");
            location.setLatitude(myLoc.getLatitude());
            location.setLongitude(myLoc.getLongitude());
            proceedToStartNavigation(location);

        } catch (Exception e) {
            Log.e("SafeRoute", "Start navigation failed", e);
            if (getContext() != null) {
                Toast.makeText(getContext(), "Start navigation failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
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

    private void proceedToStartNavigation(Location location) {
        if (!routeCardsList.isEmpty() && selectedRouteIndex < routeCardsList.size()) {
            RouteComparisonCard currentCard = routeCardsList.get(selectedRouteIndex);
            if (currentCard.score < highestSafetyScore && !hasWarnedNonSafest) {
                hasWarnedNonSafest = true;
                Toast.makeText(requireContext(), "This route has a lower safety score than the recommended route", Toast.LENGTH_SHORT).show();
            }
        }

        isNavigating = true;
        isAutoFollowEnabled = true;
        hasNotifiedOffRoute = false;
        hasNotifiedSafetyDrop = false;
        currentStepIndex = -1;
        furthestRouteIndexReached = 0;
        lastPoiFetchLocation = location;
        lastLocationUpdateTime = System.currentTimeMillis();
        gpsSignalHandler.post(gpsSignalRunnable);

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
        querySafeHavensProactively(location);

        // Start Connectivity Monitoring
        TripConnectivityMonitor.getInstance().startMonitoring(requireContext(), FirebaseAuth.getInstance().getUid(), "trip_" + System.currentTimeMillis());
        registerNetworkMonitor();

        if (location != null) {
            mapController.animateTo(new GeoPoint(location));
            animateZoom(19.0); // Tighter zoom for navigation (FIX C)
            autoFetchNearbyPois(new GeoPoint(location));
        }

        if (getView() != null) {
            getView().performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
        }

        stopLocationUpdates(); // Stop fragment's own updates to avoid duplicates
        updateCompanionBanner(true);
        btnQuickStartNav.setText("Finish Trip");
        btnQuickStartNav.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#E5484D")));
        
        // Hide alternative routes and lock focus
        drawRoutesOnMap(); 

        bottomSheetBehavior.setState(BottomSheetBehavior.STATE_HIDDEN);
        if (cardNavTop != null) cardNavTop.setVisibility(View.VISIBLE);
        if (cardNavBottom != null) cardNavBottom.setVisibility(View.VISIBLE);
        
        View searchCard = getView() != null ? getView().findViewById(R.id.searchCard) : null;
        if (searchCard != null) searchCard.setVisibility(View.GONE);

        updatePersistentNavBottomBar();
        
        String tripId = "trip_" + System.currentTimeMillis();
        String uid = FirebaseAuth.getInstance().getUid();

        LiveTripTracker.getInstance().startTrip(requireContext(), uid, tripId, location);

        Intent intent = new Intent(requireContext(), SOSService.class);
        intent.setAction(SOSService.ACTION_START_TIMER);
        intent.putExtra(SOSService.EXTRA_TIMER_DURATION, (long)adjustedETAMins * 60 * 1000);
        ContextCompat.startForegroundService(requireContext(), intent);

        if (uid != null) {
            Intent trackIntent = new Intent(requireContext(), SOSService.class);
            trackIntent.setAction(SOSService.ACTION_START_LIVE_TRACKING);
            trackIntent.putExtra(SOSService.EXTRA_TRIP_ID, tripId);
            trackIntent.putExtra(SOSService.EXTRA_UID, uid);
            ContextCompat.startForegroundService(requireContext(), trackIntent);
        }
        
        if (narrator != null) {
            narrator.speakForce("Navigation started. Following safest route.");
            if (fetchedRouteSteps != null && selectedRouteIndex < fetchedRouteSteps.size()) {
                List<RouteStep> steps = fetchedRouteSteps.get(selectedRouteIndex);
                if (!steps.isEmpty()) {
                    currentStepIndex = 0;
                    currentInstruction = steps.get(0).instruction;
                    updateManeuverIcon(steps.get(0).maneuverType);
                    new Handler(Looper.getMainLooper()).postDelayed(() -> {
                        if (isNavigating) narrator.speak(currentInstruction);
                    }, 2000);
                    if (tvNavInstruction != null) tvNavInstruction.setText(currentInstruction);
                }
            }
        }
    }

    private String getCompanionLink() {
        String link = LiveTripTracker.getInstance().getCompanionDeepLink();
        if (link == null) {
            String uid = FirebaseAuth.getInstance().getUid();
            String tripId = LiveTripTracker.getInstance().getCurrentTripId();
            link = "saferoute://companion/" + (uid != null ? uid : "user") + "/" + (tripId != null ? tripId : "trip");
        }
        return link;
    }

    private void shareLiveLocationIntent() {
        Context context = getContext();
        if (context == null) return;
        String link = getCompanionLink();

        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("text/plain");
        sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Track my trip live on SafeRoute");
        sendIntent.putExtra(Intent.EXTRA_TEXT, "Track my trip live: " + link);
        startActivity(Intent.createChooser(sendIntent, "Share Live Location"));
        Toast.makeText(context, "Opening share menu...", Toast.LENGTH_SHORT).show();
    }

    private void copyLiveLocationLink() {
        Context context = getContext();
        if (context == null) return;
        String link = getCompanionLink();

        android.content.ClipboardManager clipboard = (android.content.ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        android.content.ClipData clip = android.content.ClipData.newPlainText("Live Tracking Link", link);
        if (clipboard != null) clipboard.setPrimaryClip(clip);
        Toast.makeText(context, "Live tracking link copied to clipboard!", Toast.LENGTH_SHORT).show();
    }

    private String currentInstruction = "";

    private void updatePersistentNavBottomBar() {
        if (tvNavETA == null || tvNavDistance == null) return;
        if (fetchedRoutes == null || selectedRouteIndex >= fetchedRoutes.size()) return;

        List<GeoPoint> points = fetchedRoutes.get(selectedRouteIndex);
        double totalDist = routeDistances.get(selectedRouteIndex);
        double totalTime = routeDurations.get(selectedRouteIndex);

        double remainingRatio = 1.0 - ((double) furthestRouteIndexReached / points.size());
        double remDistKm = (totalDist * remainingRatio) / 1000.0;
        int remTimeMin = (int) ((totalTime * remainingRatio) / 60.0);

        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.MINUTE, remTimeMin);
        String etaTime = new java.text.SimpleDateFormat("hh:mm a", Locale.getDefault()).format(cal.getTime());

        if (isAdded()) requireActivity().runOnUiThread(() -> {
            tvNavETA.setText(etaTime + " ETA");
            tvNavDistance.setText(String.format(Locale.US, "%.1f km • %d min left", remDistKm, remTimeMin));
        });
    }

    private void finishTrip() {
        isNavigating = false;
        gpsSignalHandler.removeCallbacks(gpsSignalRunnable);
        LiveTripTracker.getInstance().endTrip();
        TripConnectivityMonitor.getInstance().stopMonitoring(requireContext());
        unregisterNetworkMonitor();
        updateCompanionBanner(false);
        btnQuickStartNav.setText("Start Navigation");
        
        // Cancel animator and restore myLocationOverlay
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
        btnQuickStartNav.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896")));
        
        if (cardNavTop != null) cardNavTop.setVisibility(View.GONE);
        if (cardNavBottom != null) cardNavBottom.setVisibility(View.GONE);
        if (chipSafeHavenAlert != null) chipSafeHavenAlert.setVisibility(View.GONE);
        if (getView() != null && getView().findViewById(R.id.searchCard) != null) {
            getView().findViewById(R.id.searchCard).setVisibility(View.VISIBLE);
        }

        if (poiOverlay != null) {
            map.getOverlays().remove(poiOverlay);
            poiOverlay = null;
        }
        if (routesOverlay != null) {
            map.getOverlays().remove(routesOverlay);
            routesOverlay = null;
        }
        if (searchMarker != null) {
            map.getOverlays().remove(searchMarker);
            searchMarker = null;
        }
        if (startMarker != null) {
            map.getOverlays().remove(startMarker);
            startMarker = null;
        }
        fetchedRoutes.clear();
        fetchedRouteSteps.clear();
        routeCardsList.clear();
        if (etSearch != null) {
            etSearch.setText("");
        }
        map.invalidate();
        
        Intent intent = new Intent(requireContext(), SOSService.class);
        intent.setAction(SOSService.ACTION_STOP_TIMER);
        requireActivity().startService(intent);
        
        Intent stopTrackIntent = new Intent(requireContext(), SOSService.class);
        stopTrackIntent.setAction(SOSService.ACTION_STOP_LIVE_TRACKING);
        requireActivity().startService(stopTrackIntent);
        
        lastPoiFetchLocation = null;
        startLocationUpdates(); // Resume normal fragment updates

        // Save trip to log
        saveTripToLog();

        // Show Arrival Summary
        Intent summaryIntent = new Intent(requireContext(), SafeArrivalSummaryActivity.class);
        summaryIntent.putExtra("DURATION", (int)(routeDurations.get(selectedRouteIndex)/60));
        summaryIntent.putExtra("SCORE", routeCardsList.get(selectedRouteIndex).score);
        summaryIntent.putExtra("DEST", routeCardsList.get(selectedRouteIndex).title);
        startActivity(summaryIntent);
    }

    private void updateCompanionBanner(boolean active) {
        if (active) {
            if (cardCompanionActive.getVisibility() != View.VISIBLE) {
                NotificationHelper.postNotification("tracking_active", "🛡️ Companion Mode active: Your trusted contacts can now track your journey.");
                cardCompanionActive.setVisibility(View.VISIBLE);
                cardCompanionActive.setAlpha(0f);
                cardCompanionActive.animate().alpha(1f).setDuration(200).start();
                
                ObjectAnimator pulse = ObjectAnimator.ofFloat(viewCompanionPulse, "alpha", 1.0f, 0.2f);
                pulse.setDuration(1000);
                pulse.setRepeatMode(ValueAnimator.REVERSE);
                pulse.setRepeatCount(ValueAnimator.INFINITE);
                pulse.start();
                
                loadCompanionAvatars();
            }
        } else {
            if (cardCompanionActive.getVisibility() == View.VISIBLE) {
                NotificationHelper.postNotification("tracking_stopped", "✅ Companion Mode stopped: Live tracking ended.");
                cardCompanionActive.animate().alpha(0f).setDuration(200).withEndAction(() -> {
                    cardCompanionActive.setVisibility(View.GONE);
                }).start();
            }
        }
    }

    private void loadCompanionAvatars() {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;
        
        new EmergencyContactRepository().getEmergencyContacts(uid, new EmergencyContactRepository.ContactsCallback() {
            @Override
            public void onSuccess(List<Contact> contacts) {
                if (!isAdded() || contacts == null || contacts.isEmpty()) return;
                
                LinearLayout layout = getView().findViewById(R.id.layoutCompanionAvatars);
                if (layout == null) return;
                layout.removeAllViews();
                
                int count = 0;
                for (Contact c : contacts) {
                    if (count >= 3) break;
                    com.google.android.material.imageview.ShapeableImageView iv = new com.google.android.material.imageview.ShapeableImageView(requireContext());
                    int size = (int)(24 * getResources().getDisplayMetrics().density);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
                    if (count > 0) lp.setMargins((int)(-8 * getResources().getDisplayMetrics().density), 0, 0, 0);
                    iv.setLayoutParams(lp);
                    iv.setPadding(2, 2, 2, 2);
                    iv.setStrokeColor(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896")));
                    iv.setStrokeWidth(2f);
                    iv.setShapeAppearanceModel(iv.getShapeAppearanceModel().toBuilder()
                            .setAllCornerSizes(size / 2f).build());

                    if (c.photoUri != null && !c.photoUri.isEmpty()) {
                        Glide.with(MapFragment.this).load(c.photoUri).circleCrop().into(iv);
                    } else {
                        iv.setImageResource(R.drawable.outline_account_child_24);
                    }
                    layout.addView(iv);
                    count++;
                }
            }
            @Override public void onFailure(Throwable t) {}
        });
    }

    private void recalculateRoute() {
        if (!isNavigating || searchMarker == null) return;
        
        Toast.makeText(requireContext(), "Recalculating safest route...", Toast.LENGTH_SHORT).show();
        if (narrator != null) narrator.speak("Recalculating safest route.");
        
        // Trigger findRoutes which uses current location
        findRoutes();
    }

    private void saveTripToLog() {
        if (routeCardsList.isEmpty()) return;
        RouteComparisonCard card = null;
        for (RouteComparisonCard c : routeCardsList) {
            if (c.routeIndex == selectedRouteIndex) {
                card = c;
                break;
            }
        }
        if (card == null) return;
        
        TripLog log = new TripLog(
                new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(new Date()),
                "My Location",
                card.title,
                (int)(card.duration / 60),
                false
        );
        log.safetyScore = card.score;
        log.distanceKm = card.distance / 1000.0;
        log.routeUsed = card.title;
        
        new Thread(() -> {
            try {
                if (getContext() != null) {
                    SafetyCacheDb.getInstance(requireContext()).tripLogDao().insert(log);
                    // Broadcast for real-time history update
                    requireContext().sendBroadcast(new Intent("com.example.saferoute.TRIP_LOG_UPDATED"));
                }
            } catch (Exception e) {
                Log.e("MapFragment", "Error saving trip log to Room DB", e);
            }
        }).start();
    }

    private void showSafePlacesDialog() {
        if (!isAdded() || getContext() == null) return;
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_safe_places_categories, null);
        if (dialogView == null) return;
        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(requireContext());
        dialog.setContentView(dialogView);

        View btnHospital = dialogView.findViewById(R.id.btnHospital);
        if (btnHospital != null) {
            btnHospital.setOnClickListener(v -> { fetchSafePlaces("hospital"); dialog.dismiss(); });
        }
        View btnPolice = dialogView.findViewById(R.id.btnPolice);
        if (btnPolice != null) {
            btnPolice.setOnClickListener(v -> { fetchSafePlaces("police"); dialog.dismiss(); });
        }
        View btnTourist = dialogView.findViewById(R.id.btnTourist);
        if (btnTourist != null) {
            btnTourist.setOnClickListener(v -> { fetchSafePlaces("tourist"); dialog.dismiss(); });
        }

        dialog.show();
    }

    private void fetchSafePlaces(String category) {
        if (activeFilters.contains(category)) {
            activeFilters.remove(category);
        } else {
            activeFilters.add(category);
        }
        refreshPois();
    }

    private void dropPoiMarker(GeoPoint point, String title, int iconRes, int color) {
        Marker m = new Marker(map); 
        m.setPosition(point); 
        m.setTitle(title);
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER); // Center anchor for small POI dots/icons
        
        // Custom Small Distinct POI Marker (FIX A)
        android.graphics.drawable.Drawable icon = ContextCompat.getDrawable(requireContext(), iconRes);
        if (icon != null) {
            icon = icon.mutate();
            icon.setTint(color);
            
            // Scaling down for POIs to avoid clutter
            int size = (int) (18 * getResources().getDisplayMetrics().density);
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(b);
            icon.setBounds(0, 0, size, size);
            icon.draw(c);
            
            m.setIcon(new android.graphics.drawable.BitmapDrawable(getResources(), b));
        }
        
        m.setOnMarkerClickListener((marker, mapView) -> {
            SafetyScorer.SafeHavenPoint matchedPoint = null;
            if (marker.getPosition() != null) {
                for (GeoPoint p : allSafePoints) {
                    if (p instanceof SafetyScorer.SafeHavenPoint && Math.abs(p.getLatitude() - marker.getPosition().getLatitude()) < 0.0001 && Math.abs(p.getLongitude() - marker.getPosition().getLongitude()) < 0.0001) {
                        matchedPoint = (SafetyScorer.SafeHavenPoint) p;
                        break;
                    }
                }
            }
            if (matchedPoint != null) {
                showPoiInfoBottomSheet(matchedPoint);
            } else {
                setDestination(marker.getPosition(), marker.getTitle());
            }
            return true;
        });

        poiOverlay.add(m);
    }

    private void showPoiInfoBottomSheet(SafetyScorer.SafeHavenPoint sh) {
        if (sh == null || !isAdded()) return;
        View view = getLayoutInflater().inflate(R.layout.dialog_poi_info, null);
        TextView tvTitle = view.findViewById(R.id.tvPoiTitle);
        TextView tvBadge = view.findViewById(R.id.tvPoiCategoryBadge);
        TextView tvAddress = view.findViewById(R.id.tvPoiAddress);
        TextView tvDistTime = view.findViewById(R.id.tvPoiDistanceTime);
        com.google.android.material.button.MaterialButton btnNavigate = view.findViewById(R.id.btnPoiNavigate);
        ImageButton btnClose = view.findViewById(R.id.btnPoiClose);

        if (tvTitle != null) tvTitle.setText(sh.getName() != null ? sh.getName() : "Safe Place");

        String badgeText = "SAFE HAVEN";
        String badgeColor = "#00A896";
        String type = sh.getType();
        if ("police".equals(type)) { badgeText = "POLICE STATION"; badgeColor = "#3F51B5"; }
        else if ("hospital".equals(type) || "clinic".equals(type)) { badgeText = "HOSPITAL"; badgeColor = "#E5484D"; }
        else if ("tourist".equals(type) || "landmark".equals(type)) { badgeText = "TOURIST ATTRACTION"; badgeColor = "#FFD700"; }
        else if ("hotel".equals(type)) { badgeText = "HOTEL / LODGE"; badgeColor = "#9C27B0"; }
        else if ("shop".equals(type) || "pharmacy".equals(type)) { badgeText = "24/7 CONVENIENCE / PHARMACY"; badgeColor = "#00A896"; }

        if (tvBadge != null) {
            tvBadge.setText(badgeText);
            tvBadge.setTextColor(Color.parseColor(badgeColor));
            if (tvBadge.getBackground() != null) {
                tvBadge.getBackground().setTint(Color.parseColor("#26" + badgeColor.substring(1)));
            }
        }

        if (tvAddress != null) {
            tvAddress.setText("Nearby Verified Safe Haven");
        }

        if (tvDistTime != null) {
            GeoPoint myLoc = (myLocationOverlay != null && myLocationOverlay.getMyLocation() != null) ?
                    myLocationOverlay.getMyLocation() : null;
            if (myLoc != null) {
                float[] res = new float[1];
                Location.distanceBetween(myLoc.getLatitude(), myLoc.getLongitude(), sh.getLatitude(), sh.getLongitude(), res);
                double distKm = res[0] / 1000.0;
                int walkMins = (int) Math.max(1, (res[0] / 1.35) / 60.0);
                int driveMins = (int) Math.max(1, (res[0] / 8.33) / 60.0);
                tvDistTime.setText(String.format(Locale.US, "%.1f km away • %d min walk • %d min drive", distKm, walkMins, driveMins));
            } else {
                tvDistTime.setText("Nearby Safe Location");
            }
        }

        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(requireContext());
        dialog.setContentView(view);

        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dialog.dismiss());
        }

        if (btnNavigate != null) {
            btnNavigate.setOnClickListener(v -> {
                dialog.dismiss();
                setDestination(sh, sh.getName() != null ? sh.getName() : "Safe Haven");
            });
        }

        dialog.show();
    }

    private void querySafeHavensProactively(Location location) {
        if (location == null) return;
        GeoPoint myLoc = new GeoPoint(location);
        
        safeHavenProvider.queryNearbySafeHavens(myLoc, 3000, new SafeHavenProvider.SafeHavenCallback() {
            @Override
            public void onSuccess(List<SafetyScorer.SafeHavenPoint> points) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    for (SafetyScorer.SafeHavenPoint p : points) {
                        if (!allSafePoints.contains(p)) {
                            allSafePoints.add(p);
                        }
                        
                        String type = p.getType();
                        int icon = R.drawable.outline_add_location_24;
                        int color = Color.parseColor("#00A896");
                        if ("police".equals(type)) {
                            icon = R.drawable.baseline_security_24;
                            color = Color.parseColor("#3F51B5");
                        } else if ("hospital".equals(type)) {
                            color = Color.parseColor("#E5484D");
                        } else if ("hotel".equals(type)) {
                            color = Color.parseColor("#9C27B0");
                        }
                        
                        dropPoiMarker(p, p.getName(), icon, color);
                    }
                    map.invalidate();
                });
            }

            @Override
            public void onFailure(Throwable t) {
                Log.e("SafeRoute", "Proactive safe haven fetch failed: ", t);
            }
        });
    }

    private void setupLocationCallback() {
        locationCallback = new LocationCallback() {
            @Override public void onLocationResult(@NonNull LocationResult locationResult) {
                Location loc = locationResult.getLastLocation(); if (loc == null) return;
                updateUIWithLocation(loc);
                if (isNavigating) {
                    LiveTripTracker.getInstance().onLocationUpdated(loc);
                }
            }
        };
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

    private void checkVoiceGuidance(GeoPoint currentLoc) {
        if (fetchedRouteSteps == null || selectedRouteIndex >= fetchedRouteSteps.size()) return;
        
        List<RouteStep> steps = fetchedRouteSteps.get(selectedRouteIndex);
        if (steps == null || steps.isEmpty()) return;

        int nextIndex = currentStepIndex + 1;
        if (nextIndex < steps.size()) {
            RouteStep nextStep = steps.get(nextIndex);
            if (nextStep.location != null) {
                double dist = currentLoc.distanceToAsDouble(nextStep.location);
                String action = narrator.getConciseAction(nextStep.instruction);
                
                // 1. Advance warning at 200m
                if (dist > 150 && dist < 250 && !spoken200mAlert) {
                    spoken200mAlert = true;
                    narrator.speakForce(action + " in 200 meters");
                }
                
                // 2. Final action at 40m
                if (dist < 40 && !spoken40mAlert) {
                    spoken40mAlert = true;
                    currentStepIndex = nextIndex;
                    currentInstruction = nextStep.instruction;
                    narrator.speakForce(action);
                    if (tvNavInstruction != null) tvNavInstruction.setText(action);
                    updateManeuverIcon(nextStep.maneuverType);
                    
                    // Reset flags for the next step
                    spoken200mAlert = false;
                    spoken40mAlert = false;
                }
            }
        }
    }

    private void updateManeuverIcon(String maneuver) {
        if (ivNavManeuver == null || maneuver == null) return;
        int iconRes = R.drawable.baseline_security_24; // fallback
        String m = maneuver.toLowerCase();
        if (m.contains("left")) iconRes = android.R.drawable.ic_menu_revert;
        else if (m.contains("right")) iconRes = android.R.drawable.ic_menu_directions;
        else if (m.contains("straight") || m.contains("depart") || m.contains("arrive")) iconRes = android.R.drawable.ic_menu_directions;
        ivNavManeuver.setImageResource(iconRes);
    }

    private long deviationStartTimeMs = 0;
    private boolean hasTriggeredDeviationAlert = false;
    public static int falseAlarmCountInTrip = 0;

    private double getEffectiveDeviationThreshold() {
        return falseAlarmCountInTrip >= 2 ? 300.0 : 150.0;
    }

    private void checkNavigationProgress(Location location) {
        if (fetchedRoutes.isEmpty() || selectedRouteIndex >= fetchedRoutes.size()) return;

        // Arrival Detection
        List<GeoPoint> activePolyline = fetchedRoutes.get(selectedRouteIndex);
        GeoPoint destination = activePolyline.get(activePolyline.size() - 1);
        double distToDest = new GeoPoint(location).distanceToAsDouble(destination);
        if (distToDest < 30) { // 30m arrival radius
            if (narrator != null) narrator.speakForce("You have arrived at your destination. Safe arrival recorded.");
            Toast.makeText(requireContext(), "Destination Reached!", Toast.LENGTH_LONG).show();
            finishTrip();
            return;
        }

        // OPTION A — Route deviation check (~150m default, 300m after 2 false alarms)
        double minDistance = Double.MAX_VALUE;
        float[] distResults = new float[1];
        
        for (GeoPoint point : activePolyline) {
            Location.distanceBetween(location.getLatitude(), location.getLongitude(), point.getLatitude(), point.getLongitude(), distResults);
            if (distResults[0] < minDistance) {
                minDistance = distResults[0];
            }
        }

        double threshold = getEffectiveDeviationThreshold();
        long now = System.currentTimeMillis();
        if (minDistance > threshold) {
            if (deviationStartTimeMs == 0) {
                deviationStartTimeMs = now;
            } else if (now - deviationStartTimeMs >= 30000 && !hasTriggeredDeviationAlert) {
                // Debounced risk trigger! (FIX B)
                hasTriggeredDeviationAlert = true;
                if (tvOffRouteBanner != null) tvOffRouteBanner.setVisibility(View.VISIBLE);
                if (narrator != null) narrator.speak("You have left the route, recalculating");

                if (!hasNotifiedOffRoute) {
                    hasNotifiedOffRoute = true;
                    NotificationHelper.postNotification("safety_alert", "⚠️ Route deviation detected: You are more than 150m away from the safe path.");
                }
            }
        } else {
            // Returned to route: reset deviation timer and debounce state
            deviationStartTimeMs = 0;
            hasTriggeredDeviationAlert = false;
            hasNotifiedOffRoute = false;
            if (tvOffRouteBanner != null) tvOffRouteBanner.setVisibility(View.GONE);
        }

        SafetyScorer.RouteMetadata meta = new SafetyScorer.RouteMetadata(activePolyline, routeDistances.get(selectedRouteIndex), routeDurations.get(selectedRouteIndex));
        SafetyScorer.SafetyScoreResult result = safetyScorer.calculateScore(meta, new ArrayList<>(), liveReports);
        
        if (result.score < lastSafetyScore - 10) {
             cardSafetyAlert.setVisibility(View.VISIBLE);
             String msg = String.format(Locale.US, "Safety alert: Score dropped from %d%% to %d%%. riskier conditions ahead.", lastSafetyScore, result.score);
             tvAlertDetails.setText(msg);
             if (narrator != null) narrator.speakForce(msg);

             if (!hasNotifiedSafetyDrop && result.score < 50) {
                 hasNotifiedSafetyDrop = true;
                 NotificationHelper.postNotification("safety_alert", "🚨 Risk level increased: Current area has a low safety score (" + result.score + "%).");
             }
        } else if (result.score > 60) {
            hasNotifiedSafetyDrop = false;
        }
        lastSafetyScore = result.score;
    }

    @Override public void onResume() { 
        super.onResume(); 
        if (map != null) map.onResume(); 
        if (!isNavigating) startLocationUpdates(); 
        handleIncomingIntents(); 
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requireActivity().registerReceiver(locationReceiver, new android.content.IntentFilter("com.example.saferoute.LOCATION_UPDATE"), Context.RECEIVER_NOT_EXPORTED);
        } else {
            requireActivity().registerReceiver(locationReceiver, new android.content.IntentFilter("com.example.saferoute.LOCATION_UPDATE"));
        }
    }
    @Override public void onPause() { 
        super.onPause(); 
        if (map != null) map.onPause(); 
        stopLocationUpdates(); 
        unregisterNetworkMonitor();
        try {
            requireActivity().unregisterReceiver(locationReceiver);
        } catch (Exception ignored) {}
    }
    private TopHeaderBinder.HeaderRegistration headerRegistration;

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (headerRegistration != null) {
            TopHeaderBinder.unbind(headerRegistration);
            headerRegistration = null;
        }
    }

    @Override public void onDestroy() { 
        if (narrator != null) narrator.shutdown(); 
        if (map != null) map.onDetach();
        super.onDestroy(); 
    }

    private boolean isFirstPoisLoad = true;

    private void getUserLocation() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
                if (location != null) {
                    GeoPoint gp = new GeoPoint(location);
                    if (mapController != null) {
                        mapController.animateTo(gp);
                        animateZoom(15.5); // (FIX C)
                    }
                    
                    // Pin the current location clearly
                    if (startMarker != null) map.getOverlays().remove(startMarker);
                    startMarker = new Marker(map);
                    startMarker.setPosition(gp);
                    startMarker.setTitle("Your Current Location");
                    startMarker.setIcon(ContextCompat.getDrawable(requireContext(), R.drawable.ic_logo_shield_pin));
                    if (startMarker.getIcon() != null) startMarker.getIcon().setTint(Color.parseColor("#00A896"));
                    map.getOverlays().add(startMarker);
                    map.invalidate();

                    if (isFirstPoisLoad) {
                        isFirstPoisLoad = false;
                        autoFetchNearbyPois(gp);
                        if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE); // Hide loader after initial location/POIs (FIX D)
                    }
                } else {
                    // Request a fresh location if last location is unavailable
                    fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                            .addOnSuccessListener(freshLocation -> {
                                if (freshLocation != null) {
                                    GeoPoint gp = new GeoPoint(freshLocation);
                                    if (mapController != null) {
                                        mapController.animateTo(gp);
                                        animateZoom(15.5); // (FIX C)
                                    }
                                    
                                    if (startMarker != null) map.getOverlays().remove(startMarker);
                                    startMarker = new Marker(map);
                                    startMarker.setPosition(gp);
                                    startMarker.setTitle("Your Current Location");
                                    startMarker.setIcon(ContextCompat.getDrawable(requireContext(), R.drawable.ic_logo_shield_pin));
                                    if (startMarker.getIcon() != null) startMarker.getIcon().setTint(Color.parseColor("#00A896"));
                                    map.getOverlays().add(startMarker);
                                    map.invalidate();

                                    if (isFirstPoisLoad) {
                                        isFirstPoisLoad = false;
                                        autoFetchNearbyPois(gp);
                                        if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE); // Hide loader after fresh location (FIX D)
                                    }
                                } else {
                                    if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE); // Hide loader even if failed (FIX D)
                                }
                            });
                }
            });
        }
    }

    private void checkNearbySafeHavensNav(Location loc) {
        if (chipSafeHavenAlert == null || allSafePoints.isEmpty()) return;
        
        GeoPoint closest = null;
        float minDist = Float.MAX_VALUE;
        String name = "Safe Haven";
        for (GeoPoint sh : allSafePoints) {
            float[] res = new float[1];
            Location.distanceBetween(loc.getLatitude(), loc.getLongitude(), sh.getLatitude(), sh.getLongitude(), res);
            if (res[0] < minDist) {
                minDist = res[0];
                closest = sh;
                if (sh instanceof SafetyScorer.SafeHavenPoint) {
                    name = ((SafetyScorer.SafeHavenPoint) sh).getName();
                }
            }
        }

        if (closest != null && minDist < 300.0f) {
            final String finalName = name;
            final int dist = (int) minDist;
            final GeoPoint point = closest;
            
            if (isAdded()) requireActivity().runOnUiThread(() -> {
                if (tvSafeHavenName != null) tvSafeHavenName.setText(finalName + " (" + dist + "m)");
                chipSafeHavenAlert.setVisibility(View.VISIBLE);
                chipSafeHavenAlert.setOnClickListener(v -> chipSafeHavenAlert.setVisibility(View.GONE));
                
                // Proactively drop marker for this safe haven if not already present
                if (poiOverlay != null) {
                    boolean exists = false;
                    for (org.osmdroid.views.overlay.Overlay item : poiOverlay.getItems()) {
                        if (item instanceof Marker && ((Marker)item).getPosition().equals(point)) {
                            exists = true;
                            break;
                        }
                    }
                    if (!exists) {
                         int iconRes = R.drawable.baseline_security_24;
                         String colorStr = "#00A896";
                         if (point instanceof SafetyScorer.SafeHavenPoint) {
                             String type = ((SafetyScorer.SafeHavenPoint) point).getType();
                             if ("police".equals(type)) colorStr = "#3F51B5";
                             else if ("hospital".equals(type)) colorStr = "#E5484D";
                         }
                         dropPoiMarker(point, finalName, iconRes, Color.parseColor(colorStr));
                    }
                }
            });

            // Announce voice guidance and post notification exactly once per safe haven
            if (!announcedSafeHavens.contains(finalName)) {
                announcedSafeHavens.add(finalName);
                if (narrator != null) {
                    narrator.speakForce("Proximity alert: " + finalName + " safe haven is " + dist + " meters away");
                }
                NotificationHelper.postNotification("safe_haven_nearby", "Nearby Safe Haven: " + finalName + " is " + dist + "m away.");
            }
        } else {
            if (isAdded()) requireActivity().runOnUiThread(() -> chipSafeHavenAlert.setVisibility(View.GONE));
        }
    }

    private void autoFetchNearbyPois(GeoPoint center) {
        refreshPoisAtLocation(center);
    }

    private void startLocationUpdates() {
        if (isNavigating) return;
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        fusedLocationClient.requestLocationUpdates(LocationRequest.create().setPriority(Priority.PRIORITY_HIGH_ACCURACY).setInterval(5000), locationCallback, Looper.getMainLooper());
    }

    private void stopLocationUpdates() { if (fusedLocationClient != null && locationCallback != null) fusedLocationClient.removeLocationUpdates(locationCallback); }

    private android.net.ConnectivityManager.NetworkCallback networkCallback;

    private void registerNetworkMonitor() {
        if (networkCallback != null) return; // Already registered

        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) requireContext().getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;

        networkCallback = new android.net.ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull android.net.Network network) {
                if (isAdded()) requireActivity().runOnUiThread(() -> {
                    if (cardOfflineMode != null && cardOfflineMode.getVisibility() == View.VISIBLE) {
                        if (narrator != null) narrator.speak("Connection restored. Online features active.");
                        cardOfflineMode.setVisibility(View.GONE);
                    }
                });
            }

            @Override
            public void onLost(@NonNull android.net.Network network) {
                if (isAdded()) requireActivity().runOnUiThread(() -> {
                    if (cardOfflineMode != null && cardOfflineMode.getVisibility() != View.VISIBLE) {
                        if (narrator != null) narrator.speak("Connection lost. Entering offline navigation mode.");
                        cardOfflineMode.setVisibility(View.VISIBLE);
                    }
                });
            }
        };

        cm.registerNetworkCallback(new android.net.NetworkRequest.Builder()
                .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build(), networkCallback);
    }

    private void unregisterNetworkMonitor() {
        if (networkCallback != null) {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) requireContext().getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) cm.unregisterNetworkCallback(networkCallback);
            networkCallback = null;
        }
        if (cardOfflineMode != null) cardOfflineMode.setVisibility(View.GONE);
    }

    @Override public void onInit(int status) { if (status == TextToSpeech.SUCCESS) narrator.onInit(status); }

    private void fetchLiveReports() {
        FirebaseFirestore.getInstance().collection("communityReports").addSnapshotListener((v, e) -> {
            if (v != null) { liveReports.clear(); for (QueryDocumentSnapshot d : v) liveReports.add(d.toObject(CommunityReport.class)); }
        });
    }

    class SuggestionAdapter extends RecyclerView.Adapter<SuggestionAdapter.ViewHolder> {
        private List<GeocodedResult> list = new ArrayList<>();
        void setList(List<GeocodedResult> l) { this.list = l; notifyDataSetChanged(); }
        @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) { return new ViewHolder(LayoutInflater.from(p.getContext()).inflate(android.R.layout.simple_list_item_1, p, false)); }
        @Override public void onBindViewHolder(@NonNull ViewHolder h, int pos) {
            GeocodedResult res = list.get(pos); h.text.setText(res.displayName); h.text.setTextColor(Color.WHITE);
            h.itemView.setOnClickListener(v -> { setDestination(new GeoPoint(res.lat, res.lon), res.displayName); cardSuggestions.setVisibility(View.GONE); });
        }
        @Override public int getItemCount() { return list.size(); }
        class ViewHolder extends RecyclerView.ViewHolder { TextView text; ViewHolder(View v) { super(v); text = v.findViewById(android.R.id.text1); } }
    }

    class RouteComparisonAdapter extends RecyclerView.Adapter<RouteComparisonAdapter.ViewHolder> {
        private List<RouteComparisonCard> list;
        RouteComparisonAdapter(List<RouteComparisonCard> l) { this.list = l; }
        @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) { return new ViewHolder(LayoutInflater.from(p.getContext()).inflate(R.layout.item_route_card, p, false)); }
        @Override public void onBindViewHolder(@NonNull ViewHolder h, int pos) {
            RouteComparisonCard card = list.get(pos);
            
            TextView tvTitle = h.itemView.findViewById(R.id.tvRouteTitle);
            TextView tvScore = h.itemView.findViewById(R.id.tvRouteScore);
            TextView tvInfo = h.itemView.findViewById(R.id.tvRouteInfo);
            TextView tvRisk = h.itemView.findViewById(R.id.tvRouteRisk);
            TextView tvWhy = h.itemView.findViewById(R.id.tvRouteWhy);
            View cardView = h.itemView.findViewById(R.id.cardViewRoute);

            com.google.android.material.progressindicator.LinearProgressIndicator pbLighting = h.itemView.findViewById(R.id.pbLighting);
            com.google.android.material.progressindicator.LinearProgressIndicator pbCrowd = h.itemView.findViewById(R.id.pbCrowd);
            com.google.android.material.progressindicator.LinearProgressIndicator pbCrime = h.itemView.findViewById(R.id.pbCrime);

            if (tvTitle != null) tvTitle.setText(card.title);
            if (tvScore != null) tvScore.setText(card.score + "%");
            if (tvInfo != null) tvInfo.setText(String.format(Locale.US, "%d min • %.1f km", (int)(card.duration/60), card.distance/1000));
            
            String riskStr = card.score > 80 ? "LOW RISK" : (card.score > 50 ? "MODERATE" : "HIGH RISK");
            if (tvRisk != null) {
                tvRisk.setText(riskStr);
                tvRisk.setBackgroundTintList(android.content.res.ColorStateList.valueOf(card.score > 80 ? Color.parseColor("#00A896") : (card.score > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D"))));
            }

            // Recalculate breakdown for visualization per constraints (cannot edit model)
            SafetyScorer.RouteMetadata meta = new SafetyScorer.RouteMetadata(fetchedRoutes.get(card.routeIndex), card.distance, card.duration);
            SafetyScorer.SafetyScoreResult res = safetyScorer.calculateScore(meta, allSafePoints, liveReports);

            if (pbLighting != null) {
                int score = (int)(res.lighting * 100);
                pbLighting.setProgress(score);
                pbLighting.setIndicatorColor(getScoreColor(score));
            }
            if (pbCrowd != null) {
                int score = (int)(res.crowd * 100);
                pbCrowd.setProgress(score);
                pbCrowd.setIndicatorColor(getScoreColor(score));
            }
            if (pbCrime != null) {
                int score = (int)(Math.max(0, 1.0 - res.crime) * 100);
                pbCrime.setProgress(score);
                pbCrime.setIndicatorColor(getScoreColor(score));
            }

            if (tvWhy != null && card.reasons != null && !card.reasons.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (String r : card.reasons) sb.append(r).append("\n");
                tvWhy.setText(sb.toString().trim());
            }

            if (cardView instanceof com.google.android.material.card.MaterialCardView) {
                ((com.google.android.material.card.MaterialCardView) cardView).setStrokeColor(selectedRouteIndex == card.routeIndex ? Color.parseColor("#00A896") : Color.TRANSPARENT);
            }
            
            h.itemView.setOnClickListener(v -> {
                selectedRouteIndex = card.routeIndex;
                if (card.score < highestSafetyScore && !hasWarnedNonSafest) {
                    hasWarnedNonSafest = true;
                    Toast.makeText(requireContext(), "This route has a lower safety score than the recommended route", Toast.LENGTH_SHORT).show();
                }
                drawRoutesOnMap();
                updateSafetyPanel(pos);
                notifyDataSetChanged();
            });
        }
        @Override public int getItemCount() { return list.size(); }
        private int getScoreColor(int s) { return s > 80 ? Color.parseColor("#2E7D32") : (s >= 60 ? Color.parseColor("#F9A825") : Color.parseColor("#C62828")); }
        class ViewHolder extends RecyclerView.ViewHolder { ViewHolder(View v) { super(v); } }
    }
}
