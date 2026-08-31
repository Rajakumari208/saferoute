package com.example.saferoute;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;

public class SafeArrivalSummaryActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_safe_arrival_summary);

        EdgeToEdgeHelper.applyTopInset(findViewById(R.id.safeArrivalRoot));
        EdgeToEdgeHelper.applyBottomInset(findViewById(R.id.safeArrivalRoot));

        TextView tvDuration = findViewById(R.id.tvFinalDuration);
        TextView tvScore = findViewById(R.id.tvFinalScore);
        TextView tvDest = findViewById(R.id.tvDestSummary);

        int duration = getIntent().getIntExtra("DURATION", 0);
        int score = getIntent().getIntExtra("SCORE", 0);
        String dest = getIntent().getStringExtra("DEST");

        if (tvDuration != null) tvDuration.setText(duration + " mins");
        if (tvScore != null) tvScore.setText(score + "%");
        if (tvDest != null) tvDest.setText("Destination: " + (dest != null ? dest : "Arrived"));

        findViewById(R.id.btnDone).setOnClickListener(v -> {
            if (SOSService.isSosTriggered) {
                Intent stopIntent = new Intent(this, SOSService.class);
                stopIntent.setAction(SOSService.ACTION_STOP_SOS);
                startService(stopIntent);
            }
            Intent mainIntent = new Intent(this, MainActivity.class);
            mainIntent.putExtra("SELECT_TAB", 0);
            mainIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(mainIntent);
            finish();
        });
        
        AccessibilityStyleHelper.apply(this);
    }
}
