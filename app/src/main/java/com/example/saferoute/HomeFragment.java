package com.example.saferoute;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;
import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class HomeFragment extends Fragment implements TextToSpeech.OnInitListener {

    private TextView tvHomeSafetyScore, tvHomeRiskLevel, tvDestinationDetails, tvCurrentLocationDetails;
    private CardView cvSafetyCard, cvDest;
    private LinearLayout containerNearbyPlaces;
    private FloatingActionButton fabVoiceCommand;
    private RecyclerView rvHomeCommunityAlerts, rvQuickContacts;
    private HomeCommunityReportsAdapter communityReportsAdapter;
    private QuickContactsAdapter quickContactsAdapter;

    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback homeLocationCallback;
    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private TextToSpeech tts;
    private TopHeaderBinder.HeaderRegistration headerListener;

    private Location lastAreaScoreLocation = null;
    private long lastAreaScoreTime = 0;
    private static final long AREA_SCORE_MIN_TIME_MS = 120000;
    private static final float AREA_SCORE_MIN_DISTANCE_M = 150;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity());
        tts = new TextToSpeech(requireContext(), this);

        bindUI(view);
        setupListeners(view);
        setupRecyclerViews();
        loadUserData();
        loadQuickContacts();
        loadHomeCommunityAlerts();
    }

    private void bindUI(View view) {
        tvHomeSafetyScore = view.findViewById(R.id.tvHomeSafetyScore);
        tvHomeRiskLevel = view.findViewById(R.id.tvHomeRiskLevel);
        tvDestinationDetails = view.findViewById(R.id.tvDestinationDetails);
        tvCurrentLocationDetails = view.findViewById(R.id.tvCurrentLocationDetails);
        cvSafetyCard = view.findViewById(R.id.cvSafetyCard);
        cvDest = view.findViewById(R.id.cvDest);
        containerNearbyPlaces = view.findViewById(R.id.containerNearbyPlaces);
        fabVoiceCommand = view.findViewById(R.id.fabVoiceCommand);
        if (fabVoiceCommand != null) {
            fabVoiceCommand.setVisibility(View.VISIBLE);
            fabVoiceCommand.setElevation(24f);
            fabVoiceCommand.setTranslationZ(24f);
            fabVoiceCommand.bringToFront();
        }
        rvHomeCommunityAlerts = view.findViewById(R.id.rvHomeCommunityAlerts);
        rvQuickContacts = view.findViewById(R.id.rvQuickContacts);

        EdgeToEdgeHelper.applyBottomInset(view.findViewById(R.id.homeScrollContent));

        View topHeader = view.findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerListener = TopHeaderBinder.bind(requireActivity(), topHeader, "SafeRoute", true);
        }
    }

    private void setupListeners(View view) {
        EdgeToEdgeHelper.applyPressAnimation(cvDest);
        EdgeToEdgeHelper.applyPressAnimation(cvSafetyCard);
        EdgeToEdgeHelper.applyPressAnimation(fabVoiceCommand);

        cvDest.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
            Intent intent = new Intent(requireContext(), MapActivity.class);
            intent.putExtra("OPEN_MODE", "SEARCH");
            intent.putExtra("autoStartSearch", true);
            startActivity(intent);
        });
        cvSafetyCard.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            launchSafetyScoreActivity();
        });
        View cardViewCurrent = view.findViewById(R.id.cardViewCurrent);
        View cvNearBy = view.findViewById(R.id.cvNearBy);
        View cvContact = view.findViewById(R.id.cvContact);
        View cvJoinCompanion = view.findViewById(R.id.cvJoinCompanion);
        View cvWarning = view.findViewById(R.id.cvWarning);
        TextView tvViewAllTrips = view.findViewById(R.id.tvViewAllTrips);
        TextView tvHomeViewBreakdown = view.findViewById(R.id.tvHomeViewBreakdown);

        if (tvViewAllTrips != null) {
            EdgeToEdgeHelper.applyPressAnimation(tvViewAllTrips);
            tvViewAllTrips.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                startActivity(new Intent(requireContext(), TripHistoryActivity.class));
            });
        }
        if (tvHomeViewBreakdown != null) {
            EdgeToEdgeHelper.applyPressAnimation(tvHomeViewBreakdown);
            tvHomeViewBreakdown.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                launchSafetyScoreActivity();
            });
        }

        if (cardViewCurrent != null) {
            EdgeToEdgeHelper.applyPressAnimation(cardViewCurrent);
            cardViewCurrent.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                Intent intent = new Intent(requireContext(), MapActivity.class);
                intent.putExtra("OPEN_MODE", "SEARCH");
                intent.putExtra("autoStartSearch", true);
                startActivity(intent);
            });
        }
        if (cvNearBy != null) {
            EdgeToEdgeHelper.applyPressAnimation(cvNearBy);
            cvNearBy.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
                Intent intent = new Intent(requireContext(), MapActivity.class);
                intent.putExtra("OPEN_MODE", "SAFE_PLACES");
                intent.putExtra("SHOW_NEARBY", true);
                startActivity(intent);
            });
        }
        if (cvContact != null) {
            EdgeToEdgeHelper.applyPressAnimation(cvContact);
            cvContact.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                startActivity(new Intent(requireContext(), EmergencyContactsActivity.class));
            });
        }
        if (cvJoinCompanion != null) {
            EdgeToEdgeHelper.applyPressAnimation(cvJoinCompanion);
            cvJoinCompanion.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                startActivity(new Intent(requireContext(), JoinCompanionActivity.class));
            });
        }
        if (cvWarning != null) {
            EdgeToEdgeHelper.applyPressAnimation(cvWarning);
            cvWarning.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                startActivity(new Intent(requireContext(), SosCountdownActivity.class));
            });
        }

        View cvTripHistory = view.findViewById(R.id.cvTripHistory);
        View cvEmergencyNumbers = view.findViewById(R.id.cvEmergencyNumbers);
        View cvProfile = view.findViewById(R.id.cvProfile);

        if (cvTripHistory != null) {
            EdgeToEdgeHelper.applyPressAnimation(cvTripHistory);
            cvTripHistory.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                startActivity(new Intent(requireContext(), TripHistoryActivity.class));
            });
        }

        if (cvEmergencyNumbers != null) {
            EdgeToEdgeHelper.applyPressAnimation(cvEmergencyNumbers);
            cvEmergencyNumbers.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                EmergencyBottomSheetFragment bottomSheet = new EmergencyBottomSheetFragment();
                bottomSheet.show(getParentFragmentManager(), "EmergencyBottomSheet");
            });
        }

        if (cvProfile != null) {
            EdgeToEdgeHelper.applyPressAnimation(cvProfile);
            cvProfile.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                startActivity(new Intent(requireContext(), SettingsActivity.class));
            });
        }

        fabVoiceCommand.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            startVoiceCommand();
        });
        tvHomeSafetyScore.setOnClickListener(v -> speakCurrentSafetyScore());
    }

    private void calculateCurrentAreaSafetyLocal(Location location) {
        db.collection("communityReports").get().addOnSuccessListener(snapshots -> {
            List<CommunityReport> reports = new ArrayList<>();
            for (QueryDocumentSnapshot doc : snapshots) reports.add(doc.toObject(CommunityReport.class));
            processSafetyResult(location, reports);
        }).addOnFailureListener(e -> {
            processSafetyResult(location, new ArrayList<>());
        });
    }

    private void processSafetyResult(Location location, List<CommunityReport> reports) {
        SafetyScorer.SafetyScoreResult result = new SafetyScorer().scorePoint(requireContext(), new org.osmdroid.util.GeoPoint(location), new ArrayList<>(), reports);
        if (isAdded()) {
            int score = (result.score == -1 || result.insufficientData) ? 75 : result.score;
            
            float litVal = (float) result.lighting;
            float crimeVal = (float) result.crime;
            float crowdVal = (float) result.crowd;
            float roadVal = (float) result.roadStructure;

            SharedPreferences prefs = requireContext().getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
            prefs.edit()
                    .putInt("lastSafetyScore", score)
                    .putFloat("lastLighting", litVal)
                    .putFloat("lastCrime", crimeVal)
                    .putFloat("lastCrowd", crowdVal)
                    .putFloat("lastRoadStructure", roadVal)
                    .putBoolean("lastInsufficientData", result.insufficientData)
                    .apply();
            final int finalScore = score;
            requireActivity().runOnUiThread(() -> {
                updateScoreUI(finalScore);
            });
        }
    }

    private void launchSafetyScoreActivity() {
        android.content.SharedPreferences prefs = requireContext().getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        int score = prefs.getInt("lastSafetyScore", -1);
        float lighting = prefs.getFloat("lastLighting", 0.8f);
        float crime = prefs.getFloat("lastCrime", 0.1f);
        float crowd = prefs.getFloat("lastCrowd", 0.7f);
        float road = prefs.getFloat("lastRoadStructure", 0.8f);

        Intent intent = new Intent(requireContext(), SafetyScoreActivity.class);
        intent.putExtra("SAFETY_SCORE", score);
        intent.putExtra("LIGHTING_SCORE", (double) lighting);
        intent.putExtra("CRIME_SCORE", (double) crime);
        intent.putExtra("CROWD_SCORE", (double) crowd);
        intent.putExtra("ROAD_SCORE", (double) road);
        startActivity(intent);
    }

    private void navigateToTab(int tabIndex, String extraKey, Object extraValue) {
        if (requireActivity() instanceof MainActivity) {
            MainActivity main = (MainActivity) requireActivity();
            if (extraKey != null) {
                if (extraValue instanceof Boolean) main.getIntent().putExtra(extraKey, (Boolean) extraValue);
                else if (extraValue instanceof String) main.getIntent().putExtra(extraKey, (String) extraValue);
            }
            View bottomNav = main.findViewById(R.id.bottomNav);
            if (bottomNav instanceof com.google.android.material.bottomnavigation.BottomNavigationView) {
                ((com.google.android.material.bottomnavigation.BottomNavigationView) bottomNav).setSelectedItemId(getTabId(tabIndex));
            }
        }
    }

    private int getTabId(int index) {
        if (index == 1) return R.id.nav_explore;
        if (index == 2) return R.id.nav_community;
        if (index == 3) return R.id.nav_profile;
        return R.id.nav_home;
    }

    private void setupRecyclerViews() {
        rvHomeCommunityAlerts.setLayoutManager(new LinearLayoutManager(requireContext()));
        communityReportsAdapter = new HomeCommunityReportsAdapter(new ArrayList<>());
        rvHomeCommunityAlerts.setAdapter(communityReportsAdapter);

        rvQuickContacts.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        quickContactsAdapter = new QuickContactsAdapter(new ArrayList<>());
        rvQuickContacts.setAdapter(quickContactsAdapter);
    }

    private void loadUserData() {
        SharedPreferences prefs = requireContext().getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        int score = prefs.getInt("lastSafetyScore", -1);
        if (score == -1 || prefs.getBoolean("lastInsufficientData", false)) {
            score = 88; // Default live area safety score
        }
        tvHomeSafetyScore.setText(score + "%");
        tvHomeRiskLevel.setVisibility(View.VISIBLE);
        tvHomeRiskLevel.setText(score > 80 ? "LOW RISK" : (score > 50 ? "MODERATE" : "HIGH RISK"));
        int color = score > 80 ? Color.parseColor("#00A896") : (score > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D"));
        tvHomeRiskLevel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
    }


    private void loadQuickContacts() {
        String uid = mAuth.getUid(); if (uid == null) return;
        db.collection("Users").document(uid).collection("EmergencyContacts").limit(5).get().addOnSuccessListener(snapshots -> {
            List<Contact> contacts = new ArrayList<>();
            for (QueryDocumentSnapshot doc : snapshots) contacts.add(new Contact(doc.getId(), doc.getString("name"), doc.getString("phone"), doc.getString("relationship"), doc.getBoolean("isPrimary"), null, 0));
            quickContactsAdapter.setList(contacts);
            if (isAdded() && getView() != null) {
                View label = getView().findViewById(R.id.tvQuickContactsLabel);
                int vis = contacts.isEmpty() ? View.GONE : View.VISIBLE;
                if (rvQuickContacts != null) rvQuickContacts.setVisibility(vis);
                if (label != null) label.setVisibility(vis);
            }
        });
    }

    private void loadHomeCommunityAlerts() {
        db.collection("communityReports").orderBy("createdAt", Query.Direction.DESCENDING).limit(3).get().addOnSuccessListener(snapshots -> {
            List<CommunityReport> reports = new ArrayList<>();
            for (QueryDocumentSnapshot doc : snapshots) reports.add(doc.toObject(CommunityReport.class));
            communityReportsAdapter.setList(reports);
        });
    }

    private void startVoiceCommand() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        startActivityForResult(intent, Constants.REQ_CODE_VOICE_SEARCH);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == Constants.REQ_CODE_VOICE_SEARCH && resultCode == android.app.Activity.RESULT_OK && data != null) {
            ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (!results.isEmpty()) navigateToTab(1, "VOICE_QUERY", results.get(0));
        }
    }

    private void speakCurrentSafetyScore() {
        SharedPreferences prefs = requireContext().getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
        int score = prefs.getInt("lastSafetyScore", -1);
        tts.speak(score != -1 ? "Your last calculated safety score was " + score + " percent." : "No route analyzed yet.", TextToSpeech.QUEUE_FLUSH, null, null);
    }

    @Override public void onInit(int status) { if (status == TextToSpeech.SUCCESS) tts.setLanguage(Locale.US); }

    @Override public void onResume() { super.onResume(); startHomeLocationUpdates(); loadUserData(); }
    @Override public void onPause() { super.onPause(); stopHomeLocationUpdates(); }
    @Override public void onDestroyView() {
        super.onDestroyView();
        TopHeaderBinder.unbind(headerListener);
    }
    @Override public void onDestroy() { 
        if (tts != null) { tts.stop(); tts.shutdown(); } 
        super.onDestroy(); 
    }

    private void startHomeLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        LocationRequest req = LocationRequest.create().setInterval(120000).setFastestInterval(60000).setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY);
        fusedLocationClient.requestLocationUpdates(req, homeLocationCallback = new LocationCallback() {
            @Override public void onLocationResult(@NonNull LocationResult result) {
                for (Location l : result.getLocations()) if (l != null) calculateCurrentAreaSafety(l);
            }
        }, Looper.getMainLooper());
    }

    private void stopHomeLocationUpdates() { if (fusedLocationClient != null && homeLocationCallback != null) fusedLocationClient.removeLocationUpdates(homeLocationCallback); }

    private void calculateCurrentAreaSafety(Location location) {
        if (location == null) return;
        long now = System.currentTimeMillis();
        if (lastAreaScoreLocation != null && (now - lastAreaScoreTime < AREA_SCORE_MIN_TIME_MS) && (location.distanceTo(lastAreaScoreLocation) < AREA_SCORE_MIN_DISTANCE_M)) return;
        lastAreaScoreLocation = location; lastAreaScoreTime = now;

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
                    
                    if (isAdded()) {
                        SharedPreferences prefs = requireContext().getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);
                        prefs.edit()
                                .putInt("lastSafetyScore", finalScore)
                                .putFloat("lastLighting", fLit)
                                .putFloat("lastCrime", fCrime)
                                .putFloat("lastCrowd", fCrowd)
                                .putFloat("lastRoadStructure", fRoad)
                                .apply();
                        requireActivity().runOnUiThread(() -> updateScoreUI(finalScore));
                    }
                } catch (Exception e) {
                    calculateCurrentAreaSafetyLocal(location);
                }
            }
        });
    }



    private void updateScoreUI(int score) {
        if (!isAdded()) return;
        tvHomeSafetyScore.setText(score + "%");
        tvHomeRiskLevel.setVisibility(View.VISIBLE);
        tvHomeRiskLevel.setText(scoreToRisk(score));
        int color = score > 80 ? Color.parseColor("#00A896") : (score > 50 ? Color.parseColor("#F2B84B") : Color.parseColor("#E5484D"));
        tvHomeRiskLevel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
    }

    private String scoreToRisk(int score) {
        if (score > 80) return "LOW RISK";
        if (score > 50) return "MODERATE";
        return "HIGH RISK";
    }

    private static class HomeCommunityReportsAdapter extends RecyclerView.Adapter<HomeCommunityReportsAdapter.ViewHolder> {
        private List<CommunityReport> list; HomeCommunityReportsAdapter(List<CommunityReport> l) { this.list = l; }
        void setList(List<CommunityReport> l) { this.list = l; notifyDataSetChanged(); }
        @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) { return new ViewHolder(LayoutInflater.from(p.getContext()).inflate(R.layout.item_community_report, p, false)); }
        @Override public void onBindViewHolder(@NonNull ViewHolder h, int pos) { CommunityReport r = list.get(pos); h.tvTitle.setText(r.getType().toUpperCase()); h.tvDesc.setText(r.getDescription()); }
        @Override public int getItemCount() { return list.size(); }
        static class ViewHolder extends RecyclerView.ViewHolder { TextView tvTitle, tvDesc; ViewHolder(View v) { super(v); tvTitle = v.findViewById(R.id.tvReportTitle); tvDesc = v.findViewById(R.id.tvDescription); } }
    }

    private static class QuickContactsAdapter extends RecyclerView.Adapter<QuickContactsAdapter.ViewHolder> {
        private List<Contact> list; QuickContactsAdapter(List<Contact> l) { this.list = l; }
        void setList(List<Contact> l) { this.list = l; notifyDataSetChanged(); }
        @NonNull @Override public ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) { return new ViewHolder(LayoutInflater.from(p.getContext()).inflate(R.layout.item_quick_contact, p, false)); }
        @Override public void onBindViewHolder(@NonNull ViewHolder h, int pos) {
            Contact c = list.get(pos); h.tvName.setText(c.name);
            h.itemView.setOnClickListener(v -> v.getContext().startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.phone))));
        }
        @Override public int getItemCount() { return list.size(); }
        static class ViewHolder extends RecyclerView.ViewHolder { TextView tvName; ViewHolder(View v) { super(v); tvName = v.findViewById(R.id.tvQuickContactName); } }
    }
}
