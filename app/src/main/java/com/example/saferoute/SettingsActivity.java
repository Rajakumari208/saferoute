package com.example.saferoute;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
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
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

public class SettingsActivity extends AppCompatActivity {

    private static final String TAG = "SettingsActivity";

    private EditText etName, etPhone;
    private TextView tvEmail;
    private ImageView ivProfilePhoto;
    private ProgressBar pbUpload;
    private SwitchMaterial switchNotifications, switchTtsAlerts;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;
    private SharedPreferences prefs;
    private Uri tempPhotoUri;
    private TopHeaderBinder.HeaderRegistration headerListener;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickMediaLauncher = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(),
            uri -> {
                if (uri != null) {
                    saveProfileImageLocally(uri);
                }
            }
    );

    private final ActivityResultLauncher<Uri> takePictureLauncher = registerForActivityResult(
            new ActivityResultContracts.TakePicture(),
            success -> {
                if (success && tempPhotoUri != null) {
                    saveProfileImageLocally(tempPhotoUri);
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
                    Toast.makeText(this, "Permissions denied for photo update.", Toast.LENGTH_SHORT).show();
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_settings);

        EdgeToEdgeHelper.applyTopInset(findViewById(R.id.topHeaderLayout));
        EdgeToEdgeHelper.applyBottomInset(findViewById(R.id.settingsScrollContent));

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        prefs = getSharedPreferences(Constants.PREF_NAME, MODE_PRIVATE);

        bindUI();
        loadUserProfile();
        setupPreferencesAndActions();

        AccessibilityStyleHelper.apply(this);
    }

    private void bindUI() {
        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerListener = TopHeaderBinder.bind(this, topHeader, "Settings", false);
            View bell = topHeader.findViewById(R.id.notificationBellContainer);
            if (bell != null) bell.setVisibility(View.GONE);
            View greeting = topHeader.findViewById(R.id.headerTextContainer);
            if (greeting != null) greeting.setVisibility(View.GONE);
        }

        etName = findViewById(R.id.etSettingsName);
        etPhone = findViewById(R.id.etSettingsPhone);
        tvEmail = findViewById(R.id.tvSettingsEmail);
        ivProfilePhoto = findViewById(R.id.ivSettingsProfilePhoto);
        pbUpload = findViewById(R.id.pbSettingsUpload);
        switchNotifications = findViewById(R.id.switchSettingsNotifications);
        switchTtsAlerts = findViewById(R.id.switchSettingsTtsAlerts);

        View avatarContainer = findViewById(R.id.avatarSettingsContainer);
        if (avatarContainer != null) {
            avatarContainer.setOnClickListener(v -> checkPermissionsAndShowPhotoDialog());
        }

        View btnSave = findViewById(R.id.btnSaveSettingsProfile);
        if (btnSave != null) {
            btnSave.setOnClickListener(v -> saveProfileChanges());
        }
    }

    private void loadUserProfile() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser != null) {
            String email = currentUser.getEmail();
            if (tvEmail != null) tvEmail.setText(email != null ? email : "No email logged");

            String uid = currentUser.getUid();
            db.collection("Users").document(uid).addSnapshotListener((doc, err) -> {
                if (err != null || doc == null || !doc.exists()) return;

                String name = doc.getString("name");
                String phone = doc.getString("phone");
                String photoUri = doc.getString("photoUri");
                if (photoUri == null || photoUri.isEmpty()) photoUri = doc.getString("profileImageUrl");

                if (etName != null && !etName.hasFocus() && name != null) {
                    etName.setText(name);
                }
                if (etPhone != null && !etPhone.hasFocus() && phone != null) {
                    etPhone.setText(phone);
                }

                if (ivProfilePhoto != null) {
                    if (photoUri != null && !photoUri.isEmpty()) {
                        Object loadTarget = photoUri.startsWith("/") ? new File(photoUri) : photoUri;
                        Glide.with(SettingsActivity.this)
                                .load(loadTarget)
                                .placeholder(R.drawable.outline_account_child_24)
                                .circleCrop()
                                .into(ivProfilePhoto);
                    } else {
                        ivProfilePhoto.setImageResource(R.drawable.outline_account_child_24);
                    }
                }
            });
        } else {
            if (tvEmail != null) tvEmail.setText("Not logged in");
        }
    }

    private void saveProfileChanges() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(this, "User not logged in", Toast.LENGTH_SHORT).show();
            return;
        }

        String name = etName != null ? etName.getText().toString().trim() : "";
        String phone = etPhone != null ? etPhone.getText().toString().trim() : "";

        if (TextUtils.isEmpty(name)) {
            if (etName != null) etName.setError("Name required");
            return;
        }

        Map<String, Object> updates = new HashMap<>();
        updates.put("name", name);
        updates.put("phone", phone);

        prefs.edit()
                .putString("user_name", name)
                .putString("user_phone", phone)
                .apply();

        db.collection("Users").document(currentUser.getUid())
                .update(updates)
                .addOnSuccessListener(aVoid -> {
                    Toast.makeText(SettingsActivity.this, "Profile updated successfully!", Toast.LENGTH_SHORT).show();
                    TopHeaderBinder.clearCache();
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(SettingsActivity.this, "Failed to update profile: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void setupPreferencesAndActions() {
        if (switchNotifications != null) {
            switchNotifications.setChecked(prefs.getBoolean("notificationsEnabled", true));
            switchNotifications.setOnCheckedChangeListener((v, isChecked) -> {
                prefs.edit().putBoolean("notificationsEnabled", isChecked).apply();
            });
        }

        if (switchTtsAlerts != null) {
            switchTtsAlerts.setChecked(prefs.getBoolean("ttsAlertsEnabled", true));
            switchTtsAlerts.setOnCheckedChangeListener((v, isChecked) -> {
                prefs.edit().putBoolean("ttsAlertsEnabled", isChecked).apply();
            });
        }

        SwitchMaterial switchAutoCheckIn = findViewById(R.id.switchAutoCheckIn);
        if (switchAutoCheckIn != null) {
            switchAutoCheckIn.setChecked(prefs.getBoolean("pref_auto_checkin_enabled", true));
            switchAutoCheckIn.setOnCheckedChangeListener((v, isChecked) -> {
                prefs.edit().putBoolean("pref_auto_checkin_enabled", isChecked).apply();
            });
        }

        View btnAutoCheckInContainer = findViewById(R.id.btnSettingsAutoCheckInContainer);
        if (btnAutoCheckInContainer != null) {
            btnAutoCheckInContainer.setOnClickListener(v -> {
                int currentInterval = prefs.getInt("pref_checkin_interval_mins", 10);
                String[] options = new String[]{"1 min (⚡ Demo Mode)", "5 mins", "10 mins (Default)", "15 mins"};
                int selectedIdx = 2;
                if (currentInterval == 1) selectedIdx = 0;
                else if (currentInterval == 5) selectedIdx = 1;
                else if (currentInterval == 15) selectedIdx = 3;

                new MaterialAlertDialogBuilder(SettingsActivity.this)
                        .setTitle("Check-In Silence Interval")
                        .setSingleChoiceItems(options, selectedIdx, (dialog, which) -> {
                            int mins = 10;
                            if (which == 0) mins = 1;
                            else if (which == 1) mins = 5;
                            else if (which == 3) mins = 15;

                            prefs.edit().putInt("pref_checkin_interval_mins", mins).apply();
                            Toast.makeText(SettingsActivity.this, "Check-in interval set to " + options[which], Toast.LENGTH_SHORT).show();
                            dialog.dismiss();
                        })
                        .setNegativeButton("CANCEL", null)
                        .show();
            });
        }

        SwitchMaterial switchDiscoverable = findViewById(R.id.switchDiscoverableByContacts);
        if (switchDiscoverable != null) {
            switchDiscoverable.setChecked(prefs.getBoolean("discoverableByContacts", false));
            switchDiscoverable.setOnCheckedChangeListener((v, isChecked) -> {
                prefs.edit().putBoolean("discoverableByContacts", isChecked).apply();
                FirebaseUser user = mAuth.getCurrentUser();
                if (user == null) return;
                String uid = user.getUid();
                String rawPhone = etPhone != null ? etPhone.getText().toString().trim() : prefs.getString("user_phone", "");
                String normalized = PhoneHashUtils.normalizePhoneNumber(rawPhone);
                String hash = PhoneHashUtils.sha256(normalized);

                if (isChecked) {
                    if (!hash.isEmpty()) {
                        Map<String, Object> docData = new HashMap<>();
                        docData.put("uid", uid);
                        docData.put("phoneHash", hash);
                        docData.put("updatedAt", com.google.firebase.firestore.FieldValue.serverTimestamp());
                        db.collection("userPhoneHashes").document(hash).set(docData)
                                .addOnSuccessListener(aVoid -> Toast.makeText(SettingsActivity.this, "Discoverability enabled ✓", Toast.LENGTH_SHORT).show());
                    } else {
                        Toast.makeText(SettingsActivity.this, "Please enter a valid phone number first", Toast.LENGTH_SHORT).show();
                    }
                } else {
                    if (!hash.isEmpty()) {
                        db.collection("userPhoneHashes").document(hash).delete()
                                .addOnSuccessListener(aVoid -> Toast.makeText(SettingsActivity.this, "Discoverability disabled", Toast.LENGTH_SHORT).show());
                    }
                }
            });
        }

        View btnCircleConnections = findViewById(R.id.btnSettingsCircleConnections);
        if (btnCircleConnections != null) {
            btnCircleConnections.setOnClickListener(v -> startActivity(new Intent(this, CircleConnectionsActivity.class)));
        }

        View btnEmergencyContacts = findViewById(R.id.btnSettingsEmergencyContacts);
        if (btnEmergencyContacts != null) {
            btnEmergencyContacts.setOnClickListener(v -> startActivity(new Intent(this, EmergencyContactsActivity.class)));
        }

        View btnPermissions = findViewById(R.id.btnSettingsPermissionsShortcut);
        if (btnPermissions != null) {
            btnPermissions.setOnClickListener(v -> {
                Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                Uri uri = Uri.fromParts("package", getPackageName(), null);
                intent.setData(uri);
                startActivity(intent);
            });
        }

        View btnLogout = findViewById(R.id.btnSettingsLogout);
        if (btnLogout != null) {
            btnLogout.setOnClickListener(v -> {
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Log Out")
                        .setMessage("Are you sure you want to log out of SafeRoute?")
                        .setPositiveButton("LOG OUT", (dialog, which) -> {
                            mAuth.signOut();
                            Intent intent = new Intent(SettingsActivity.this, LoginActivity.class);
                            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(intent);
                            finish();
                        })
                        .setNegativeButton("CANCEL", null)
                        .show();
            });
        }
    }

    private void checkPermissionsAndShowPhotoDialog() {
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
                .setTitle("Change Profile Picture")
                .setItems(new CharSequence[]{"Take Photo", "Choose from Gallery"}, (dialog, which) -> {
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
            Log.e(TAG, "Error creating temp camera photo file", e);
            Toast.makeText(this, "Unable to launch camera", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveProfileImageLocally(Uri uri) {
        if (uri == null) return;
        FirebaseUser user = mAuth.getCurrentUser();
        if (user == null) return;

        if (pbUpload != null) pbUpload.setVisibility(View.VISIBLE);
        if (ivProfilePhoto != null) ivProfilePhoto.setAlpha(0.5f);

        File avatarFile = new File(getFilesDir(), "user_profile_avatar.jpg");
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(avatarFile)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }

            String path = avatarFile.getAbsolutePath();
            prefs.edit().putString("profilePhotoPath", path).apply();

            db.collection("Users").document(user.getUid()).update("photoUri", path);

            if (pbUpload != null) pbUpload.setVisibility(View.GONE);
            if (ivProfilePhoto != null) {
                ivProfilePhoto.setAlpha(1.0f);
                Glide.with(this).load(avatarFile).circleCrop().into(ivProfilePhoto);
            }

            Toast.makeText(this, "Profile picture updated!", Toast.LENGTH_SHORT).show();
            TopHeaderBinder.clearCache();
        } catch (Exception e) {
            if (pbUpload != null) pbUpload.setVisibility(View.GONE);
            if (ivProfilePhoto != null) ivProfilePhoto.setAlpha(1.0f);
            Log.e(TAG, "Failed to save profile picture", e);
            Toast.makeText(this, "Failed to update profile picture", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TopHeaderBinder.unbind(headerListener);
    }
}
