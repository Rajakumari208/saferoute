package com.example.saferoute;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SafetyScoreActivity extends AppCompatActivity {

    private TextView tvOverallScoreNumber;
    private TextView tvOverallRiskBadge;
    private TextView tvOverallScoreDesc;
    private View viewScoreOuterRing;
    private View viewScorePulse;

    private TextView tvLitChip;
    private TextView tvCrowdChip;
    private TextView tvVerifiedChip;
    private TextView tvHavenChip;

    private RecyclerView rvSafetyCategories;
    private TopHeaderBinder.HeaderRegistration headerListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_safety_score);

        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerListener = TopHeaderBinder.bind(this, topHeader, "Safety Analysis", true);
        }

        tvOverallScoreNumber = findViewById(R.id.tvOverallScoreNumber);
        tvOverallRiskBadge = findViewById(R.id.tvOverallRiskBadge);
        tvOverallScoreDesc = findViewById(R.id.tvOverallScoreDesc);
        viewScoreOuterRing = findViewById(R.id.viewScoreOuterRing);
        viewScorePulse = findViewById(R.id.viewScorePulse);

        tvLitChip = findViewById(R.id.tvLitChip);
        tvCrowdChip = findViewById(R.id.tvCrowdChip);
        tvVerifiedChip = findViewById(R.id.tvVerifiedChip);
        tvHavenChip = findViewById(R.id.tvHavenChip);

        rvSafetyCategories = findViewById(R.id.rvSafetyCategories);
        rvSafetyCategories.setLayoutManager(new LinearLayoutManager(this));

        calculateAndDisplayScore();
    }

    private void calculateAndDisplayScore() {
        android.content.SharedPreferences prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE);
        
        int score = getIntent().getIntExtra("SAFETY_SCORE", prefs.getInt("lastSafetyScore", -1));
        float lighting = (float) getIntent().getDoubleExtra("LIGHTING_SCORE", prefs.getFloat("lastLighting", 0f)) * 100;
        float crime = (float) getIntent().getDoubleExtra("CRIME_SCORE", prefs.getFloat("lastCrime", 0f)) * 100;
        float crowd = (float) getIntent().getDoubleExtra("CROWD_SCORE", prefs.getFloat("lastCrowd", 0f)) * 100;
        float road = (float) getIntent().getDoubleExtra("ROAD_SCORE", prefs.getFloat("lastRoadStructure", 0f)) * 100;

        if (score <= 0) {
            tvOverallScoreNumber.setText("N/A");
            tvOverallRiskBadge.setText("UNAVAILABLE");
            int mutedColor = Color.parseColor("#8B92B8");
            tvOverallRiskBadge.setBackgroundTintList(ColorStateList.valueOf(mutedColor));
            if (viewScoreOuterRing != null) viewScoreOuterRing.setBackgroundTintList(ColorStateList.valueOf(mutedColor));
            if (viewScorePulse != null) viewScorePulse.setBackgroundTintList(ColorStateList.valueOf(mutedColor));
            tvOverallScoreDesc.setText("Safety score unavailable for this route.");
        } else {
            tvOverallScoreNumber.setText(score + "%");

            String riskLabel = "GOOD";
            int bandColor = Color.parseColor("#00A896"); // Teal (>80)
            if (score < 50) {
                riskLabel = "RISKY";
                bandColor = Color.parseColor("#E5484D"); // Red (<50)
            } else if (score <= 80) {
                riskLabel = "MODERATE";
                bandColor = Color.parseColor("#F2B84B"); // Yellow (50-80)
            }

            tvOverallRiskBadge.setText(riskLabel);
            tvOverallRiskBadge.setBackgroundTintList(ColorStateList.valueOf(bandColor));
            if (viewScoreOuterRing != null) viewScoreOuterRing.setBackgroundTintList(ColorStateList.valueOf(bandColor));
            if (viewScorePulse != null) viewScorePulse.setBackgroundTintList(ColorStateList.valueOf(bandColor));

            tvOverallScoreDesc.setText(String.format(Locale.US,
                    "Your latest route safety is rated %s (%d%%) based on street factors and community input.",
                    riskLabel, score));
        }

        // Stat Chips
        tvLitChip.setText(String.format(Locale.US, "💡 %.0f%% Light", lighting));
        tvCrowdChip.setText(String.format(Locale.US, "👥 %.0f%% Crowd", crowd));
        tvVerifiedChip.setText("⏱ Verified Live");
        tvHavenChip.setText(String.format(Locale.US, "🛡 %.0f%% Safety", road));

        // Breakdown Items
        List<CategoryFactorItem> categories = new ArrayList<>();
        categories.add(new CategoryFactorItem("Street Lighting Quality", (int) lighting,
                "Verified paving and transit path illumination levels.", R.drawable.baseline_security_24));
        categories.add(new CategoryFactorItem("Crime History & Incidents", (int) (100 - crime),
                "Absence of recent safety incidents in the vicinity.", R.drawable.baseline_security_24));
        categories.add(new CategoryFactorItem("Crowd & Pedestrian density", (int) crowd,
                "Observed pedestrian activity levels for social safety.", R.drawable.outline_account_child_24));
        categories.add(new CategoryFactorItem("Infrastructure & Road Safety", (int) road,
                "Quality of road infrastructure and sidewalk accessibility.", R.drawable.outline_add_location_24));

        rvSafetyCategories.setAdapter(new CategoryAdapter(categories));
    }

    private static class CategoryFactorItem {
        String title;
        int score;
        String subtitle;
        int iconRes;

        CategoryFactorItem(String title, int score, String subtitle, int iconRes) {
            this.title = title;
            this.score = score;
            this.subtitle = subtitle;
            this.iconRes = iconRes;
        }
    }

    private class CategoryAdapter extends RecyclerView.Adapter<CategoryAdapter.ViewHolder> {
        private final List<CategoryFactorItem> list;

        CategoryAdapter(List<CategoryFactorItem> list) {
            this.list = list;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_safety_category, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            CategoryFactorItem item = list.get(position);
            holder.tvTitle.setText(item.title);
            holder.tvScore.setText(item.score + "%");
            holder.tvSubtitle.setText(item.subtitle);
            holder.pbScore.setProgress(item.score);
            holder.ivIcon.setImageResource(item.iconRes);

            int color = Color.parseColor("#2DD4BF");
            if (item.score < 70) color = Color.parseColor("#E5484D");
            else if (item.score <= 90) color = Color.parseColor("#F2B84B");

            holder.tvScore.setBackgroundTintList(ColorStateList.valueOf(color));
            holder.pbScore.setProgressTintList(ColorStateList.valueOf(color));
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            ImageView ivIcon;
            TextView tvTitle, tvScore, tvSubtitle;
            ProgressBar pbScore;

            ViewHolder(View v) {
                super(v);
                ivIcon = v.findViewById(R.id.ivCategoryIcon);
                tvTitle = v.findViewById(R.id.tvCategoryTitle);
                tvScore = v.findViewById(R.id.tvCategoryScore);
                tvSubtitle = v.findViewById(R.id.tvCategorySubtitle);
                pbScore = v.findViewById(R.id.pbCategoryScore);
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TopHeaderBinder.unbind(headerListener);
    }
}
