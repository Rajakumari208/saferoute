package com.example.saferoute;

import android.Manifest;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.storage.FirebaseStorage;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;

public class ProfileEditActivity extends AppCompatActivity {

    private static final String TAG = "ProfileEditActivity";
    private EditText etName, etPhone, etEmail;
    private ImageView ivProfilePhoto;
    private FirebaseFirestore db;
    private FirebaseAuth mAuth;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickMediaLauncher = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(),
            uri -> {
                if (uri != null) {
                    saveProfileImageLocally(uri);
                } else {
                    Log.d(TAG, "No image selected");
                    Toast.makeText(this, "No image selected", Toast.LENGTH_SHORT).show();
                }
            }
    );

    private final ActivityResultLauncher<String[]> requestPermissionsLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(),
            result -> {
                boolean storageGranted = true;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    storageGranted = Boolean.TRUE.equals(result.get(Manifest.permission.READ_MEDIA_IMAGES));
                } else {
                    storageGranted = Boolean.TRUE.equals(result.get(Manifest.permission.READ_EXTERNAL_STORAGE));
                }

                if (storageGranted) {
                    launchPicker();
                } else {
                    Toast.makeText(this, "Permission denied to access photo gallery", Toast.LENGTH_LONG).show();
                }
            }
    );

    private void checkPermissionAndLaunchPicker() {
        String permission = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;

        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            launchPicker();
        } else {
            requestPermissionsLauncher.launch(new String[]{permission});
        }
    }

    private void launchPicker() {
        pickMediaLauncher.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile_edit);

        etName = findViewById(R.id.etEditName);
        etEmail = findViewById(R.id.etEditEmail);
        etPhone = findViewById(R.id.etEditPhone);
        ivProfilePhoto = findViewById(R.id.ivEditProfilePhoto);
        View btnChangePhoto = findViewById(R.id.btnChangePhoto);
        Button btnSave = findViewById(R.id.btnSaveProfile);

        db = FirebaseFirestore.getInstance();
        mAuth = FirebaseAuth.getInstance();

        // Bind reusable top header
        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            TopHeaderBinder.bind(this, topHeader, "Edit Profile", false);
            View bell = topHeader.findViewById(R.id.notificationBellContainer);
            if (bell != null) bell.setVisibility(View.GONE);
            View greeting = topHeader.findViewById(R.id.headerTextContainer);
            if (greeting != null) greeting.setVisibility(View.GONE);
        }

        loadCurrentData();

        View avatarContainer = findViewById(R.id.avatarEditContainer);
        if (avatarContainer != null) {
            avatarContainer.setOnClickListener(v -> checkPermissionAndLaunchPicker());
        }
        if (btnChangePhoto != null) {
            btnChangePhoto.setOnClickListener(v -> checkPermissionAndLaunchPicker());
        }
        if (ivProfilePhoto != null) {
            ivProfilePhoto.setOnClickListener(v -> checkPermissionAndLaunchPicker());
        }

        btnSave.setOnClickListener(v -> saveChanges());
        AccessibilityStyleHelper.apply(this);
    }

    private void loadCurrentData() {
        String uid = mAuth.getUid();
        if (uid != null) {
            db.collection("Users").document(uid)
                    .get()
                    .addOnSuccessListener(documentSnapshot -> {
                        if (documentSnapshot.exists()) {
                            if (etName != null) etName.setText(documentSnapshot.getString("name"));
                            if (etPhone != null) etPhone.setText(documentSnapshot.getString("phone"));
                            
                            String emailStr = documentSnapshot.getString("email");
                            if ((emailStr == null || emailStr.isEmpty()) && mAuth.getCurrentUser() != null) {
                                emailStr = mAuth.getCurrentUser().getEmail();
                            }
                            if (etEmail != null && emailStr != null) {
                                etEmail.setText(emailStr);
                            }

                            String photoUri = documentSnapshot.getString("photoUri");
                            if (photoUri != null && !photoUri.isEmpty() && ivProfilePhoto != null) {
                                com.bumptech.glide.Glide.with(ProfileEditActivity.this)
                                        .load(photoUri)
                                        .circleCrop()
                                        .into(ivProfilePhoto);
                            }
                        }
                    });
        }
    }

    private void saveProfileImageLocally(Uri uri) {
        if (uri == null) return;
        String uid = mAuth.getUid();

        File avatarFile = new File(getFilesDir(), "user_profile_avatar.jpg");
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(avatarFile)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }

            String path = avatarFile.getAbsolutePath();
            getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE)
                    .edit().putString("profilePhotoPath", path).apply();

            if (uid != null) {
                db.collection("Users").document(uid).update("photoUri", path);
            }

            if (ivProfilePhoto != null) {
                com.bumptech.glide.Glide.with(ProfileEditActivity.this)
                        .load(avatarFile)
                        .circleCrop()
                        .into(ivProfilePhoto);
            }

            Toast.makeText(ProfileEditActivity.this, "Profile photo updated!", Toast.LENGTH_SHORT).show();
            TopHeaderBinder.clearCache();
        } catch (Exception e) {
            Log.e(TAG, "Failed to save profile image locally", e);
            Toast.makeText(this, "Failed to save profile image", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveChanges() {
        String name = etName.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        String email = etEmail != null ? etEmail.getText().toString().trim() : "";

        if (TextUtils.isEmpty(name)) {
            etName.setError("Name required");
            return;
        }

        com.google.firebase.auth.FirebaseUser currentUser = mAuth.getCurrentUser();
        boolean isEmailChanged = currentUser != null && currentUser.getEmail() != null 
                && !currentUser.getEmail().equalsIgnoreCase(email) && !email.isEmpty();

        if (isEmailChanged) {
            promptReauthAndUpdate(currentUser, name, phone, email);
        } else {
            performProfileUpdate(name, phone, email);
        }
    }

    private void promptReauthAndUpdate(com.google.firebase.auth.FirebaseUser user, String name, String phone, String newEmail) {
        final EditText etPassword = new EditText(this);
        etPassword.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etPassword.setHint("Current Password");

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Reauthentication Required")
                .setMessage("Enter your password to update sensitive email address:")
                .setView(etPassword)
                .setPositiveButton("VERIFY & UPDATE", (dialog, which) -> {
                    String pwd = etPassword.getText().toString().trim();
                    if (TextUtils.isEmpty(pwd)) {
                        Toast.makeText(this, "Password required for email update", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    com.google.firebase.auth.AuthCredential credential = 
                            com.google.firebase.auth.EmailAuthProvider.getCredential(user.getEmail(), pwd);
                    user.reauthenticate(credential).addOnSuccessListener(aVoid -> {
                        user.updateEmail(newEmail).addOnSuccessListener(unused -> {
                            performProfileUpdate(name, phone, newEmail);
                        }).addOnFailureListener(e -> {
                            Toast.makeText(ProfileEditActivity.this, "Email update failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        });
                    }).addOnFailureListener(e -> {
                        Toast.makeText(ProfileEditActivity.this, "Reauthentication failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    });
                })
                .setNegativeButton("CANCEL", null)
                .show();
    }

    private void performProfileUpdate(String name, String phone, String email) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("name", name);
        updates.put("phone", phone);
        if (!TextUtils.isEmpty(email)) {
            updates.put("email", email);
            getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE)
                    .edit().putString("user_email", email).apply();
        }

        String uid = mAuth.getUid();
        if (uid != null) {
            db.collection("Users").document(uid)
                    .update(updates)
                    .addOnSuccessListener(aVoid -> {
                        Toast.makeText(ProfileEditActivity.this, "Profile Updated", Toast.LENGTH_SHORT).show();
                        TopHeaderBinder.clearCache();
                        finish();
                    })
                    .addOnFailureListener(e -> {
                        Toast.makeText(ProfileEditActivity.this, "Update failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    });
        }
    }
}
