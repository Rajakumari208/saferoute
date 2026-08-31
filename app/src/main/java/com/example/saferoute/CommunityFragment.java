package com.example.saferoute;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Location;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.tabs.TabLayout;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class CommunityFragment extends Fragment {

    private RecyclerView rvReports, rvNotifications;
    private TextView tvEmptyState, tvEmptyNotifications, tvAudioStatus;
    private SwipeRefreshLayout swipeRefresh;
    private ReportAdapter reportAdapter;
    private NotificationAdapter notificationAdapter;
    private final List<CommunityReport> reportsList = new ArrayList<>();
    private final List<CommunityReport> allReportsList = new ArrayList<>();
    private final List<AppNotification> notificationList = new ArrayList<>();
    
    private FirebaseFirestore db;
    private FirebaseAuth mAuth;
    private FusedLocationProviderClient fusedLocationClient;
    private CommunityRepository communityRepository;

    private Location userLocation;
    private double filterRadiusKm = 5.0;
    private boolean showOlderThan48h = false;
    private String filterType = "All";

    private Uri selectedImageUri;
    private ImageView ivPhotoPreview;
    private Object lastActiveDialog;

    private final androidx.activity.result.ActivityResultLauncher<String> pickImageLauncher =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.GetContent(),
                    uri -> {
                        if (uri != null) {
                            selectedImageUri = uri;
                            if (ivPhotoPreview != null) {
                                ivPhotoPreview.setImageURI(uri);
                                ivPhotoPreview.setVisibility(View.VISIBLE);
                            }
                        }
                    });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_community, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        db = FirebaseFirestore.getInstance();
        mAuth = FirebaseAuth.getInstance();
        communityRepository = new CommunityRepository(new DefaultCommunityProvider(requireContext()));
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity());

        rvReports = view.findViewById(R.id.rvReports);
        tvEmptyState = view.findViewById(R.id.tvEmptyState);
        rvNotifications = view.findViewById(R.id.rvNotifications);
        tvEmptyNotifications = view.findViewById(R.id.tvEmptyNotifications);
        
        swipeRefresh = view.findViewById(R.id.swipeRefreshLayout);
        if (swipeRefresh != null) {
            swipeRefresh.setColorSchemeColors(Color.parseColor("#00A896"));
            swipeRefresh.setOnRefreshListener(this::fetchReports);
        }

        rvReports.setLayoutManager(new LinearLayoutManager(requireContext()));
        reportAdapter = new ReportAdapter();
        rvReports.setAdapter(reportAdapter);

        rvNotifications.setLayoutManager(new LinearLayoutManager(requireContext()));
        notificationAdapter = new NotificationAdapter();
        rvNotifications.setAdapter(notificationAdapter);

        EdgeToEdgeHelper.applyBottomInset(rvReports);
        EdgeToEdgeHelper.applyBottomInset(rvNotifications);

        view.findViewById(R.id.fabAddReport).setOnClickListener(v -> showAddReportDialog());

        View fabSOS = view.findViewById(R.id.fabSOS);
        SOSHelper.setupSOSButton(requireActivity(), fabSOS);

        setupTabLayout(view);
        setupFilters(view);
        getUserLocation();
        fetchReports();
        loadNotifications();

        View topHeader = view.findViewById(R.id.topHeaderLayout);
        if (topHeader != null) headerRegistration = TopHeaderBinder.bind(requireActivity(), topHeader, "Community Feed", false);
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

    private int currentTabPosition = 0;

    private void setupTabLayout(View view) {
        TabLayout tabLayout = view.findViewById(R.id.tabLayoutActivity);
        if (tabLayout != null) {
            tabLayout.removeAllTabs();
            tabLayout.addTab(tabLayout.newTab().setText("🌐 All Reports"));
            tabLayout.addTab(tabLayout.newTab().setText("👥 My Circle"));
            tabLayout.addTab(tabLayout.newTab().setText("🔔 Notifications"));
            tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
                @Override public void onTabSelected(TabLayout.Tab tab) {
                    currentTabPosition = tab.getPosition();
                    boolean isFeed = currentTabPosition == 0 || currentTabPosition == 1;
                    View filters = view.findViewById(R.id.layoutFilters);
                    if (filters != null) filters.setVisibility(isFeed ? View.VISIBLE : View.GONE);
                    if (swipeRefresh != null) swipeRefresh.setVisibility(isFeed ? View.VISIBLE : View.GONE);
                    View fab = view.findViewById(R.id.fabAddReport);
                    if (fab != null) fab.setVisibility(isFeed ? View.VISIBLE : View.GONE);
                    if (rvNotifications != null) rvNotifications.setVisibility(currentTabPosition == 2 ? View.VISIBLE : View.GONE);

                    if (currentTabPosition == 0) {
                        fetchReports();
                    } else if (currentTabPosition == 1) {
                        fetchCircleReports();
                    } else {
                        loadNotifications();
                    }
                }
                @Override public void onTabUnselected(TabLayout.Tab tab) {}
                @Override public void onTabReselected(TabLayout.Tab tab) {}
            });
        }
    }

    private void setupFilters(View view) {
        RecyclerView rvCategories = view.findViewById(R.id.rvSafetyCategories);
        Spinner spinnerRadius = view.findViewById(R.id.spinnerRadius);
        SwitchMaterial switchOlder = view.findViewById(R.id.switchOlder);

        if (rvCategories != null) {
            rvCategories.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
            List<String> categories = java.util.Arrays.asList("All", "Incidents", "Hazards", "Safe Passages");
            rvCategories.setAdapter(new SafetyCategoriesAdapter(categories, category -> {
                filterType = category;
                applyFilters();
            }));
        }

        if (spinnerRadius != null) {
            String[] radiusOptions = {"1 km", "5 km", "10 km", "No limit"};
            spinnerRadius.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item, radiusOptions));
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
        }

        if (switchOlder != null) {
            switchOlder.setOnCheckedChangeListener((b, isChecked) -> {
                showOlderThan48h = isChecked;
                applyFilters();
            });
        }
    }

    private void getUserLocation() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
                if (location != null) {
                    userLocation = location;
                    applyFilters();
                }
            });
        }
    }

    private void applyFilters() {
        reportsList.clear();
        long limit = System.currentTimeMillis() - (48 * 60 * 60 * 1000L);
        for (CommunityReport r : allReportsList) {
            if (r == null) continue;
            if (!"All".equals(filterType)) {
                if ("Incidents".equals(filterType) && !"incident".equals(r.getType())) continue;
                if ("Hazards".equals(filterType) && !"hazard".equals(r.getType())) continue;
                if ("Safe Passages".equals(filterType) && !"safe_passage".equals(r.getType())) continue;
            }
            if (!showOlderThan48h && r.getCreatedAt() != null && r.getCreatedAt().toDate().getTime() < limit) continue;
            if (currentTabPosition == 0 && userLocation != null && r.getLocation() != null) { // Radius filter only applies to All feed
                float[] res = new float[1];
                Location.distanceBetween(userLocation.getLatitude(), userLocation.getLongitude(), r.getLocation().getLatitude(), r.getLocation().getLongitude(), res);
                if (res[0] / 1000.0 > filterRadiusKm) continue;
            }
            reportsList.add(r);
        }
        if (reportAdapter != null) {
            reportAdapter.setReports(reportsList);
        }
        if (tvEmptyState != null) {
            View emptyLayout = getView() != null ? getView().findViewById(R.id.layoutEmptyState) : null;
            boolean isEmpty = reportsList.isEmpty();
            if (emptyLayout != null) {
                emptyLayout.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
            } else {
                tvEmptyState.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
            }
            if (isEmpty && currentTabPosition == 1) {
                tvEmptyState.setText("No posts from your circle yet. Tap here to connect with contacts on SafeRoute!");
                View.OnClickListener connectListener = v -> startActivity(new Intent(requireContext(), CircleConnectionsActivity.class));
                tvEmptyState.setOnClickListener(connectListener);
                if (emptyLayout != null) emptyLayout.setOnClickListener(connectListener);
            } else if (isEmpty && currentTabPosition == 0) {
                tvEmptyState.setText("No safety reports nearby.");
                tvEmptyState.setOnClickListener(null);
                if (emptyLayout != null) emptyLayout.setOnClickListener(null);
            }
        }
    }

    private void fetchReports() {
        if (mAuth.getCurrentUser() == null) {
            if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
            if (tvEmptyState != null) {
                tvEmptyState.setVisibility(View.VISIBLE);
                tvEmptyState.setText("Please log in to view the community feed.");
            }
            return;
        }

        if (swipeRefresh != null) swipeRefresh.setRefreshing(true);
        communityRepository.fetchReports(new CommunityProvider.QueryCallback() {
            @Override
            public void onSuccess(List<CommunityReport> reports, boolean isStale) {
                if (!isAdded()) return;
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                
                if (isStale) {
                    Toast.makeText(requireContext(), "Showing offline data", Toast.LENGTH_LONG).show();
                }
                
                allReportsList.clear();
                allReportsList.addAll(reports);
                applyFilters();
            }

            @Override
            public void onFailure(Throwable t) {
                if (!isAdded()) return;
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                
                allReportsList.clear();
                applyFilters();
                
                if (tvEmptyState != null) {
                    tvEmptyState.setVisibility(View.VISIBLE);
                    tvEmptyState.setText("Error loading feed: " + t.getMessage());
                }
            }
        });
    }

    private void fetchCircleReports() {
        if (mAuth.getCurrentUser() == null) {
            if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
            if (tvEmptyState != null) {
                tvEmptyState.setVisibility(View.VISIBLE);
                tvEmptyState.setText("Please log in to view My Circle feed.");
            }
            return;
        }

        if (swipeRefresh != null) swipeRefresh.setRefreshing(true);
        communityRepository.fetchCircleReports(new CommunityProvider.QueryCallback() {
            @Override
            public void onSuccess(List<CommunityReport> reports, boolean isStale) {
                if (!isAdded()) return;
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);

                allReportsList.clear();
                allReportsList.addAll(reports);
                applyFilters();
            }

            @Override
            public void onFailure(Throwable t) {
                if (!isAdded()) return;
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);

                allReportsList.clear();
                applyFilters();

                if (tvEmptyState != null) {
                    tvEmptyState.setVisibility(View.VISIBLE);
                    tvEmptyState.setText("Error loading circle feed: " + t.getMessage());
                }
            }
        });
    }

    private void loadNotifications() {
        String uid = mAuth.getUid();
        if (uid == null) return;
        db.collection("Users").document(uid).collection("Notifications")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .get()
                .addOnSuccessListener(snapshots -> {
                    notificationList.clear();
                    for (DocumentSnapshot doc : snapshots) {
                        AppNotification n = doc.toObject(AppNotification.class);
                        if (n != null) { n.id = doc.getId(); notificationList.add(n); }
                    }
                    notificationAdapter.notifyDataSetChanged();
                    if (tvEmptyNotifications != null) {
                        tvEmptyNotifications.setVisibility(View.GONE);
                    }
                });
    }

    private void showAddReportDialog() {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_submit_report, null);
        com.google.android.material.bottomsheet.BottomSheetDialog dialog =
                new com.google.android.material.bottomsheet.BottomSheetDialog(requireContext());
        dialog.setContentView(dialogView);
        lastActiveDialog = dialog;

        MaterialButtonToggleGroup toggleType = dialogView.findViewById(R.id.toggleReportType);
        EditText etDesc = dialogView.findViewById(R.id.etDescription);
        Button btnAttachPhoto = dialogView.findViewById(R.id.btnAttachPhoto);
        Button btnAttachAudio = dialogView.findViewById(R.id.btnAttachAudio);
        ivPhotoPreview = dialogView.findViewById(R.id.ivPhotoPreview);
        tvAudioStatus = dialogView.findViewById(R.id.tvAudioStatus);
        Button btnSubmit = dialogView.findViewById(R.id.btnSubmit);

        selectedImageUri = null;
        btnAttachPhoto.setOnClickListener(v -> pickImageLauncher.launch("image/*"));
        
        btnAttachAudio.setOnClickListener(v -> {
            Intent intent = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Describe the safety issue...");
            try {
                startActivityForResult(intent, 1001);
            } catch (Exception e) {
                Toast.makeText(requireContext(), "Voice input not supported on this device", Toast.LENGTH_SHORT).show();
            }
        });

        btnSubmit.setOnClickListener(v -> {
            String desc = etDesc.getText().toString().trim();
            if (desc.isEmpty()) { etDesc.setError("Description required"); return; }

            int checkedId = toggleType != null ? toggleType.getCheckedButtonId() : -1;
            String type = "incident";
            if (checkedId == R.id.btnHazard) type = "hazard";
            else if (checkedId == R.id.btnSafe) type = "safe_passage";

            final String finalType = type;
            if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(requireContext(), "Location permission required", Toast.LENGTH_SHORT).show();
                return;
            }

            btnSubmit.setEnabled(false);
            btnSubmit.setText("Submitting...");

            fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
                if (location == null) {
                    btnSubmit.setEnabled(true);
                    btnSubmit.setText("Submit Report");
                    if (getContext() != null) {
                        Toast.makeText(getContext(), "Location unavailable... Please enable GPS to post a report", Toast.LENGTH_LONG).show();
                    }
                    return;
                }
                Location loc = location;

                CommunityReport report = new CommunityReport(
                        db.collection("communityReports").document().getId(),
                        mAuth.getUid(),
                        new com.google.firebase.firestore.GeoPoint(loc.getLatitude(), loc.getLongitude()),
                        finalType, desc, Timestamp.now()
                );

                communityRepository.submitReport(report, new CommunityProvider.ActionCallback() {
                    @Override public void onSuccess() {
                        if (isAdded()) {
                            Toast.makeText(requireContext(), "Report submitted!", Toast.LENGTH_SHORT).show();
                            dialog.dismiss();
                            fetchReports();
                        }
                    }
                    @Override public void onFailure(Throwable t) {
                        if (isAdded()) {
                            Toast.makeText(requireContext(), "Failed: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                            btnSubmit.setEnabled(true); btnSubmit.setText("Submit Report");
                        }
                    }
                });
            }).addOnFailureListener(e -> {
                if (isAdded()) {
                    Toast.makeText(requireContext(), "Location error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    btnSubmit.setEnabled(true); btnSubmit.setText("Submit Report");
                }
            });
        });

        dialog.show();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 1001 && resultCode == android.app.Activity.RESULT_OK && data != null) {
            ArrayList<String> matches = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
            if (matches != null && !matches.isEmpty() && lastActiveDialog instanceof com.google.android.material.bottomsheet.BottomSheetDialog) {
                com.google.android.material.bottomsheet.BottomSheetDialog dialog = (com.google.android.material.bottomsheet.BottomSheetDialog) lastActiveDialog;
                EditText etDesc = dialog.findViewById(R.id.etDescription);
                if (etDesc != null) {
                    String existing = etDesc.getText().toString().trim();
                    String spoken = matches.get(0);
                    if (existing.isEmpty()) etDesc.setText(spoken);
                    else etDesc.setText(existing + " " + spoken);
                    
                    if (tvAudioStatus != null) {
                        tvAudioStatus.setText("🎤 Voice text added");
                        tvAudioStatus.setVisibility(View.VISIBLE);
                    }
                }
            }
        }
    }

    public static class AppNotification {
        public String id, type, message;
        public Timestamp timestamp;
        public boolean read;
    }

    class ReportAdapter extends RecyclerView.Adapter<ReportAdapter.ViewHolder> {
        private List<CommunityReport> list = new ArrayList<>();
        void setReports(List<CommunityReport> l) { this.list = l; notifyDataSetChanged(); }
        @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return new ViewHolder(LayoutInflater.from(p.getContext()).inflate(R.layout.item_community_report, p, false));
        }
        @Override public void onBindViewHolder(@NonNull ViewHolder h, int pos) {
            CommunityReport r = list.get(pos);
            h.tvDesc.setText(r.getDescription());
            h.tvTitle.setText(r.getType().toUpperCase());
            
            EdgeToEdgeHelper.applyPressAnimation(h.itemView);
            
            // Modern styling: Severity indicators
            int severityColor = Color.parseColor("#00A896"); // safe
            if ("incident".equals(r.getType())) severityColor = Color.parseColor("#E5484D");
            else if ("hazard".equals(r.getType())) severityColor = Color.parseColor("#F2B84B");
            
            h.viewBorder.setBackgroundColor(severityColor);
            h.tvReportTag.setText(r.getType().toUpperCase());
            h.tvReportTag.setTextColor(severityColor);

            if (userLocation != null && r.getLocation() != null) {
                float[] res = new float[1];
                Location.distanceBetween(userLocation.getLatitude(), userLocation.getLongitude(), r.getLocation().getLatitude(), r.getLocation().getLongitude(), res);
                h.tvTime.setText(String.format(Locale.US, "%.1f km away · %s", res[0]/1000, TimeAgo.format(r.getCreatedAt().toDate().getTime())));
            } else {
                h.tvTime.setText(TimeAgo.format(r.getCreatedAt().toDate().getTime()));
            }

            // Confirmation count text
            int count = r.getConfirmedCount();
            if (h.tvConfirmations != null) {
                h.tvConfirmations.setText(count > 0 ? "Confirmed by " + count + (count == 1 ? " user" : " users") : "No confirmations yet");
            }

            String currentUid = mAuth.getUid();
            String authorUid = r.getUid();
            boolean isOwnReport = currentUid != null && currentUid.equals(authorUid);
            boolean alreadyConfirmed = r.getConfirmedByUids() != null && currentUid != null && r.getConfirmedByUids().contains(currentUid);

            if (h.btnConfirm != null) {
                if (isOwnReport) {
                    h.btnConfirm.setText("Your Report");
                    h.btnConfirm.setEnabled(false);
                    h.btnConfirm.setAlpha(0.5f);
                } else if (alreadyConfirmed) {
                    h.btnConfirm.setText("Confirmed ✓");
                    h.btnConfirm.setEnabled(false);
                    h.btnConfirm.setAlpha(0.6f);
                } else {
                    h.btnConfirm.setText("Confirm");
                    h.btnConfirm.setEnabled(true);
                    h.btnConfirm.setAlpha(1.0f);
                    h.btnConfirm.setOnClickListener(v -> {
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        h.btnConfirm.setEnabled(false);
                        h.btnConfirm.setText("Confirming...");
                        communityRepository.confirmReport(r.getReportId(), currentUid, new CommunityProvider.ActionCallback() {
                            @Override
                            public void onSuccess() {
                                if (!isAdded()) return;
                                r.setConfirmedCount(r.getConfirmedCount() + 1);
                                if (r.getConfirmedByUids() == null) r.setConfirmedByUids(new ArrayList<>());
                                if (currentUid != null) r.getConfirmedByUids().add(currentUid);
                                notifyItemChanged(pos);
                                Toast.makeText(requireContext(), "Safety report confirmed!", Toast.LENGTH_SHORT).show();
                            }

                            @Override
                            public void onFailure(Throwable t) {
                                if (!isAdded()) return;
                                h.btnConfirm.setEnabled(true);
                                h.btnConfirm.setText("Confirm");
                                Toast.makeText(requireContext(), t.getMessage(), Toast.LENGTH_SHORT).show();
                            }
                        });
                    });
                }
            }

            if (h.btnViewOnMap != null) {
                h.btnViewOnMap.setOnClickListener(v -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    if (requireActivity() instanceof MainActivity) {
                        MainActivity m = (MainActivity) requireActivity();
                        if (r.getLocation() != null) {
                            m.getIntent().putExtra("DEST_LAT", r.getLocation().getLatitude());
                            m.getIntent().putExtra("DEST_LNG", r.getLocation().getLongitude());
                            m.getIntent().putExtra("DEST_NAME", r.getType().toUpperCase() + ": " + r.getDescription());
                        }
                        View bottomNav = m.findViewById(R.id.bottomNav);
                        if (bottomNav instanceof com.google.android.material.bottomnavigation.BottomNavigationView) {
                            ((com.google.android.material.bottomnavigation.BottomNavigationView) bottomNav).setSelectedItemId(R.id.nav_explore);
                        }
                    }
                });
            }

            h.itemView.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                if (requireActivity() instanceof MainActivity) {
                    MainActivity m = (MainActivity) requireActivity();
                    if (r.getLocation() != null) {
                        m.getIntent().putExtra("DEST_LAT", r.getLocation().getLatitude());
                        m.getIntent().putExtra("DEST_LNG", r.getLocation().getLongitude());
                        m.getIntent().putExtra("DEST_NAME", r.getType().toUpperCase());
                    }
                    View bottomNav = m.findViewById(R.id.bottomNav);
                    if (bottomNav instanceof com.google.android.material.bottomnavigation.BottomNavigationView) {
                        ((com.google.android.material.bottomnavigation.BottomNavigationView) bottomNav).setSelectedItemId(R.id.nav_explore);
                    }
                }
            });
        }
        @Override public int getItemCount() { return list.size(); }
        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvTitle, tvDesc, tvTime, tvReportTag, tvConfirmations;
            View viewBorder;
            com.google.android.material.button.MaterialButton btnConfirm, btnViewOnMap;
            ViewHolder(View v) { 
                super(v); 
                tvTitle = v.findViewById(R.id.tvReportTitle); 
                tvDesc = v.findViewById(R.id.tvDescription); 
                tvTime = v.findViewById(R.id.tvTime);
                tvReportTag = v.findViewById(R.id.tvReportTag);
                viewBorder = v.findViewById(R.id.viewBorder);
                tvConfirmations = v.findViewById(R.id.tvConfirmations);
                btnConfirm = v.findViewById(R.id.btnConfirm);
                btnViewOnMap = v.findViewById(R.id.btnViewOnMap);
            }
        }
    }

    class NotificationAdapter extends RecyclerView.Adapter<NotificationAdapter.ViewHolder> {
        @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            return new ViewHolder(LayoutInflater.from(p.getContext()).inflate(R.layout.item_notification, p, false));
        }
        @Override public void onBindViewHolder(@NonNull ViewHolder h, int pos) {
            AppNotification n = notificationList.get(pos);
            h.tvMessage.setText(n.message);
            h.tvTitle.setText(n.type != null ? n.type.toUpperCase() : "NOTIFICATION");
        }
        @Override public int getItemCount() { return notificationList.size(); }
        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvTitle, tvMessage;
            ViewHolder(View v) { super(v); tvTitle = v.findViewById(R.id.tvNotificationTitle); tvMessage = v.findViewById(R.id.tvNotificationMessage); }
        }
    }
}
