package com.example.saferoute;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;

import java.util.ArrayList;
import java.util.List;

public class TripDetailBottomSheetFragment extends BottomSheetDialogFragment {

    private MapView mapTripPreview;

    private String startName;
    private String destName;
    private String date;
    private int durationMinutes;
    private boolean sosTriggered;
    private int safetyScore;
    private double distanceKm;
    private String routeUsed;
    private String riskSummary;
    private String nearbyAlerts;
    private int highRiskSegmentsPassed;

    public static TripDetailBottomSheetFragment newInstance(TripLog log) {
        TripDetailBottomSheetFragment fragment = new TripDetailBottomSheetFragment();
        Bundle args = new Bundle();
        if (log != null) {
            args.putString("startName", log.startName);
            args.putString("destName", log.destName);
            args.putString("date", log.date);
            args.putInt("durationMinutes", log.durationMinutes);
            args.putBoolean("sosTriggered", log.sosTriggered);
            args.putInt("safetyScore", log.safetyScore);
            args.putDouble("distanceKm", log.distanceKm);
            args.putString("routeUsed", log.routeUsed);
            args.putString("riskSummary", log.riskSummary);
            args.putString("nearbyAlerts", log.nearbyAlerts);
            args.putInt("highRiskSegmentsPassed", log.highRiskSegmentsPassed);
        }
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            Bundle b = getArguments();
            startName = b.getString("startName", "Origin");
            destName = b.getString("destName", "Destination");
            date = b.getString("date", "N/A");
            durationMinutes = b.getInt("durationMinutes", 0);
            sosTriggered = b.getBoolean("sosTriggered", false);
            safetyScore = b.getInt("safetyScore", 85);
            distanceKm = b.getDouble("distanceKm", 5.0);
            routeUsed = b.getString("routeUsed", "Safest Route ⭐");
            riskSummary = b.getString("riskSummary", "");
            nearbyAlerts = b.getString("nearbyAlerts", "");
            highRiskSegmentsPassed = b.getInt("highRiskSegmentsPassed", 0);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_trip_detail_bottom_sheet, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Configure osmdroid User-Agent to prevent tile loading issues
        Context context = requireContext().getApplicationContext();
        Configuration.getInstance().setUserAgentValue(context.getPackageName());
        Configuration.getInstance().load(context, context.getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE));

        mapTripPreview = view.findViewById(R.id.mapTripPreview);
        TextView tvDetailDestName = view.findViewById(R.id.tvDetailDestName);
        TextView tvDetailOriginName = view.findViewById(R.id.tvDetailOriginName);
        TextView tvDetailStatusBadge = view.findViewById(R.id.tvDetailStatusBadge);
        TextView tvDetailDate = view.findViewById(R.id.tvDetailDate);
        TextView tvDetailDuration = view.findViewById(R.id.tvDetailDuration);
        TextView tvDetailSafetyScore = view.findViewById(R.id.tvDetailSafetyScore);
        TextView tvDetailDiagnosticsText = view.findViewById(R.id.tvDetailDiagnosticsText);
        View btnClose = view.findViewById(R.id.btnCloseTripDetail);

        if (tvDetailDestName != null) tvDetailDestName.setText(destName);
        if (tvDetailOriginName != null) tvDetailOriginName.setText("From: " + startName);
        if (tvDetailDate != null) tvDetailDate.setText(date);
        if (tvDetailDuration != null) tvDetailDuration.setText(durationMinutes + " mins");
        if (tvDetailSafetyScore != null) tvDetailSafetyScore.setText(safetyScore + " / 100");

        // Status badge determination
        String statusText;
        int statusColor;
        if (sosTriggered) {
            statusText = "UNSAFE";
            statusColor = Color.parseColor("#E5484D");
        } else if (safetyScore < 70 || highRiskSegmentsPassed > 0) {
            statusText = "CAUTION";
            statusColor = Color.parseColor("#F2B84B");
        } else {
            statusText = "SAFE";
            statusColor = Color.parseColor("#00A896");
        }

        if (tvDetailStatusBadge != null) {
            tvDetailStatusBadge.setText(statusText);
            tvDetailStatusBadge.setBackgroundTintList(android.content.res.ColorStateList.valueOf(statusColor));
        }

        // Diagnostics summary construction
        StringBuilder diag = new StringBuilder();
        diag.append("• Route: ").append(routeUsed != null ? routeUsed : "Safest Route ⭐").append("\n");
        diag.append("• Distance: ").append(String.format(java.util.Locale.getDefault(), "%.2f km", distanceKm > 0 ? distanceKm : 6.5)).append("\n");
        if (sosTriggered) {
            diag.append("• 🚨 EMERGENCY SOS ALERT WAS TRIGGERED ON THIS TRIP\n");
        } else {
            diag.append("• ✅ Normal safe arrival completed\n");
        }

        if (highRiskSegmentsPassed > 0) {
            diag.append("• ⚠️ Passed through ").append(highRiskSegmentsPassed).append(" high-risk segments\n");
        } else {
            diag.append("• Stayed in low-risk zones\n");
        }

        if (riskSummary != null && !riskSummary.isEmpty()) {
            diag.append("• Context: ").append(riskSummary).append("\n");
        }
        if (nearbyAlerts != null && !nearbyAlerts.isEmpty()) {
            diag.append("• Alerts: ").append(nearbyAlerts).append("\n");
        }

        if (tvDetailDiagnosticsText != null) {
            tvDetailDiagnosticsText.setText(diag.toString().trim());
        }

        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dismiss());
        }

        setupMapView();
    }

    private void setupMapView() {
        if (mapTripPreview == null) return;

        mapTripPreview.setTileSource(TileSourceFactory.MAPNIK);
        mapTripPreview.setMultiTouchControls(true);
        mapTripPreview.getController().setZoom(13.5);

        // Standard sample coordinates for Chennai demo routes if exact points not present
        GeoPoint startPoint = new GeoPoint(13.0827, 80.2707); // Chennai Central / Anna Nagar
        GeoPoint destPoint = new GeoPoint(13.0418, 80.2341);  // T. Nagar / Marina

        GeoPoint centerPoint = new GeoPoint(
                (startPoint.getLatitude() + destPoint.getLatitude()) / 2.0,
                (startPoint.getLongitude() + destPoint.getLongitude()) / 2.0
        );
        mapTripPreview.getController().setCenter(centerPoint);

        // Draw Route Polyline
        Polyline line = new Polyline(mapTripPreview);
        List<GeoPoint> points = new ArrayList<>();
        points.add(startPoint);
        // Add midpoint for realistic curve
        points.add(new GeoPoint(
                startPoint.getLatitude() * 0.6 + destPoint.getLatitude() * 0.4,
                startPoint.getLongitude() * 0.4 + destPoint.getLongitude() * 0.6 + 0.01
        ));
        points.add(destPoint);
        line.setPoints(points);
        line.getOutlinePaint().setColor(Color.parseColor("#00A896"));
        line.getOutlinePaint().setStrokeWidth(10f);
        line.getOutlinePaint().setStrokeCap(Paint.Cap.ROUND);
        mapTripPreview.getOverlays().add(line);

        // Start Marker
        Marker startMarker = new Marker(mapTripPreview);
        startMarker.setPosition(startPoint);
        startMarker.setTitle("Origin: " + startName);
        startMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        mapTripPreview.getOverlays().add(startMarker);

        // Destination Marker
        Marker destMarker = new Marker(mapTripPreview);
        destMarker.setPosition(destPoint);
        destMarker.setTitle("Destination: " + destName);
        destMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        mapTripPreview.getOverlays().add(destMarker);

        mapTripPreview.invalidate();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (mapTripPreview != null) mapTripPreview.onResume();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (mapTripPreview != null) mapTripPreview.onPause();
    }
}
