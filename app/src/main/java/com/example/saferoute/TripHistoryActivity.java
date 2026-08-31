package com.example.saferoute;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.ArrayList;
import java.util.List;

public class TripHistoryActivity extends AppCompatActivity {

    private RecyclerView rvTripHistory;
    private View layoutEmptyState;
    private Button btnLoadMore;
    private TripAdapter adapter;
    private final List<TripLog> trips = new ArrayList<>();
    private TopHeaderBinder.HeaderRegistration headerListener;

    private FirebaseFirestore db;
    private FirebaseAuth mAuth;

    private static final int PAGE_SIZE = 10;
    private DocumentSnapshot lastDocumentSnap = null;
    private boolean isLoading = false;
    private boolean hasMoreItems = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_trip_history);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        EdgeToEdgeHelper.applyBottomInset(findViewById(R.id.rvTripHistory));

        rvTripHistory = findViewById(R.id.rvTripHistory);
        layoutEmptyState = findViewById(R.id.layoutEmptyTripHistory);
        btnLoadMore = findViewById(R.id.btnLoadMoreTrips);

        // Bind top header
        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerListener = TopHeaderBinder.bind(this, topHeader, "Recent Journeys", false);
            View bell = topHeader.findViewById(R.id.notificationBellContainer);
            if (bell != null) bell.setVisibility(View.GONE);
            View greeting = topHeader.findViewById(R.id.headerTextContainer);
            if (greeting != null) greeting.setVisibility(View.GONE);
        }

        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        rvTripHistory.setLayoutManager(layoutManager);
        adapter = new TripAdapter(trips);
        rvTripHistory.setAdapter(adapter);

        if (btnLoadMore != null) {
            btnLoadMore.setOnClickListener(v -> loadNextPageFromFirestore());
        }

        rvTripHistory.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                if (dy > 0 && !isLoading && hasMoreItems) {
                    int visibleCount = layoutManager.getChildCount();
                    int totalCount = layoutManager.getItemCount();
                    int firstVisiblePosition = layoutManager.findFirstVisibleItemPosition();

                    if ((visibleCount + firstVisiblePosition) >= totalCount - 2) {
                        loadNextPageFromFirestore();
                    }
                }
            }
        });

        loadTripLogs();
        AccessibilityStyleHelper.apply(this);
    }

    private void loadTripLogs() {
        String uid = mAuth.getUid();
        if (uid == null) {
            loadLocalRoomTrips();
            return;
        }

        isLoading = true;
        db.collection("Users").document(uid).collection("TripLogs")
                .orderBy("id", Query.Direction.DESCENDING)
                .limit(PAGE_SIZE)
                .get()
                .addOnSuccessListener(snapshots -> {
                    isLoading = false;
                    trips.clear();

                    if (snapshots != null && !snapshots.isEmpty()) {
                        for (QueryDocumentSnapshot doc : snapshots) {
                            TripLog log = doc.toObject(TripLog.class);
                            if (log != null) trips.add(log);
                        }
                        lastDocumentSnap = snapshots.getDocuments().get(snapshots.size() - 1);
                        hasMoreItems = snapshots.size() >= PAGE_SIZE;
                    }

                    if (trips.isEmpty()) {
                        loadLocalRoomTrips();
                    } else {
                        updateUIState();
                    }
                })
                .addOnFailureListener(e -> {
                    isLoading = false;
                    loadLocalRoomTrips();
                });
    }

    private void loadNextPageFromFirestore() {
        String uid = mAuth.getUid();
        if (uid == null || isLoading || !hasMoreItems || lastDocumentSnap == null) return;

        isLoading = true;
        if (btnLoadMore != null) btnLoadMore.setText("LOADING...");

        db.collection("Users").document(uid).collection("TripLogs")
                .orderBy("id", Query.Direction.DESCENDING)
                .startAfter(lastDocumentSnap)
                .limit(PAGE_SIZE)
                .get()
                .addOnSuccessListener(snapshots -> {
                    isLoading = false;
                    if (btnLoadMore != null) btnLoadMore.setText("LOAD MORE TRIPS");

                    if (snapshots != null && !snapshots.isEmpty()) {
                        for (QueryDocumentSnapshot doc : snapshots) {
                            TripLog log = doc.toObject(TripLog.class);
                            if (log != null) trips.add(log);
                        }
                        lastDocumentSnap = snapshots.getDocuments().get(snapshots.size() - 1);
                        hasMoreItems = snapshots.size() >= PAGE_SIZE;
                    } else {
                        hasMoreItems = false;
                    }
                    updateUIState();
                })
                .addOnFailureListener(e -> {
                    isLoading = false;
                    if (btnLoadMore != null) btnLoadMore.setText("LOAD MORE TRIPS");
                });
    }

    private void loadLocalRoomTrips() {
        new Thread(() -> {
            SafetyCacheDb roomDb = SafetyCacheDb.getInstance(this);
            TripLogSeeder.seedIfEmpty(roomDb, this);
            List<TripLog> logs = roomDb.tripLogDao().getAll();

            runOnUiThread(() -> {
                if (trips.isEmpty() && logs != null) {
                    trips.addAll(logs);
                }
                hasMoreItems = false;
                updateUIState();
            });
        }).start();
    }

    private void updateUIState() {
        adapter.notifyDataSetChanged();
        if (trips.isEmpty()) {
            if (layoutEmptyState != null) layoutEmptyState.setVisibility(View.VISIBLE);
            if (rvTripHistory != null) rvTripHistory.setVisibility(View.GONE);
            if (btnLoadMore != null) btnLoadMore.setVisibility(View.GONE);
        } else {
            if (layoutEmptyState != null) layoutEmptyState.setVisibility(View.GONE);
            if (rvTripHistory != null) rvTripHistory.setVisibility(View.VISIBLE);
            if (btnLoadMore != null) btnLoadMore.setVisibility(hasMoreItems ? View.VISIBLE : View.GONE);
        }
    }

    class TripAdapter extends RecyclerView.Adapter<TripAdapter.ViewHolder> {
        private final List<TripLog> list;

        TripAdapter(List<TripLog> list) {
            this.list = list;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_recent_trip, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            TripLog log = list.get(position);
            if (holder.tvDest != null) holder.tvDest.setText(log.destName);
            if (holder.tvSource != null) holder.tvSource.setText("From: " + log.startName);
            if (holder.tvDate != null) holder.tvDate.setText(log.date);
            if (holder.tvDuration != null) holder.tvDuration.setText(log.durationMinutes + " min");

            int statusColor = log.sosTriggered ? Color.parseColor("#E5484D") : Color.parseColor("#00A896");
            String statusText = log.sosTriggered ? "Alert" : "Safe";

            if (holder.viewDot != null) {
                holder.viewDot.setBackgroundTintList(ColorStateList.valueOf(statusColor));
            }
            if (holder.tvStatus != null) {
                holder.tvStatus.setText(statusText);
                holder.tvStatus.setTextColor(statusColor);
            }

            holder.itemView.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                TripDetailBottomSheetFragment detailFragment = TripDetailBottomSheetFragment.newInstance(log);
                detailFragment.show(getSupportFragmentManager(), "TripDetailBottomSheet");
            });
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvDest, tvSource, tvDate, tvStatus, tvDuration;
            View viewDot;

            ViewHolder(View v) {
                super(v);
                tvDest = v.findViewById(R.id.tvTripDest);
                tvSource = v.findViewById(R.id.tvTripSource);
                tvDate = v.findViewById(R.id.tvTripDate);
                tvStatus = v.findViewById(R.id.tvTripStatus);
                tvDuration = v.findViewById(R.id.tvTripDuration);
                viewDot = v.findViewById(R.id.viewTripDot);
            }
        }
    }

    private final android.content.BroadcastReceiver tripLogReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context context, android.content.Intent intent) {
            loadTripLogs();
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        loadTripLogs();
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                registerReceiver(tripLogReceiver, new android.content.IntentFilter("com.example.saferoute.TRIP_LOG_UPDATED"), android.content.Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(tripLogReceiver, new android.content.IntentFilter("com.example.saferoute.TRIP_LOG_UPDATED"));
            }
        } catch (Exception ignored) {}
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            unregisterReceiver(tripLogReceiver);
        } catch (Exception ignored) {}
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TopHeaderBinder.unbind(headerListener);
    }
}
