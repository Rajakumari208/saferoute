package com.example.saferoute;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.Toast;
import android.widget.ViewFlipper;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

public class OnboardingActivity extends AppCompatActivity {

    private ViewFlipper viewFlipper;
    private Button btnBack, btnNext, btnGrantLocation;
    private EditText etContactName, etContactPhone;
    private RadioGroup rgPreferences;

    private static final int LOCATION_PERMISSION_REQUEST_CODE = 200;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_onboarding);

        viewFlipper = findViewById(R.id.viewFlipper);
        btnBack = findViewById(R.id.btnOnboardingBack);
        btnNext = findViewById(R.id.btnOnboardingNext);
        btnGrantLocation = findViewById(R.id.btnGrantLocation);
        etContactName = findViewById(R.id.etOnboardingContactName);
        etContactPhone = findViewById(R.id.etOnboardingContactPhone);
        rgPreferences = findViewById(R.id.rgPreferences);

        View root = findViewById(R.id.viewFlipper).getRootView();
        if (root != null) {
            EdgeToEdgeHelper.applySystemBarInsets(root);
        }

        btnGrantLocation.setOnClickListener(v -> requestLocationPermission());

        btnNext.setOnClickListener(v -> handleNext());
        btnBack.setOnClickListener(v -> handleBack());

        updateNavigationButtons();
    }

    private void requestLocationPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, LOCATION_PERMISSION_REQUEST_CODE);
        } else {
            Toast.makeText(this, "Location permission already granted!", Toast.LENGTH_SHORT).show();
            viewFlipper.showNext();
            updateNavigationButtons();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Permission Granted!", Toast.LENGTH_SHORT).show();
                viewFlipper.showNext();
                updateNavigationButtons();
            } else {
                Toast.makeText(this, "Location permission is required for full functionality.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void handleNext() {
        int currentChild = viewFlipper.getDisplayedChild();

        if (currentChild == 2) { // Location Permission slide
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Please grant location permission to proceed.", Toast.LENGTH_SHORT).show();
                return;
            }
        } else if (currentChild == 3) { // Trusted Contact slide
            String name = etContactName.getText().toString().trim();
            String phone = etContactPhone.getText().toString().trim();

            if (!TextUtils.isEmpty(name) || !TextUtils.isEmpty(phone)) {
                if (TextUtils.isEmpty(name) || TextUtils.isEmpty(phone)) {
                    Toast.makeText(this, "Please fill in both name and phone fields or leave both empty to skip.", Toast.LENGTH_SHORT).show();
                    return;
                }
                saveTrustedContact(name, phone);
            }
        }

        if (currentChild == viewFlipper.getChildCount() - 1) {
            // Last slide: save preferences and finish onboarding
            savePreferencesAndFinish();
        } else {
            viewFlipper.showNext();
            updateNavigationButtons();
        }
    }

    private void handleBack() {
        if (viewFlipper.getDisplayedChild() > 0) {
            viewFlipper.showPrevious();
            updateNavigationButtons();
        }
    }

    private void updateNavigationButtons() {
        int currentChild = viewFlipper.getDisplayedChild();
        btnBack.setVisibility(currentChild > 0 ? View.VISIBLE : View.INVISIBLE);
        btnNext.setText(currentChild == viewFlipper.getChildCount() - 1 ? "Finish" : "Next");
    }

    private void saveTrustedContact(String name, String phone) {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;

        Map<String, Object> contact = new HashMap<>();
        contact.put("name", name);
        contact.put("phone", phone);
        contact.put("isPrimary", true);

        FirebaseFirestore.getInstance().collection("Users").document(uid)
                .collection("EmergencyContacts").document()
                .set(contact)
                .addOnSuccessListener(aVoid -> Logd("Onboarding", "Emergency contact saved!"))
                .addOnFailureListener(e -> Loge("Onboarding", "Failed to save contact: " + e.getMessage()));
    }

    private void savePreferencesAndFinish() {
        // Retrieve selected priority preference
        String pref = "safety_first";
        int checkedId = rgPreferences.getCheckedRadioButtonId();
        if (checkedId == R.id.rbPrefBalanced) {
            pref = "balanced";
        } else if (checkedId == R.id.rbPrefFastest) {
            pref = "time_first";
        }

        SharedPreferences.Editor editor = getSharedPreferences("SafeRoutePrefs", MODE_PRIVATE).edit();
        editor.putString("routing_preference", pref);
        editor.putBoolean("onboarding_complete", true);
        editor.apply();

        // Navigate to HomeActivity
        Intent intent = new Intent(OnboardingActivity.this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void Logd(String tag, String msg) {
        android.util.Log.d(tag, msg);
    }

    private void Loge(String tag, String msg) {
        android.util.Log.e(tag, msg);
    }
}
