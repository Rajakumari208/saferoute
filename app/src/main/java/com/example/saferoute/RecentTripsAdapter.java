package com.example.saferoute;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;
import java.util.Locale;

public class RecentTripsAdapter extends RecyclerView.Adapter<RecentTripsAdapter.ViewHolder> {

    private static final int COLOR_RED = Color.parseColor("#E5484D");
    private static final int COLOR_TEAL = Color.parseColor("#00A896");

    private final Context context;
    private final List<TripLog> trips;

    public RecentTripsAdapter(Context context, List<TripLog> trips) {
        this.context = context;
        this.trips = trips;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_recent_trip, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        TripLog log = trips.get(position);
        
        holder.tvDest.setText(log.destName);
        holder.tvSource.setText("From: " + log.startName);
        holder.tvDate.setText(log.date);
        holder.tvDuration.setText(log.durationMinutes + " min");

        int statusColor = log.sosTriggered ? COLOR_RED : COLOR_TEAL;
        String statusText = log.sosTriggered ? "Alert" : "Safe";

        holder.viewDot.setBackgroundTintList(ColorStateList.valueOf(statusColor));
        holder.tvStatus.setText(statusText);
        holder.tvStatus.setTextColor(statusColor);

        holder.itemView.setOnClickListener(v -> {
            showTripDetailsDialog(log);
        });
    }

    private void showTripDetailsDialog(TripLog log) {
        new MaterialAlertDialogBuilder(context)
                .setTitle("Trip Log Summary")
                .setMessage("Date: " + log.date + "\n" +
                             "Route: " + log.startName + " ➔ " + log.destName + "\n" +
                             "Distance: " + String.format(Locale.getDefault(), "%.2f km", log.distanceKm) + "\n" +
                             "Route Used: " + (log.routeUsed != null ? log.routeUsed : "N/A") + "\n" +
                             "Duration: " + log.durationMinutes + " minutes\n" +
                             "SOS Status: " + (log.sosTriggered ? "🚨 Triggered" : "✅ Safe arrival"))
                .setPositiveButton("Close", null)
                .show();
    }

    @Override
    public int getItemCount() {
        return trips.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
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
