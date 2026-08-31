package com.example.saferoute;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import android.telephony.SmsManager;
import android.util.Log;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SosCountdownActivity extends AppCompatActivity {

    public static final String EXTRA_RISK_TRIGGER = "extra_risk_trigger";
    public static final String EXTRA_COUNTDOWN_SECONDS = "extra_countdown_seconds";
    public static final String EXTRA_TRIP_ID = "extra_trip_id";
    public static final String EXTRA_LAT = "extra_lat";
    public static final String EXTRA_LNG = "extra_lng";

    private View viewSosPulse;
    private TextView tvCountdown, tvContactsStatusTitle;
    private MaterialButton btnCancelSos, btnCancelCountdown;
    private CountDownTimer timer;
    private boolean isActivated = false;

    private String riskTrigger;
    private int countdownSeconds = 5;
    private String tripId;
    private double lat = 0.0;
    private double lng = 0.0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_sos_countdown);

        EdgeToEdgeHelper.applyTopInset(findViewById(R.id.sosHeaderBar));
        EdgeToEdgeHelper.applyBottomInset(findViewById(R.id.layoutPreActivationSheet));
        EdgeToEdgeHelper.applyBottomInset(findViewById(R.id.layoutSosActivatedContainer));

        viewSosPulse = findViewById(R.id.viewSosPulse);
        tvCountdown = findViewById(R.id.tvCountdown);
        btnCancelSos = findViewById(R.id.btnCancelSos);
        btnCancelCountdown = findViewById(R.id.btnCancelCountdown);
        tvContactsStatusTitle = findViewById(R.id.tvContactsStatusTitle);

        Intent intent = getIntent();
        if (intent != null) {
            riskTrigger = intent.getStringExtra(EXTRA_RISK_TRIGGER);
            countdownSeconds = intent.getIntExtra(EXTRA_COUNTDOWN_SECONDS, 5);
            tripId = intent.getStringExtra(EXTRA_TRIP_ID);
            lat = intent.getDoubleExtra(EXTRA_LAT, 0.0);
            lng = intent.getDoubleExtra(EXTRA_LNG, 0.0);
        }

        if (riskTrigger != null && tvContactsStatusTitle != null) {
            tvContactsStatusTitle.setText("Are you okay? (" + riskTrigger + ")");
        }
        if (btnCancelCountdown != null && riskTrigger != null) {
            btnCancelCountdown.setText("I'M FINE (CANCEL)");
        }

        // Accessibility Announcement
        RouteNarrator narrator = new RouteNarrator(this);
        String msg = "SOS countdown started.";
        if (riskTrigger != null) msg += " Reason: " + riskTrigger.replace("_", " ");
        narrator.speakForce(msg);

        startPulseAnimation();

        if (btnCancelSos != null) {
            btnCancelSos.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                narrator.speakForce("SOS deactivated.");
                cancelSos();
            });
        }
        if (btnCancelCountdown != null) {
            btnCancelCountdown.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                narrator.speakForce("Alert dismissed.");
                cancelSos();
            });
        }

        startCountdown();
    }

    private void startPulseAnimation() {
        if (viewSosPulse == null) return;
        ObjectAnimator pulse = ObjectAnimator.ofPropertyValuesHolder(
                viewSosPulse,
                PropertyValuesHolder.ofFloat("scaleX", 1.0f, 1.35f),
                PropertyValuesHolder.ofFloat("scaleY", 1.0f, 1.35f),
                PropertyValuesHolder.ofFloat("alpha", 0.3f, 0.08f)
        );
        pulse.setDuration(1000);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.start();
    }

    private void startCountdown() {
        long durationMs = (long) countdownSeconds * 1000;
        timer = new CountDownTimer(durationMs, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                int seconds = (int) (millisUntilFinished / 1000) + 1;
                if (tvCountdown != null) {
                    tvCountdown.setText(String.valueOf(seconds));
                    tvCountdown.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                }
            }

            @Override
            public void onFinish() {
                if (tvCountdown != null) tvCountdown.setText("0");
                triggerSosSequence();
            }
        }.start();
    }

    private void triggerSosSequence() {
        if (isActivated) return;
        isActivated = true;

        vibrate(500);

        String uid = FirebaseAuth.getInstance().getUid();
        String mapsUrl = "https://maps.google.com/?q=" + lat + "," + lng;
        String userEmail = (FirebaseAuth.getInstance().getCurrentUser() != null && FirebaseAuth.getInstance().getCurrentUser().getEmail() != null)
                ? FirebaseAuth.getInstance().getCurrentUser().getEmail() : "SafeRoute User";
        String timeStr = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(new java.util.Date());
        String smsMessage = "SafeRoute Alert: " + userEmail + " may need help. Last location: " + mapsUrl + ". Sent at " + timeStr + ".";

        if (uid != null) {
            // Send SMS to emergency contacts
            new EmergencyContactRepository().getEmergencyContacts(uid, new EmergencyContactRepository.ContactsCallback() {
                @Override
                public void onSuccess(List<Contact> contacts) {
                    if (contacts == null) return;
                    SmsManager smsManager = SmsManager.getDefault();
                    for (Contact c : contacts) {
                        if (c.phone != null && !c.phone.isEmpty()) {
                            try { smsManager.sendTextMessage(c.phone, null, smsMessage, null, null); } catch (Exception e) { Log.e("SosCountdownActivity", "SMS failed: " + e.getMessage()); }
                        }
                    }
                }
                @Override public void onFailure(Throwable t) {}
            });

            // Log risk event document to Firestore
            Map<String, Object> event = new HashMap<>();
            event.put("userId", uid);
            event.put("tripId", tripId != null ? tripId : "");
            event.put("triggerType", riskTrigger != null ? riskTrigger : "MANUAL_SOS");
            event.put("outcome", "CONFIRMED_ALERT");
            event.put("lat", lat);
            event.put("lng", lng);
            event.put("mapsUrl", mapsUrl);
            event.put("timestamp", FieldValue.serverTimestamp());
            FirebaseFirestore.getInstance().collection("risk_events").add(event);
        }

        Intent intent = new Intent(this, SOSService.class);
        intent.setAction(SOSService.ACTION_TRIGGER_SOS);
        startService(intent);

        Toast.makeText(this, "Emergency Alerts Dispatched!", Toast.LENGTH_LONG).show();
        finish();
    }

    private void cancelSos() {
        if (timer != null) {
            timer.cancel();
        }

        if (riskTrigger != null) {
            MapFragment.falseAlarmCountInTrip++;
            String uid = FirebaseAuth.getInstance().getUid();
            if (uid != null) {
                Map<String, Object> event = new HashMap<>();
                event.put("userId", uid);
                event.put("tripId", tripId != null ? tripId : "");
                event.put("triggerType", riskTrigger);
                event.put("outcome", "FALSE_POSITIVE");
                event.put("lat", lat);
                event.put("lng", lng);
                event.put("mapsUrl", "https://maps.google.com/?q=" + lat + "," + lng);
                event.put("timestamp", FieldValue.serverTimestamp());
                FirebaseFirestore.getInstance().collection("risk_events").add(event);
            }
            Toast.makeText(this, "Alert dismissed — threshold raised for this trip!", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "SOS Alert Cancelled", Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    private void vibrate(long durationMs) {
        Vibrator vib = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (vib != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vib.vibrate(durationMs);
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (timer != null) {
            timer.cancel();
        }
    }
}
