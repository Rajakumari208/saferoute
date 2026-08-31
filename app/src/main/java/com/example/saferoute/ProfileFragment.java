package com.example.saferoute;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.storage.FirebaseStorage;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

public class ProfileFragment extends Fragment {

    private static final String TAG = "ProfileFragment";
    private TextView tvName, tvEmail;
    private ImageView ivProfileImage;
    private ProgressBar pbProfileUpload;

    private SwitchMaterial switchShowProfilePicture, switchCommunityAlerts, switchNotifications, 
            switchHapticFeedback, switchShakeSOS, switchVoiceSOS, switchHighContrast;
    private SafetyTrendChartView chartView;
    private TextView tvCurrentTrendScore, tvWeeklySummary;

    private FirebaseAuth mAuth;
    private SharedPreferences prefs;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickMediaLauncher = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(),
            uri -> {
                if (uri != null) {
                    uploadProfileImage(uri);
                } else {
                    Log.d(TAG, "No image selected");
                    if (isAdded()) {
                        Toast.makeText(requireContext(), "No image selected", Toast.LENGTH_SHORT).show();
                    }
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
                } else if (isAdded()) {
                    Toast.makeText(requireContext(), "Permission denied to access gallery", Toast.LENGTH_LONG).show();
                }
            }
    );

    private void checkPermissionAndLaunchPicker() {
        Context ctx = getContext();
        if (ctx == null) return;
        String permission = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;

        if (ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED) {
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

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        mAuth = FirebaseAuth.getInstance();
        prefs = requireContext().getSharedPreferences(Constants.PREF_NAME, Context.MODE_PRIVATE);

        bindUI(view);
        setupControls(view);
        loadUserData();
        loadTrendData();

        EdgeToEdgeHelper.applyBottomInset(view.findViewById(R.id.profileScrollContent));

        view.findViewById(R.id.btnSignOut).setOnClickListener(v -> {
            mAuth.signOut();
            Intent intent = new Intent(requireContext(), LoginActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            requireActivity().finish();
        });
    }

    private void bindUI(View view) {
        tvName = view.findViewById(R.id.tvProfileName);
        tvEmail = view.findViewById(R.id.tvProfileEmail);
        ivProfileImage = view.findViewById(R.id.ivProfileImage);
        pbProfileUpload = view.findViewById(R.id.pbProfileUpload);

        switchShowProfilePicture = view.findViewById(R.id.switchShowProfilePicture);
        switchCommunityAlerts = view.findViewById(R.id.switchCommunityAlerts);
        switchNotifications = view.findViewById(R.id.switchNotifications);
        switchHapticFeedback = view.findViewById(R.id.switchHapticFeedback);
        switchShakeSOS = view.findViewById(R.id.switchShakeSOS);
        switchVoiceSOS = view.findViewById(R.id.switchVoiceSOS);
        switchHighContrast = view.findViewById(R.id.switchHighContrast);
        chartView = view.findViewById(R.id.chartView);
        tvCurrentTrendScore = view.findViewById(R.id.tvCurrentTrendScore);
        tvWeeklySummary = view.findViewById(R.id.tvWeeklySummary);

        View topHeader = view.findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerRegistration = TopHeaderBinder.bind(requireActivity(), topHeader, "My Settings", false);
        }

        view.findViewById(R.id.btnEditProfile).setOnClickListener(v -> startActivity(new Intent(requireContext(), ProfileEditActivity.class)));
    }

    private TopHeaderBinder.HeaderRegistration headerRegistration;

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (headerRegistration != null) {
            TopHeaderBinder.unbind(headerRegistration);
            headerRegistration = null;
        }
    }

    private void setupControls(View view) {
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
                Toast.makeText(requireContext(), "Contrast updated. Please restart app.", Toast.LENGTH_SHORT).show();
            });
        }

        View btnManageContacts = view.findViewById(R.id.btnManageContacts);
        if (btnManageContacts != null) {
            btnManageContacts.setOnClickListener(v -> startActivity(new Intent(requireContext(), EmergencyContactsActivity.class)));
        }

        View btnCompanionHistory = view.findViewById(R.id.btnCompanionHistory);
        if (btnCompanionHistory != null) {
            btnCompanionHistory.setOnClickListener(v -> {
                Toast.makeText(requireContext(), "Detailed analytics coming soon!", Toast.LENGTH_SHORT).show();
            });
        }
    }

    private void loadUserData() {
        FirebaseUser user = mAuth.getCurrentUser();
        String email = (user != null && user.getEmail() != null && !user.getEmail().isEmpty()) ? user.getEmail() : (prefs != null ? prefs.getString("user_email", "rajuuuu@gmail.com") : "rajuuuu@gmail.com");
        String name = prefs != null ? prefs.getString("user_name", "Raju") : "Raju";

        if (tvEmail != null) tvEmail.setText(email);
        if (tvName != null) tvName.setText(name);

        if (user != null) {
            FirebaseFirestore.getInstance().collection("Users").document(user.getUid()).addSnapshotListener((doc, err) -> {
                if (doc != null && doc.exists() && isAdded()) {
                    String docName = doc.getString("name");
                    if (docName != null && tvName != null) tvName.setText(docName);
                    
                    String photoUrl = doc.getString("photoUri");
                    if (photoUrl == null || photoUrl.isEmpty()) {
                        photoUrl = doc.getString("profileImageUrl");
                    }
                    boolean showPic = prefs.getBoolean("showProfilePicture", true);
                    
                    if (ivProfileImage != null && isAdded() && getContext() != null) {
                        if (showPic && photoUrl != null && !photoUrl.isEmpty()) {
                            try {
                                Glide.with(this)
                                        .load(photoUrl)
                                        .placeholder(R.drawable.outline_account_child_24)
                                        .circleCrop()
                                        .into(ivProfileImage);
                            } catch (Exception e) {
                                Log.w("ProfileFragment", "Glide load failed", e);
                            }
                        } else {
                            ivProfileImage.setImageResource(R.drawable.outline_account_child_24);
                        }
                    }
                }
            });
        }
    }

    private void loadTrendData() {
        Context context = getContext();
        if (context == null) return;
        
        SafetyTrendLogger.WeeklyStats stats = SafetyTrendLogger.getWeeklyStats(context);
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
            chartView.setData(SafetyTrendLogger.getLast7DaysAverages(context));
        }
    }

    private void uploadProfileImage(Uri uri) {
        FirebaseUser user = mAuth.getCurrentUser();
        if (user == null || getContext() == null) return;

        if (pbProfileUpload != null) pbProfileUpload.setVisibility(View.VISIBLE);
        if (ivProfileImage != null) ivProfileImage.setAlpha(0.5f);

        com.google.firebase.storage.StorageReference storageRef = FirebaseStorage.getInstance().getReference().child("profile_images/" + user.getUid() + ".jpg");

        storageRef.putFile(uri)
                .addOnSuccessListener(taskSnapshot -> {
                    storageRef.getDownloadUrl().addOnSuccessListener(downloadUri -> {
                        String downloadUrl = downloadUri.toString();
                        FirebaseFirestore.getInstance().collection("Users").document(user.getUid())
                                .update("photoUri", downloadUrl)
                                .addOnSuccessListener(aVoid -> {
                                    if (isAdded()) {
                                        if (pbProfileUpload != null) pbProfileUpload.setVisibility(View.GONE);
                                        if (ivProfileImage != null) ivProfileImage.setAlpha(1.0f);
                                        Toast.makeText(requireContext(), "Profile picture updated!", Toast.LENGTH_SHORT).show();
                                        TopHeaderBinder.clearCache();
                                    }
                                })
                                .addOnFailureListener(e -> {
                                    Log.e(TAG, "Firestore record update failed", e);
                                    if (isAdded()) {
                                        if (pbProfileUpload != null) pbProfileUpload.setVisibility(View.GONE);
                                        if (ivProfileImage != null) ivProfileImage.setAlpha(1.0f);
                                        Toast.makeText(requireContext(), "Failed to update profile record", Toast.LENGTH_SHORT).show();
                                    }
                                });
                    }).addOnFailureListener(e -> {
                        if (isAdded()) {
                            if (pbProfileUpload != null) pbProfileUpload.setVisibility(View.GONE);
                            Toast.makeText(requireContext(), "Failed to get image link", Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Storage upload failed, trying fallback", e);
                    copyAndUploadFallback(uri, user.getUid());
                });
    }

    private void copyAndUploadFallback(Uri uri, String uid) {
        if (getContext() == null) return;
        File localFile = new File(requireContext().getFilesDir(), "profile_temp_" + uid + ".jpg");
        try (InputStream in = requireContext().getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(localFile)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            
            com.google.firebase.storage.StorageReference storageRef = FirebaseStorage.getInstance().getReference().child("profile_images/" + uid + ".jpg");
            storageRef.putFile(Uri.fromFile(localFile))
                    .addOnSuccessListener(task -> {
                        storageRef.getDownloadUrl().addOnSuccessListener(downloadUri -> {
                            FirebaseFirestore.getInstance().collection("Users").document(uid).update("photoUri", downloadUri.toString());
                            if (isAdded()) {
                                if (pbProfileUpload != null) pbProfileUpload.setVisibility(View.GONE);
                                if (ivProfileImage != null) ivProfileImage.setAlpha(1.0f);
                                Toast.makeText(requireContext(), "Profile photo updated (fallback)", Toast.LENGTH_SHORT).show();
                            }
                        });
                    })
                    .addOnFailureListener(e -> {
                        if (isAdded()) {
                            if (pbProfileUpload != null) pbProfileUpload.setVisibility(View.GONE);
                            if (ivProfileImage != null) ivProfileImage.setAlpha(1.0f);
                            Toast.makeText(requireContext(), "Upload failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    });
            
        } catch (Exception e) {
            Log.e(TAG, "Fallback copy failed", e);
            if (isAdded()) {
                if (pbProfileUpload != null) pbProfileUpload.setVisibility(View.GONE);
                Toast.makeText(requireContext(), "Upload failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }
}

