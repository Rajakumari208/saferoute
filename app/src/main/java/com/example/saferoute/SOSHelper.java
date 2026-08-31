package com.example.saferoute;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Location;
import android.net.Uri;
import android.os.CountDownTimer;
import android.os.Handler;
import android.telephony.SmsManager;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SOSHelper {

    public static void setupSOSButton(Activity activity, View fabSOS) {
        if (fabSOS == null || activity == null) return;

        fabSOS.setOnTouchListener(new View.OnTouchListener() {
            private Handler handler;
            private Runnable runnable;
            private boolean isHolding = false;
            private long startTime = 0;
            private androidx.appcompat.app.AlertDialog holdDialog;
            private com.google.android.material.progressindicator.CircularProgressIndicator holdProgressBar;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(100).start();
                    isHolding = true;
                    startTime = System.currentTimeMillis();
                    showHoldDialog();
                    
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    
                    handler = new Handler();
                    runnable = new Runnable() {
                        @Override
                        public void run() {
                            if (isHolding) {
                                long elapsed = System.currentTimeMillis() - startTime;
                                if (elapsed >= 2000) {
                                    isHolding = false;
                                    if (holdDialog != null) holdDialog.dismiss();
                                    
                                    android.os.Vibrator vib = (android.os.Vibrator) activity.getSystemService(Context.VIBRATOR_SERVICE);
                                    if (vib != null) {
                                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                            vib.vibrate(android.os.VibrationEffect.createOneShot(500, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
                                        } else {
                                            vib.vibrate(500);
                                        }
                                    }
                                    
                                    triggerSOSDirect();
                                } else {
                                    if (elapsed % 200 < 50) {
                                        v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                                    }
                                    if (holdProgressBar != null) {
                                        holdProgressBar.setProgress((int) (elapsed / 20));
                                    }
                                    handler.postDelayed(this, 50);
                                }
                            }
                        }
                    };
                    handler.post(runnable);
                    return true;
                } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start();
                    long duration = System.currentTimeMillis() - startTime;
                    if (isHolding) {
                        isHolding = false;
                        if (handler != null && runnable != null) {
                            handler.removeCallbacks(runnable);
                        }
                        if (holdDialog != null) holdDialog.dismiss();
                        
                        if (duration < 400 && event.getAction() == MotionEvent.ACTION_UP) {
                            triggerSOSAccessibility();
                        }
                    }
                    return true;
                }
                return false;
            }

            private void showHoldDialog() {
                com.google.android.material.progressindicator.CircularProgressIndicator circularProgress = 
                    new com.google.android.material.progressindicator.CircularProgressIndicator(activity);
                circularProgress.setMax(100);
                circularProgress.setProgress(0);
                circularProgress.setTrackCornerRadius(10);
                circularProgress.setIndicatorSize((int) (80 * activity.getResources().getDisplayMetrics().density));
                circularProgress.setTrackThickness((int) (8 * activity.getResources().getDisplayMetrics().density));
                circularProgress.setIndicatorColor(Color.parseColor("#E5484D"));
                
                android.widget.FrameLayout container = new android.widget.FrameLayout(activity);
                android.widget.FrameLayout.LayoutParams params = new android.widget.FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                params.gravity = android.view.Gravity.CENTER;
                params.setMargins(0, 50, 0, 50);
                container.addView(circularProgress, params);

                holdProgressBar = circularProgress;

                holdDialog = new MaterialAlertDialogBuilder(activity)
                        .setTitle("HOLD TO ACTIVATE SOS")
                        .setMessage("Release to cancel...")
                        .setView(container)
                        .setCancelable(false)
                        .create();
                holdDialog.show();
            }

            private void triggerSOSDirect() {
                if (ContextCompat.checkSelfPermission(activity, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(activity, new String[]{Manifest.permission.SEND_SMS}, 300);
                    return;
                }
                sendSosAlerts(activity);
            }

            private void triggerSOSAccessibility() {
                RouteNarrator narrator = new RouteNarrator(activity);
                new Handler().postDelayed(() -> narrator.speakForce("SOS countdown started"), 500);

                Intent intent = new Intent(activity, SosCountdownActivity.class);
                intent.putExtra("SOS_TRIGGER_TYPE", "Manual");
                activity.startActivity(intent);
            }
        });
    }

    public static void startSosProcess(Activity activity) {
        showSosCountdownDialog(activity);
    }

    private static androidx.appcompat.app.AlertDialog sosDialog;
    private static CountDownTimer sosTimer;

    private static void showSosCountdownDialog(Activity activity) {
        final TextView timerText = new TextView(activity);
        timerText.setTextSize(48);
        timerText.setGravity(android.view.Gravity.CENTER);
        timerText.setPadding(0, 50, 0, 50);
        timerText.setTextColor(Color.parseColor("#E5484D"));

        // Add TTS Announcement
        RouteNarrator narrator = new RouteNarrator(activity);
        new Handler().postDelayed(() -> narrator.speakForce("SOS countdown started. Your emergency contacts will be notified in 5 seconds."), 500);

        sosDialog = new MaterialAlertDialogBuilder(activity)
                .setTitle("🚨 SOS COUNTDOWN")
                .setMessage("Sending emergency alerts to your contacts in...")
                .setView(timerText)
                .setCancelable(false)
                .setNegativeButton("CANCEL", (dialog, which) -> {
                    if (sosTimer != null) sosTimer.cancel();
                    narrator.speakForce("SOS cancelled.");
                })
                .create();
        sosDialog.show();

        sosTimer = new CountDownTimer(5000, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                int seconds = (int) ((millisUntilFinished / 1000) + 1);
                timerText.setText(String.valueOf(seconds));
                timerText.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                if (seconds <= 3) {
                    // Beep or speak count for accessibility?
                    // narrator.speak(String.valueOf(seconds));
                }
            }

            @Override
            public void onFinish() {
                if (sosDialog != null && sosDialog.isShowing()) sosDialog.dismiss();
                sendSosAlerts(activity);
            }
        }.start();
    }

    private static int getBatteryLevel(Context context) {
        Intent intent = context.registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (intent == null) return -1;
        int level = intent.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1);
        if (level == -1 || scale == -1) return -1;
        return (int) (((float) level / (float) scale) * 100.0f);
    }

    private static String getNetworkState(Context context) {
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return "Unknown";
        android.net.NetworkInfo activeNetwork = cm.getActiveNetworkInfo();
        if (activeNetwork != null && activeNetwork.isConnectedOrConnecting()) {
            return activeNetwork.getTypeName();
        }
        return "Offline";
    }

    public static void sendSosAlerts(Activity activity) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;

        RouteNarrator narrator = new RouteNarrator(activity);
        narrator.speakForce("Emergency alerts dispatched to your trusted contacts.");

        String tripId = "SOS_" + System.currentTimeMillis();

        if (ActivityCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(activity, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 200);
            return;
        }

        FusedLocationProviderClient fusedLocationClient = LocationServices.getFusedLocationProviderClient(activity);
        fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
            String message;
            String googleMapsLink = "[location unavailable]";
            if (location != null) {
                googleMapsLink = "https://maps.google.com/?q=" + location.getLatitude() + "," + location.getLongitude();
                shareLiveLocation(uid, tripId, location);

                Intent trackingIntent = new Intent(activity, SOSService.class);
                trackingIntent.setAction(SOSService.ACTION_START_LIVE_TRACKING);
                trackingIntent.putExtra(SOSService.EXTRA_TRIP_ID, tripId);
                trackingIntent.putExtra(SOSService.EXTRA_UID, uid);
                activity.startService(trackingIntent);
            }

            // Phase 6 emergency context collection
            int battery = getBatteryLevel(activity);
            String net = getNetworkState(activity);

            message = "SafeRoute SOS:\n" +
                      "An emergency alert was triggered during an active journey.\n\n" +
                      "Current location:\n" + googleMapsLink + "\n\n" +
                      "Diagnostics context:\n" +
                      "• Battery: " + battery + "%\n" +
                      "• Network: " + net + "\n\n" +
                      "Please check that the user is safe.";

            sendAlertsAndShowStatus(activity, uid, message);
        });
    }

    private static void shareLiveLocation(String uid, String tripId, Location location) {
        Map<String, Object> locData = new HashMap<>();
        locData.put("lat", location.getLatitude());
        locData.put("lng", location.getLongitude());
        locData.put("timestamp", ServerValue.TIMESTAMP);

        FirebaseDatabase.getInstance().getReference("LiveTracking").child(uid).child(tripId)
                .setValue(locData);
    }

    private static void sendAlertsAndShowStatus(Activity activity, String uid, String message) {
        new EmergencyContactRepository().getEmergencyContacts(uid, new EmergencyContactRepository.ContactsCallback() {
            @Override
            public void onSuccess(List<Contact> contacts) {
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

                NotificationHelper.postNotification("alert", "🚨 SOS Activated: Emergency alerts dispatched to trusted contacts.");

                if (contacts == null || contacts.isEmpty()) {
                    new MaterialAlertDialogBuilder(activity)
                            .setTitle("🚨 SOS ACTIVATED — NO CONTACTS FOUND")
                            .setMessage("Emergency alert triggered, but you have no emergency contacts saved in SafeRoute.\n\nPlease add trusted contacts or call 911 directly.")
                            .setPositiveButton("➕ ADD CONTACTS", (dialog, which) -> {
                                Intent intent = new Intent(activity, EmergencyContactsActivity.class);
                                activity.startActivity(intent);
                            })
                            .setNegativeButton("🚑 CALL 112 (EMERGENCY)", (dialog, which) -> {
                                Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"));
                                activity.startActivity(dialIntent);
                            })
                            .setNeutralButton("DISMISS", null)
                            .show();
                    return;
                }

                boolean online = SmsSenderHelper.isNetworkAvailable(activity);
                boolean canSendSms = ContextCompat.checkSelfPermission(activity, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED;
                
                SmsManager smsManager = SmsManager.getDefault();
                StringBuilder statusBuilder = new StringBuilder("Alert Send Status:\n\n");

                if (!canSendSms) {
                    statusBuilder.append("⚠️ SMS Permission missing. Could not send texts.\n\n");
                }

                Contact primary = null;
                for (Contact c : contacts) {
                    if (c.isPrimary && primary == null) {
                        primary = c;
                    }
                    if (canSendSms && c.phone != null && !c.phone.trim().isEmpty()) {
                        try {
                            smsManager.sendTextMessage(c.phone, null, message, null, null);
                            statusBuilder.append("• ").append(c.name).append(" (").append(c.phone).append("): ")
                                         .append(online ? "sent ✓" : "queued (offline) ✓").append("\n");
                        } catch (Exception e) {
                            statusBuilder.append("• ").append(c.name != null ? c.name : "Contact").append(": failed ✗\n");
                        }
                    } else if (!canSendSms) {
                         statusBuilder.append("• ").append(c.name).append(": skipped (no permission)\n");
                    }
                }

                final Contact finalPrimary = primary != null ? primary : contacts.get(0);

                MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
                        .setTitle("🚨 SOS ACTIVATED — ALERTS DISPATCHED")
                        .setMessage(statusBuilder.toString())
                        .setPositiveButton("📞 CALL " + (finalPrimary.name != null ? finalPrimary.name.toUpperCase() : "CONTACT"), (dialog, which) -> {
                            if (finalPrimary.phone != null && !finalPrimary.phone.isEmpty()) {
                                Intent callIntent = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + finalPrimary.phone));
                                if (ContextCompat.checkSelfPermission(activity, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                                    activity.startActivity(callIntent);
                                } else {
                                    Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + finalPrimary.phone));
                                    activity.startActivity(dialIntent);
                                }
                            }
                        })
                        .setNegativeButton("🚑 CALL 112", (dialog, which) -> {
                            Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"));
                            activity.startActivity(dialIntent);
                        })
                        .setNeutralButton("CLOSE", null);

                builder.show();
            }

            @Override
            public void onFailure(Throwable t) {
                if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                Toast.makeText(activity, "SOS dispatch error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }
}
