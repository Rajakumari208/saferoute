package com.example.saferoute;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.bumptech.glide.Glide;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

public class ProfileActivity extends AppCompatActivity {

    private static final String TAG = "ProfileActivity";
    private TextView tvName, tvEmail;
    private ImageView ivProfileImage;
    private ProgressBar pbProfileUpload;
    private SwitchMaterial switchShowProfilePicture, switchCommunityAlerts, switchNotifications, 
            switchHapticFeedback, switchShakeSOS, switchVoiceSOS, switchHighContrast;
    private SafetyTrendChartView chartView;
    private TextView tvCurrentTrendScore, tvWeeklySummary;

    private FirebaseAuth mAuth;
    private SharedPreferences prefs;
    private Uri tempPhotoUri;
    private TopHeaderBinder.HeaderRegistration headerListener;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickMediaLauncher = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(),
            uri -> {
                if (uri != null) {
                    uploadProfileImage(uri);
                } else {
                    Log.d(TAG, "No media selected");
                }
            }
    );

    private final ActivityResultLauncher<Uri> takePictureLauncher = registerForActivityResult(
            new ActivityResultContracts.TakePicture(),
            success -> {
                if (success && tempPhotoUri != null) {
                    uploadProfileImage(tempPhotoUri);
                } else {
                    Log.d(TAG, "Camera capture failed or cancelled");
                }
            }
    );

    private final ActivityResultLauncher<String[]> requestPermissionsLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(),
            result -> {
                boolean cameraGranted = Boolean.TRUE.equals(result.get(Manifest.permission.CAMERA));
                boolean storageGranted = true;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    storageGranted = Boolean.TRUE.equals(result.get(Manifest.permission.READ_MEDIA_IMAGES));
                } else {
                    storageGranted = Boolean.TRUE.equals(result.get(Manifest.permission.READ_EXTERNAL_STORAGE));
                }

                if (cameraGranted && storageGranted) {
                    showImageSourceDialog();
                } else {
                    Toast.makeText(this, "Permissions denied. Cannot update profile picture.", Toast.LENGTH_LONG).show();
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_profile);

        EdgeToEdgeHelper.applyTopInset(findViewById(R.id.topHeaderLayout));
        EdgeToEdgeHelper.applyBottomInset(findViewById(R.id.profileScrollInner));

        mAuth = FirebaseAuth.getInstance();
        prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE);

        bindUI();
        setupControls();
        loadUserData();
        loadTrendData();

        View btnSignOut = findViewById(R.id.btnSignOut);
        if (btnSignOut != null) {
            btnSignOut.setOnClickListener(v -> {
                mAuth.signOut();
                Intent intent = new Intent(ProfileActivity.this, LoginActivity.class);
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(intent);
                finish();
            });
        }
        
        AccessibilityStyleHelper.apply(this);
    }

    private void bindUI() {
        tvName = findViewById(R.id.tvProfileName);
        tvEmail = findViewById(R.id.tvProfileEmail);
        ivProfileImage = findViewById(R.id.ivProfileImage);
        pbProfileUpload = findViewById(R.id.pbProfileUpload);

        switchShowProfilePicture = findViewById(R.id.switchShowProfilePicture);
        switchCommunityAlerts = findViewById(R.id.switchCommunityAlerts);
        switchNotifications = findViewById(R.id.switchNotifications);
        switchHapticFeedback = findViewById(R.id.switchHapticFeedback);
        switchShakeSOS = findViewById(R.id.switchShakeSOS);
        switchVoiceSOS = findViewById(R.id.switchVoiceSOS);
        switchHighContrast = findViewById(R.id.switchHighContrast);
        chartView = findViewById(R.id.chartView);
        tvCurrentTrendScore = findViewById(R.id.tvCurrentTrendScore);
        tvWeeklySummary = findViewById(R.id.tvWeeklySummary);

        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerListener = TopHeaderBinder.bind(this, topHeader, "Settings", false);
        }

        View btnEdit = findViewById(R.id.btnEditProfile);
        if (btnEdit != null) {
            btnEdit.setOnClickListener(v -> checkPermissionsAndShowDialog());
        }
        
        View btnManageContacts = findViewById(R.id.btnManageContacts);
        if (btnManageContacts != null) {
            btnManageContacts.setOnClickListener(v -> startActivity(new Intent(this, EmergencyContactsActivity.class)));
        }
    }

    private void checkPermissionsAndShowDialog() {
        String[] permissions;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions = new String[]{Manifest.permission.CAMERA, Manifest.permission.READ_MEDIA_IMAGES};
        } else {
            permissions = new String[]{Manifest.permission.CAMERA, Manifest.permission.READ_EXTERNAL_STORAGE};
        }

        boolean allGranted = true;
        for (String p : permissions) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                allGranted = false;
                break;
            }
        }

        if (allGranted) {
            showImageSourceDialog();
        } else {
            requestPermissionsLauncher.launch(permissions);
        }
    }

    private void showImageSourceDialog() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Update Profile Picture")
                .setItems(new CharSequence[]{"Camera", "Gallery"}, (dialog, which) -> {
                    if (which == 0) {
                        launchCamera();
                    } else {
                        pickMediaLauncher.launch(new PickVisualMediaRequest.Builder()
                                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                                .build());
                    }
                })
                .show();
    }

    private void launchCamera() {
        try {
            File photoFile = File.createTempFile("profile_", ".jpg", getExternalCacheDir());
            tempPhotoUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", photoFile);
            takePictureLauncher.launch(tempPhotoUri);
        } catch (IOException e) {
            Log.e(TAG, "Error creating temp file for camera", e);
            Toast.makeText(this, "Camera error occurred", Toast.LENGTH_SHORT).show();
        }
    }

    private void setupControls() {
        if (switchShowProfilePicture != null) {
            switchShowProfilePicture.setChecked(prefs.getBoolean("showProfilePicture", true));
            switchShowProfilePicture.setOnCheckedChangeListener((v, isChecked) -> {
                prefs.edit().putBoolean("showProfilePicture", isChecked).apply();
                loadUserData();
                TopHeaderBinder.clearCache();
            });
        }
        
        if (switchCommunityAlerts != null) {
            switchCommunityAlerts.setChecked(prefs.getBoolean(Constants.KEY_COMMUNITY_ALERTS, true));
            switchCommunityAlerts.setOnCheckedChangeListener((v, isChecked) -> prefs.edit().putBoolean(Constants.KEY_COMMUNITY_ALERTS, isChecked).apply());
        }
        
        if (switchNotifications != null) {
            switchNotifications.setChecked(prefs.getBoolean("notificationsEnabled", true));
            switchNotifications.setOnCheckedChangeListener((v, isChecked) -> prefs.edit().putBoolean("notificationsEnabled", isChecked).apply());
        }
        
        if (switchHapticFeedback != null) {
            switchHapticFeedback.setChecked(prefs.getBoolean("hapticFeedbackEnabled", true));
            switchHapticFeedback.setOnCheckedChangeListener((v, isChecked) -> prefs.edit().putBoolean("hapticFeedbackEnabled", isChecked).apply());
        }
        
        if (switchShakeSOS != null) {
            switchShakeSOS.setChecked(prefs.getBoolean(Constants.KEY_SHAKE_SOS, true));
            switchShakeSOS.setOnCheckedChangeListener((v, isChecked) -> prefs.edit().putBoolean(Constants.KEY_SHAKE_SOS, isChecked).apply());
        }
        
        if (switchVoiceSOS != null) {
            switchVoiceSOS.setChecked(prefs.getBoolean(Constants.KEY_VOICE_SOS, true));
            switchVoiceSOS.setOnCheckedChangeListener((v, isChecked) -> prefs.edit().putBoolean(Constants.KEY_VOICE_SOS, isChecked).apply());
        }
        
        if (switchHighContrast != null) {
            switchHighContrast.setChecked(prefs.getBoolean(Constants.KEY_HIGH_CONTRAST, false));
            switchHighContrast.setOnCheckedChangeListener((v, isChecked) -> {
                prefs.edit().putBoolean(Constants.KEY_HIGH_CONTRAST, isChecked).apply();
                Toast.makeText(this, "Contrast updated. Please restart.", Toast.LENGTH_SHORT).show();
            });
        }
    }

    private void loadTrendData() {
        SafetyTrendLogger.WeeklyStats stats = SafetyTrendLogger.getWeeklyStats(this);
        if (tvCurrentTrendScore != null) {
            if (stats.totalPoints > 0) {
                tvCurrentTrendScore.setText(String.format(Locale.US, "%.0f%%", stats.currentWeekAvg));
            } else {
                tvCurrentTrendScore.setText("--%");
            }
        }
        
        if (tvWeeklySummary != null) {
            if (stats.totalPoints < 3) {
                tvWeeklySummary.setText("More trips needed for accurate trend");
            } else {
                String direction = stats.percentChange >= 0 ? "up" : "down";
                tvWeeklySummary.setText(String.format(Locale.US, "Safety is %s by %.1f%% this week", direction, Math.abs(stats.percentChange)));
            }
        }
        
        if (chartView != null) {
            chartView.setData(SafetyTrendLogger.getLast7DaysAverages(this));
        }
    }

    private void loadUserData() {
        FirebaseUser user = mAuth.getCurrentUser();
        String email = (user != null && user.getEmail() != null && !user.getEmail().isEmpty()) ? user.getEmail() : prefs.getString("user_email", "rajuuuu@gmail.com");
        String name = prefs.getString("user_name", "Raju");

        if (tvEmail != null) tvEmail.setText(email);
        if (tvName != null) tvName.setText(name);

        if (user != null) {
            FirebaseFirestore.getInstance().collection("Users").document(user.getUid()).addSnapshotListener((doc, err) -> {
                if (err != null) {
                    Log.e(TAG, "Error loading user data", err);
                    return;
                }
                if (doc != null && doc.exists()) {
                    String docName = doc.getString("name");
                    if (docName != null && tvName != null) tvName.setText(docName);
                    
                    String photoUrl = doc.getString("photoUri");
                    if (photoUrl == null || photoUrl.isEmpty()) {
                        photoUrl = doc.getString("profileImageUrl");
                    }
                    if (photoUrl == null || photoUrl.isEmpty()) {
                        photoUrl = prefs.getString("profilePhotoPath", null);
                    }
                    boolean showPic = prefs.getBoolean("showProfilePicture", true);
                    
                    if (ivProfileImage != null) {
                        if (showPic && photoUrl != null && !photoUrl.isEmpty()) {
                            Object loadTarget = photoUrl.startsWith("/") ? new File(photoUrl) : photoUrl;
                            Glide.with(this)
                                    .load(loadTarget)
                                    .placeholder(R.drawable.outline_account_child_24)
                                    .circleCrop()
                                    .into(ivProfileImage);
                        } else {
                            ivProfileImage.setImageResource(R.drawable.outline_account_child_24);
                        }
                    }
                }
            });
        }
    }

    private void uploadProfileImage(Uri uri) {
        if (uri == null) {
            Toast.makeText(this, "No image selected", Toast.LENGTH_SHORT).show();
            Log.e(TAG, "uploadProfileImage: uri is null");
            return;
        }

        FirebaseUser user = mAuth.getCurrentUser();
        if (user == null) {
            Toast.makeText(this, "User not logged in", Toast.LENGTH_SHORT).show();
            return;
        }

        if (pbProfileUpload != null) pbProfileUpload.setVisibility(View.VISIBLE);
        if (ivProfileImage != null) ivProfileImage.setAlpha(0.5f);

        File avatarFile = new File(getFilesDir(), "user_profile_avatar.jpg");
        try (java.io.InputStream in = getContentResolver().openInputStream(uri);
             java.io.OutputStream out = new java.io.FileOutputStream(avatarFile)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }

            String path = avatarFile.getAbsolutePath();
            prefs.edit().putString("profilePhotoPath", path).apply();

            if (user != null) {
                FirebaseFirestore.getInstance().collection("Users").document(user.getUid())
                        .update("photoUri", path);
            }

            if (pbProfileUpload != null) pbProfileUpload.setVisibility(View.GONE);
            if (ivProfileImage != null) ivProfileImage.setAlpha(1.0f);
            Toast.makeText(ProfileActivity.this, "Profile picture updated!", Toast.LENGTH_SHORT).show();
            loadUserData();
            TopHeaderBinder.clearCache();
        } catch (Exception e) {
            if (pbProfileUpload != null) pbProfileUpload.setVisibility(View.GONE);
            if (ivProfileImage != null) ivProfileImage.setAlpha(1.0f);
            Log.e(TAG, "Failed to copy image to local storage", e);
            Toast.makeText(this, "Failed to save profile picture", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TopHeaderBinder.unbind(headerListener);
    }
}
