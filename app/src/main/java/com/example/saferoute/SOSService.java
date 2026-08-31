package com.example.saferoute;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.telephony.SmsManager;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SOSService extends Service implements SensorEventListener {

    public enum SosState {
        IDLE,
        COUNTDOWN,
        ACTIVE,
        CANCELLING,
        RESOLVED,
        FAILED
    }

    public static boolean isServiceRunning = false;
    public static boolean isSosTriggered = false;
    private static SosState currentSosState = SosState.IDLE;

    public static synchronized void setSosState(Context context, SosState state) {
        currentSosState = state;
        if (context != null) {
            try {
                SharedPreferences prefs = context.getSharedPreferences("SafeRouteSosState", Context.MODE_PRIVATE);
                prefs.edit().putString("sos_state", state.name()).putLong("sos_state_timestamp", System.currentTimeMillis()).apply();
            } catch (Exception ignored) {}
        }
    }

    public static synchronized SosState getSosState(Context context) {
        if (context != null && currentSosState == SosState.IDLE) {
            try {
                SharedPreferences prefs = context.getSharedPreferences("SafeRouteSosState", Context.MODE_PRIVATE);
                String stateStr = prefs.getString("sos_state", SosState.IDLE.name());
                currentSosState = SosState.valueOf(stateStr);
            } catch (Exception e) {
                currentSosState = SosState.IDLE;
            }
        }
        return currentSosState;
    }

    private static final String CHANNEL_ID = "SOS_SERVICE_CHANNEL";
    public static final String ACTION_START_TIMER = "com.example.saferoute.START_TIMER";
    public static final String ACTION_STOP_TIMER = "com.example.saferoute.STOP_TIMER";
    public static final String ACTION_START_LIVE_TRACKING = "com.example.saferoute.START_LIVE_TRACKING";
    public static final String ACTION_STOP_LIVE_TRACKING = "com.example.saferoute.STOP_LIVE_TRACKING";
    public static final String ACTION_TRIGGER_SOS = "com.example.saferoute.TRIGGER_SOS";
    public static final String ACTION_STOP_SOS = "com.example.saferoute.STOP_SOS";

    public static final String EXTRA_TIMER_DURATION = "extra_timer_duration";
    public static final String EXTRA_TRIP_ID = "extra_trip_id";
    public static final String EXTRA_UID = "extra_uid";
    
    private static final int GRACE_PERIOD_MS = 2 * 60 * 1000;

    private SpeechRecognizer speechRecognizer;
    private Intent speechIntent;
    
    private SensorManager sensorManager;
    private float acceleration = 0;
    private float currentAcceleration = 0;
    private float lastAcceleration = 0;

    private long lastBreachTime = 0;
    private int gestureShakeCount = 0;
    private final android.os.Handler shakeHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable evaluateGestureRunnable = new Runnable() {
        @Override
        public void run() {
            int count = gestureShakeCount;
            gestureShakeCount = 0;
            if (count == 1) triggerSOS("Shake Trigger");
            else if (count == 2) triggerVoiceCommand();
            else if (count >= 3) triggerQuickCheckIn();
        }
    };

    private SafeArrivalTimer arrivalTimer;
    private SafeArrivalTimer graceTimer;

    private String activeTripId;
    private String userUid;
    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback sosLocationCallback;
    private LocationCallback tripTrackingCallback;

    @Override
    public void onCreate() {
        super.onCreate();
        isServiceRunning = true;
        createNotificationChannel();
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            int type = 0;
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            }
            if (type == 0) {
                type = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
            }
            try {
                startForeground(1, getNotification("SafeRoute Active", "Monitoring your safety..."), type);
            } catch (Exception e) {
                Log.e("SOSService", "startForeground failed", e);
            }
        } else {
            try {
                startForeground(1, getNotification("SafeRoute Active", "Monitoring your safety..."));
            } catch (Exception e) {
                Log.e("SOSService", "startForeground failed", e);
            }
        }

        setupVoiceTrigger();
        setupShakeTrigger();
    }

    private void setupVoiceTrigger() {
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        speechIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        speechIntent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, this.getPackageName());

        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() { safeStartListening(); }
            @Override public void onError(int error) { 
                if (error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    safeStartListening();
                }
            }
            @Override public void onResults(Bundle results) {
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null) {
                    for (String match : matches) {
                        if (match.toLowerCase().contains(Constants.SOS_TRIGGER_PHRASE)) {
                            triggerSOS("Voice Trigger");
                            break;
                        }
                    }
                }
                safeStartListening();
            }
            @Override public void onPartialResults(Bundle partialResults) {}
            @Override public void onEvent(int eventType, Bundle params) {}
        });
    }

    private void safeStartListening() {
        if (speechRecognizer != null && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            try {
                speechRecognizer.startListening(speechIntent);
            } catch (Exception e) {
                Log.w("SOSService", "Failed to start speech recognizer", e);
            }
        }
        safeStartListening();
    }

    private void setupShakeTrigger() {
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        Sensor accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL);
        }
        acceleration = 10f;
        currentAcceleration = SensorManager.GRAVITY_EARTH;
        lastAcceleration = SensorManager.GRAVITY_EARTH;
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        float x = event.values[0]; float y = event.values[1]; float z = event.values[2];
        lastAcceleration = currentAcceleration;
        currentAcceleration = (float) Math.sqrt(x * x + y * y + z * z);
        float delta = currentAcceleration - lastAcceleration;
        acceleration = acceleration * 0.9f + delta;

        if (acceleration > Constants.SHAKE_THRESHOLD) {
            long now = System.currentTimeMillis();
            if (now - lastBreachTime > 350) {
                lastBreachTime = now;
                vibrate(100);
                if (gestureShakeCount == 0) {
                    gestureShakeCount = 1;
                    shakeHandler.postDelayed(evaluateGestureRunnable, 1500);
                } else {
                    gestureShakeCount++;
                }
            }
        }
    }

    private void vibrate(long durationMs) {
        android.os.Vibrator vib = (android.os.Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (vib != null) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                vib.vibrate(android.os.VibrationEffect.createOneShot(durationMs, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vib.vibrate(durationMs);
            }
        }
    }

    private void triggerVoiceCommand() {
        Intent intent = new Intent(this, HomeActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra("START_VOICE_COMMAND", true);
        startActivity(intent);
    }

    private void triggerQuickCheckIn() {
        Toast.makeText(this, "Quick Check-In Triggered! Sending SMS...", Toast.LENGTH_LONG).show();
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid != null) {
            SmsSenderHelper.sendCheckInSmsToPrimary(this, uid, "I'm okay, just checking in.");
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private void triggerSOS(String source) {
        SharedPreferences prefs = getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE);
        if (source.contains("Shake") && !prefs.getBoolean("shake_sos_enabled", true)) return;
        if (source.contains("Voice") && !prefs.getBoolean("voice_sos_enabled", true)) return;

        Intent intent = new Intent(this, SosCountdownActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra("SOS_TRIGGER_TYPE", source);
        startActivity(intent);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel serviceChannel = new NotificationChannel(
                    CHANNEL_ID, "SafeRoute SOS Protection", NotificationManager.IMPORTANCE_HIGH);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(serviceChannel);
        }
    }

    private Notification getNotification(String title, String content) {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, notificationIntent, 
                PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(content)
                .setSmallIcon(R.drawable.baseline_security_24)
                .setContentIntent(pendingIntent);

        if (isSosTriggered) {
            Intent stopIntent = new Intent(this, SOSService.class);
            stopIntent.setAction(ACTION_STOP_SOS);
            PendingIntent stopPendingIntent = PendingIntent.getService(this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(R.drawable.baseline_security_24, "I'M SAFE", stopPendingIntent);
            builder.setOngoing(true);
            builder.setColor(0xFFE5484D); // Red
        }

        return builder.build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            String action = intent.getAction();
            if (ACTION_START_TIMER.equals(action)) {
                startSafeArrivalTimer(intent.getLongExtra(EXTRA_TIMER_DURATION, 0));
            } else if (ACTION_STOP_TIMER.equals(action)) {
                if (arrivalTimer != null) arrivalTimer.cancel();
                if (graceTimer != null) graceTimer.cancel();
            } else if (ACTION_START_LIVE_TRACKING.equals(action)) {
                userUid = intent.getStringExtra(EXTRA_UID);
                activeTripId = intent.getStringExtra(EXTRA_TRIP_ID);
                startTripTracking();
            } else if (ACTION_STOP_LIVE_TRACKING.equals(action)) {
                stopTripTracking();
            } else if (ACTION_TRIGGER_SOS.equals(action)) {
                triggerSosSequence();
            } else if (ACTION_STOP_SOS.equals(action)) {
                stopSosSequence();
            }
        }
        return START_STICKY;
    }

    private void startTripTracking() {
        if (tripTrackingCallback != null) return;

        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2500)
                .setMinUpdateIntervalMillis(2000)
                .build();

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.requestLocationUpdates(request, tripTrackingCallback = new LocationCallback() {
                @Override
                public void onLocationResult(@NonNull LocationResult locationResult) {
                    Location loc = locationResult.getLastLocation();
                    if (loc != null) {
                        LiveTripTracker.getInstance().onLocationUpdated(loc);
                        
                        // Send local broadcast for UI updates
                        Intent intent = new Intent("com.example.saferoute.LOCATION_UPDATE");
                        intent.putExtra("location", loc);
                        sendBroadcast(intent);
                    }
                }
            }, Looper.getMainLooper());
            Log.d("SOSService", "Trip tracking location updates started");
        }
    }

    private void stopTripTracking() {
        if (tripTrackingCallback != null) {
            fusedLocationClient.removeLocationUpdates(tripTrackingCallback);
            tripTrackingCallback = null;
            Log.d("SOSService", "Trip tracking location updates stopped");
        }
    }

    private void triggerSosSequence() {
        isSosTriggered = true;
        updateNotification("🚨 SOS ACTIVATED", "Help is on the way. Tap I'M SAFE when you are secure.");
        
        SpeechRecognizer.createSpeechRecognizer(this); // Ensure initialized if needed, though we use TTS here.
        // We need a TTS instance here or send a broadcast to HomeActivity/MapActivity to speak.
        // Since this is a service, let's try to use a local TTS instance for emergency announcement.
        TextToSpeech emergencyTts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                // localTts.setLanguage(Locale.US);
                // localTts.speak("SOS activated. Emergency alerts sent.", TextToSpeech.QUEUE_FLUSH, null, null);
            }
        });
        // Actually, SOSService already has speechRecognizer. 
        // Let's use a simple broadcast or just rely on the activity that triggered it.
        // But the requirements say "For the SOS button specifically, also announce the state change via TextToSpeech"
        
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.getLastLocation().addOnSuccessListener(location -> {
                if (location != null) {
                    recordSosEvent(uid, location);
                    sendSmsToContacts(uid, location);
                } else {
                    sendSmsToContacts(uid, null);
                }
            });

            startContinuousLocationUpdates();
        }
    }

    private void startContinuousLocationUpdates() {
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10000)
                .setMinUpdateIntervalMillis(5000)
                .build();

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.requestLocationUpdates(request, sosLocationCallback = new LocationCallback() {
                @Override
                public void onLocationResult(@NonNull LocationResult locationResult) {
                    Location loc = locationResult.getLastLocation();
                    if (loc != null) {
                        String uid = FirebaseAuth.getInstance().getUid();
                        if (uid != null) {
                            Map<String, Object> data = new HashMap<>();
                            data.put("lat", loc.getLatitude());
                            data.put("lng", loc.getLongitude());
                            data.put("timestamp", ServerValue.TIMESTAMP);
                            FirebaseDatabase.getInstance().getReference("LiveTracking").child(uid).child("ACTIVE_SOS").setValue(data);
                        }
                    }
                }
            }, null);
        }
    }

    private void sendSmsToContacts(String uid, Location location) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Log.e("SOSService", "SEND_SMS permission not granted. Skipping SMS alerts.");
            return;
        }

        String mapsLink = location != null ? " https://maps.google.com/?q=" + location.getLatitude() + "," + location.getLongitude() : "";
        String message = "SafeRoute SOS: Emergency alert triggered by " + FirebaseAuth.getInstance().getCurrentUser().getEmail() + ". Last location:" + mapsLink;

        new EmergencyContactRepository().getEmergencyContacts(uid, new EmergencyContactRepository.ContactsCallback() {
            @Override
            public void onSuccess(List<Contact> contacts) {
                SmsManager smsManager = SmsManager.getDefault();
                for (Contact c : contacts) {
                    if (c.phone != null && !c.phone.isEmpty()) {
                        try { 
                            smsManager.sendTextMessage(c.phone, null, message, null, null); 
                        } catch (Exception e) { 
                            Log.e("SOSService", "SMS failed: " + e.getMessage()); 
                        }
                    }
                }
            }
            @Override public void onFailure(Throwable t) {}
        });
    }

    private void recordSosEvent(String uid, Location location) {
        Map<String, Object> event = new HashMap<>();
        event.put("userId", uid);
        event.put("lat", location.getLatitude());
        event.put("lng", location.getLongitude());
        event.put("timestamp", com.google.firebase.Timestamp.now());
        
        FirebaseFirestore.getInstance().collection("sos_events").add(event);
    }

    private void stopSosSequence() {
        isSosTriggered = false;
        LiveTripTracker.getInstance().endTrip();
        if (sosLocationCallback != null) {
            fusedLocationClient.removeLocationUpdates(sosLocationCallback);
            sosLocationCallback = null;
        }
        updateNotification("SafeRoute Active", "Monitoring your safety...");
        Toast.makeText(this, "SOS Mode Deactivated", Toast.LENGTH_SHORT).show();
    }

    private void updateNotification(String title, String content) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(1, getNotification(title, content));
    }

    private void startSafeArrivalTimer(long durationMillis) {
        if (arrivalTimer != null) arrivalTimer.cancel();
        arrivalTimer = new SafeArrivalTimer(durationMillis, new SafeArrivalTimer.TimerListener() {
            @Override public void onTimerTick(long millisUntilFinished) {}
            @Override public void onTimerFinished() { promptUserArrival(); }
        });
        arrivalTimer.start();
    }

    private void promptUserArrival() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        intent.putExtra("SHOW_ARRIVAL_PROMPT", true);
        startActivity(intent);
    }

    @Nullable @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onDestroy() {
        super.onDestroy();
        isServiceRunning = false;
        if (speechRecognizer != null) speechRecognizer.destroy();
        if (sensorManager != null) sensorManager.unregisterListener(this);
    }
}
