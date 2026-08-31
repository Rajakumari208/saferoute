package com.example.saferoute;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import androidx.recyclerview.widget.ItemTouchHelper;
import com.google.android.material.snackbar.Snackbar;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.GeoPoint;
import com.google.firebase.firestore.Query;

import java.util.Calendar;
import java.util.Locale;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CommunityActivity extends AppCompatActivity {

    private RecyclerView rvReports;
    private TextView tvEmptyState;
    private org.osmdroid.views.MapView mapView;
    private ReportAdapter adapter;
    private final List<CommunityReport> reportsList = new ArrayList<>();
    private final List<CommunityReport> allReportsList = new ArrayList<>();
    private final Map<String, Long> userTrustMap = new HashMap<>();

    private FirebaseFirestore db;
    private FirebaseAuth mAuth;
    private FusedLocationProviderClient fusedLocationClient;
    private CommunityRepository communityRepository;

    private Location userLocation;
    private double filterRadiusKm = 5.0;
    private boolean showOlderThan48h = false;
    private String filterType = "All";

    private ImageView activePhotoPreview;
    private Uri selectedImageUri;
    private String currentSortMode = "latest";

    // Notifications components
    private RecyclerView rvNotifications;
    private TextView tvEmptyNotifications;
    private NotificationAdapter notificationAdapter;
    private final List<AppNotification> notificationList = new ArrayList<>();
    private TopHeaderBinder.HeaderRegistration headerListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_community);

        db = FirebaseFirestore.getInstance();
        mAuth = FirebaseAuth.getInstance();
        communityRepository = new CommunityRepository(new DefaultCommunityProvider(this));
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        rvReports = findViewById(R.id.rvReports);
        tvEmptyState = findViewById(R.id.tvEmptyState);
        mapView = findViewById(R.id.communityMapHeader);
        if (mapView != null) {
            mapView.setMultiTouchControls(true);
            mapView.setFlingEnabled(true);
            mapView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            mapView.getController().setZoom(14.0);
            mapView.setTileSource(new org.osmdroid.tileprovider.tilesource.XYTileSource("MapTilerMinimal", 0, 20, 256, ".png?key=" + Constants.MAPTILER_API_KEY,
                    new String[]{"https://api.maptiler.com/maps/dataviz-dark/256/"}));
        }

        androidx.swiperefreshlayout.widget.SwipeRefreshLayout swipeRefresh = findViewById(R.id.swipeRefreshLayout);
        if (swipeRefresh != null) {
            swipeRefresh.setColorSchemeColors(Color.parseColor("#00A896"));
            swipeRefresh.setOnRefreshListener(() -> fetchReports());
        }

        rvReports.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ReportAdapter(reportsList);
        rvReports.setAdapter(adapter);
        rvReports.addItemDecoration(new StickyHeaderDecoration());
        setupSwipeActions();

        findViewById(R.id.fabAddReport).setOnClickListener(v -> showAddReportDialog());

        setupBottomNav();
        setupFilters();
        getUserLocation();
        fetchReports();

        // Bind top header
        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerListener = TopHeaderBinder.bind(this, topHeader, "Community Feed", false);
            View bell = topHeader.findViewById(R.id.notificationBellContainer);
            if (bell != null) bell.setVisibility(View.GONE);
            View greeting = topHeader.findViewById(R.id.headerTextContainer);
            if (greeting != null) greeting.setVisibility(View.GONE);
        }

        // Initialize TabLayout for Activity Tab
        com.google.android.material.tabs.TabLayout tabLayout = findViewById(R.id.tabLayoutActivity);
        if (tabLayout != null) {
            tabLayout.removeAllTabs();
            tabLayout.addTab(tabLayout.newTab().setText("🌐 All Reports"));
            tabLayout.addTab(tabLayout.newTab().setText("👥 My Circle"));
            tabLayout.addTab(tabLayout.newTab().setText("🔔 Notifications"));
        }

        rvNotifications = findViewById(R.id.rvNotifications);
        tvEmptyNotifications = findViewById(R.id.tvEmptyNotifications);
        rvNotifications.setLayoutManager(new LinearLayoutManager(this));
        notificationAdapter = new NotificationAdapter(notificationList);
        rvNotifications.setAdapter(notificationAdapter);

        if (tabLayout != null) {
            tabLayout.addOnTabSelectedListener(new com.google.android.material.tabs.TabLayout.OnTabSelectedListener() {
                @Override
                public void onTabSelected(com.google.android.material.tabs.TabLayout.Tab tab) {
                    int pos = tab.getPosition();
                    boolean isFeed = pos == 0 || pos == 1;
                    if (findViewById(R.id.layoutFilters) != null) findViewById(R.id.layoutFilters).setVisibility(isFeed ? View.VISIBLE : View.GONE);
                    if (findViewById(R.id.swipeRefreshLayout) != null) findViewById(R.id.swipeRefreshLayout).setVisibility(isFeed ? View.VISIBLE : View.GONE);
                    if (findViewById(R.id.fabAddReport) != null) findViewById(R.id.fabAddReport).setVisibility(isFeed ? View.VISIBLE : View.GONE);
                    if (rvNotifications != null) rvNotifications.setVisibility(pos == 2 ? View.VISIBLE : View.GONE);
                    if (tvEmptyNotifications != null) tvEmptyNotifications.setVisibility(View.GONE);

                    if (pos == 0) {
                        fetchReports();
                    } else if (pos == 1) {
                        fetchCircleReports();
                    } else {
                        loadNotifications();
                    }
                }
                @Override public void onTabUnselected(com.google.android.material.tabs.TabLayout.Tab tab) {}
                @Override public void onTabReselected(com.google.android.material.tabs.TabLayout.Tab tab) {}
            });
        }

        // Set up persistent SOS button hold listener
        View fabSOS = findViewById(R.id.fabSOS);
        SOSHelper.setupSOSButton(this, fabSOS);

        AccessibilityStyleHelper.apply(this);
    }

    private void fetchReports() {
        if (mAuth.getCurrentUser() == null) {
            if (tvEmptyState != null) {
                tvEmptyState.setVisibility(View.VISIBLE);
                tvEmptyState.setText("Access Denied: Please log in.");
            }
            return;
        }

        communityRepository.fetchReports(new CommunityProvider.QueryCallback() {
            @Override public void onSuccess(List<CommunityReport> reports, boolean isStale) {
                if (isStale) {
                    Toast.makeText(CommunityActivity.this, "Showing offline data", Toast.LENGTH_LONG).show();
                }
                allReportsList.clear();
                allReportsList.addAll(reports);
                applyFilters();
                updateMapMarkers();
            }
            @Override public void onFailure(Throwable t) {
                allReportsList.clear();
                applyFilters();
                if (tvEmptyState != null) {
                    tvEmptyState.setVisibility(View.VISIBLE);
                    tvEmptyState.setText("Access Blocked: " + t.getMessage());
                }
            }
        });
    }

    private void fetchCircleReports() {
        if (mAuth.getCurrentUser() == null) {
            if (tvEmptyState != null) {
                tvEmptyState.setVisibility(View.VISIBLE);
                tvEmptyState.setText("Please log in to view My Circle feed.");
            }
            return;
        }

        communityRepository.fetchCircleReports(new CommunityProvider.QueryCallback() {
            @Override
            public void onSuccess(List<CommunityReport> reports, boolean isStale) {
                allReportsList.clear();
                allReportsList.addAll(reports);
                applyFilters();
                updateMapMarkers();

                if (reports.isEmpty() && tvEmptyState != null) {
                    tvEmptyState.setVisibility(View.VISIBLE);
                    tvEmptyState.setText("No posts from your circle yet. Tap here to connect with contacts on SafeRoute!");
                    tvEmptyState.setOnClickListener(v -> startActivity(new Intent(CommunityActivity.this, CircleConnectionsActivity.class)));
                }
            }

            @Override
            public void onFailure(Throwable t) {
                allReportsList.clear();
                applyFilters();
                if (tvEmptyState != null) {
                    tvEmptyState.setVisibility(View.VISIBLE);
                    tvEmptyState.setText("Error loading circle feed: " + t.getMessage());
                }
            }
        });
    }

    private void updateMapMarkers() {
        if (mapView == null || allReportsList.isEmpty()) return;
        mapView.getOverlays().clear();
        for (CommunityReport r : allReportsList) {
            if (r.getLocation() == null) continue;
            org.osmdroid.views.overlay.Marker m = new org.osmdroid.views.overlay.Marker(mapView);
            m.setPosition(new org.osmdroid.util.GeoPoint(r.getLocation().getLatitude(), r.getLocation().getLongitude()));
            m.setTitle(r.getType().toUpperCase());
            m.setSnippet(r.getDescription());
            mapView.getOverlays().add(m);
        }
        if (!allReportsList.isEmpty()) {
            CommunityReport last = allReportsList.get(0);
            mapView.getController().animateTo(new org.osmdroid.util.GeoPoint(last.getLocation().getLatitude(), last.getLocation().getLongitude()));
        }
        mapView.invalidate();
    }

    private void getUserLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
                if (location != null) {
                    userLocation = location;
                    applyFilters();
                }
            });
        }
    }

    private void setupFilters() {
        RecyclerView rvCategories = findViewById(R.id.rvSafetyCategories);
        Spinner spinnerRadius = findViewById(R.id.spinnerRadius);
        SwitchMaterial switchOlder = findViewById(R.id.switchOlder);

        if (rvCategories != null) {
            rvCategories.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
            List<String> categories = java.util.Arrays.asList("All", "Incidents", "Hazards", "Safe Passages");
            rvCategories.setAdapter(new SafetyCategoriesAdapter(categories, category -> {
                filterType = category;
                applyFilters();
            }));
        }

        String[] radiusOptions = {"1 km", "5 km", "10 km", "No limit"};
        spinnerRadius.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, radiusOptions));
        spinnerRadius.setSelection(1);
        spinnerRadius.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (pos == 0) filterRadiusKm = 1.0;
                else if (pos == 1) filterRadiusKm = 5.0;
                else if (pos == 2) filterRadiusKm = 10.0;
                else filterRadiusKm = Double.MAX_VALUE;
                applyFilters();
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });

        switchOlder.setOnCheckedChangeListener((b, isChecked) -> {
            showOlderThan48h = isChecked;
            applyFilters();
        });
    }

    private void applyFilters() {
        reportsList.clear();
        long limit = System.currentTimeMillis() - (48 * 60 * 60 * 1000L);
        for (CommunityReport report : allReportsList) {
            if (!"All".equals(filterType)) {
                if ("Incidents".equals(filterType) && !"incident".equals(report.getType())) continue;
                if ("Hazards".equals(filterType) && !"hazard".equals(report.getType())) continue;
                if ("Safe Passages".equals(filterType) && !"safe_passage".equals(report.getType())) continue;
            }
            if (!showOlderThan48h && report.getCreatedAt().toDate().getTime() < limit) continue;
            if (userLocation != null && report.getLocation() != null) {
                float[] results = new float[1];
                Location.distanceBetween(userLocation.getLatitude(), userLocation.getLongitude(), report.getLocation().getLatitude(), report.getLocation().getLongitude(), results);
                if (results[0] / 1000.0 > filterRadiusKm) continue;
            }
            reportsList.add(report);
        }
        adapter.setReports(reportsList);
        
        View emptyLayout = findViewById(R.id.layoutEmptyState);
        if (emptyLayout != null) {
            emptyLayout.setVisibility(View.GONE);
        }
    }

    private void setupBottomNav() {
        BottomNavigationView bottomNav = findViewById(R.id.bottomNav);
        if (bottomNav != null) {
            bottomNav.setSelectedItemId(R.id.nav_community);
            bottomNav.setOnItemSelectedListener(item -> {
                int id = item.getItemId();
                if (id == R.id.nav_home) {
                    startActivity(new Intent(this, HomeActivity.class));
                    finish();
                    return true;
                } else if (id == R.id.nav_explore) {
                    startActivity(new Intent(this, MapActivity.class));
                    finish();
                    return true;
                } else if (id == R.id.nav_community) {
                    return true;
                } else if (id == R.id.nav_profile) {
                    startActivity(new Intent(this, ProfileActivity.class));
                    finish();
                    return true;
                }
                return false;
            });
        }
    }

    private void showAddReportDialog() {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_submit_report, null);
        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        dialog.setContentView(dialogView);
        Button btnSubmit = dialogView.findViewById(R.id.btnSubmit);
        EditText etDesc = dialogView.findViewById(R.id.etDescription);
        
        btnSubmit.setOnClickListener(v -> {
            String desc = etDesc.getText().toString().trim();
            if (desc.isEmpty() || desc.length() < 5) {
                etDesc.setError("Report description must be at least 5 characters");
                return;
            }
            if (desc.length() > 500) {
                etDesc.setError("Description cannot exceed 500 characters");
                return;
            }

            btnSubmit.setEnabled(false);
            fusedLocationClient.getLastLocation().addOnSuccessListener(loc -> {
                if (loc == null) {
                    btnSubmit.setEnabled(true);
                    Toast.makeText(CommunityActivity.this, "Unable to obtain location fix for report", Toast.LENGTH_SHORT).show();
                    return;
                }
                CommunityReport report = new CommunityReport(db.collection("communityReports").document().getId(), mAuth.getUid(), new GeoPoint(loc.getLatitude(), loc.getLongitude()), "incident", desc, Timestamp.now());
                communityRepository.submitReport(report, new CommunityProvider.ActionCallback() {
                    @Override public void onSuccess() {
                        Toast.makeText(CommunityActivity.this, "Safety report submitted successfully", Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                        fetchReports();
                    }
                    @Override public void onFailure(Throwable t) {
                        btnSubmit.setEnabled(true);
                        Toast.makeText(CommunityActivity.this, "Error submitting report: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
            }).addOnFailureListener(e -> {
                btnSubmit.setEnabled(true);
                Toast.makeText(CommunityActivity.this, "Location error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            });
        });
        dialog.show();
    }

    private void setupSwipeActions() { /* ... */ }

    class ReportAdapter extends RecyclerView.Adapter<ReportAdapter.ViewHolder> {
        private List<CommunityReport> list;
        ReportAdapter(List<CommunityReport> list) { this.list = list; }
        void setReports(List<CommunityReport> list) { this.list = list; notifyDataSetChanged(); }
        @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) { return new ViewHolder(LayoutInflater.from(p.getContext()).inflate(R.layout.item_community_report, p, false)); }
        @Override public void onBindViewHolder(@NonNull ViewHolder h, int pos) {
            CommunityReport r = list.get(pos);
            h.tvDesc.setText(r.getDescription());
            h.tvTitle.setText(r.getType().toUpperCase());
            h.tvTime.setText(TimeAgo.format(r.getCreatedAt().toDate().getTime()));

            int severityColor = Color.parseColor("#00A896"); // safe
            if ("incident".equals(r.getType())) severityColor = Color.parseColor("#E5484D");
            else if ("hazard".equals(r.getType())) severityColor = Color.parseColor("#F2B84B");

            if (h.viewBorder != null) h.viewBorder.setBackgroundColor(severityColor);
            if (h.tvReportTag != null) {
                h.tvReportTag.setText(r.getType().toUpperCase());
                h.tvReportTag.setTextColor(severityColor);
            }
        }
        @Override public int getItemCount() { return list.size(); }
        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvTitle, tvDesc, tvTime, tvReportTag;
            View viewBorder;
            ViewHolder(View v) { 
                super(v); 
                tvTitle = v.findViewById(R.id.tvReportTitle); 
                tvDesc = v.findViewById(R.id.tvDescription); 
                tvTime = v.findViewById(R.id.tvTime);
                tvReportTag = v.findViewById(R.id.tvReportTag);
                viewBorder = v.findViewById(R.id.viewBorder);
            }
        }
    }

    private void loadNotifications() {
        String uid = mAuth.getUid();
        if (uid == null) return;
        db.collection("Users").document(uid).collection("Notifications").orderBy("timestamp", Query.Direction.DESCENDING).get().addOnSuccessListener(snaps -> {
            notificationList.clear();
            for (DocumentSnapshot doc : snaps) {
                AppNotification n = doc.toObject(AppNotification.class);
                if (n != null) { n.id = doc.getId(); notificationList.add(n); }
            }
            notificationAdapter.notifyDataSetChanged();
            tvEmptyNotifications.setVisibility(View.GONE);
        });
    }

    private void markNotificationsAsRead() { /* ... */ }

    public static class AppNotification { public String id, type, message; public com.google.firebase.Timestamp timestamp; public boolean read; }

    private class NotificationAdapter extends RecyclerView.Adapter<NotificationAdapter.ViewHolder> {
        private List<AppNotification> list;
        NotificationAdapter(List<AppNotification> list) { this.list = list; }
        @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) { return new ViewHolder(LayoutInflater.from(p.getContext()).inflate(R.layout.item_notification, p, false)); }
        @Override public void onBindViewHolder(@NonNull ViewHolder h, int pos) {
            AppNotification n = list.get(pos);
            h.tvMessage.setText(n.message);
            h.tvTitle.setText(n.type != null ? n.type.toUpperCase() : "NOTIFICATION");
        }
        @Override public int getItemCount() { return list.size(); }
        class ViewHolder extends RecyclerView.ViewHolder { TextView tvTitle, tvMessage; ViewHolder(View v) { super(v); tvTitle = v.findViewById(R.id.tvNotificationTitle); tvMessage = v.findViewById(R.id.tvNotificationMessage); } }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mapView != null) mapView.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mapView != null) mapView.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TopHeaderBinder.unbind(headerListener);
    }

    private class StickyHeaderDecoration extends RecyclerView.ItemDecoration {
    }
}
