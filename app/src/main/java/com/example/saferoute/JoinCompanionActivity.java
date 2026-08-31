package com.example.saferoute;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

public class JoinCompanionActivity extends AppCompatActivity {

    private static final String TAG = "JoinCompanionActivity";

    private EditText etCompanionCode;
    private Button btnConnectCompanion;
    private ProgressBar pbLoading;
    private TextView tvErrorStatus;

    private FirebaseFirestore db;
    private TopHeaderBinder.HeaderRegistration headerListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_join_companion);

        db = FirebaseFirestore.getInstance();

        etCompanionCode = findViewById(R.id.etCompanionCode);
        btnConnectCompanion = findViewById(R.id.btnConnectCompanion);
        pbLoading = findViewById(R.id.pbLoading);
        tvErrorStatus = findViewById(R.id.tvErrorStatus);

        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerListener = TopHeaderBinder.bind(this, topHeader, "Track Someone", false);
        }

        EdgeToEdgeHelper.applyTopInset(topHeader);
        EdgeToEdgeHelper.applyPressAnimation(btnConnectCompanion);

        btnConnectCompanion.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
            validateAndConnect();
        });
    }

    private void validateAndConnect() {
        String rawInput = etCompanionCode.getText() != null ? etCompanionCode.getText().toString().trim() : "";
        if (rawInput.isEmpty()) {
            showError("Please enter a 6-digit companion code or link.");
            return;
        }

        String codeOrToken = extractTokenFromInput(rawInput);

        boolean is6DigitCode = codeOrToken.matches("^[a-zA-Z0-9]{6}$");
        boolean isFullToken = codeOrToken.length() >= 32 && codeOrToken.matches("^[a-zA-Z0-9-]{32,}$");

        if (!is6DigitCode && !isFullToken) {
            showError("Please enter a valid 6-digit companion code or tracking link.");
            return;
        }

        hideError();
        setLoading(true);

        // First check document directly by ID (handles token or short code stored as doc ID)
        db.collection("viewer_tokens").document(codeOrToken).get()
                .addOnSuccessListener(documentSnapshot -> {
                    if (documentSnapshot.exists()) {
                        processTokenDocument(documentSnapshot, codeOrToken);
                    } else {
                        // Fallback: Query by 'code' field
                        db.collection("viewer_tokens").whereEqualTo("code", codeOrToken).get()
                                .addOnSuccessListener(querySnapshots -> {
                                    if (querySnapshots != null && !querySnapshots.isEmpty()) {
                                        DocumentSnapshot doc = querySnapshots.getDocuments().get(0);
                                        processTokenDocument(doc, codeOrToken);
                                    } else {
                                        setLoading(false);
                                        showError("Invalid companion code. No active trip found with this code.");
                                    }
                                })
                                .addOnFailureListener(e -> {
                                    Log.e(TAG, "Error querying viewer_tokens by code field", e);
                                    setLoading(false);
                                    showError("Unable to validate code. Please check your network connection.");
                                });
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "Error fetching viewer_tokens doc", e);
                    setLoading(false);
                    showError("Unable to validate code. Please check your network connection.");
                });
    }

    private String extractTokenFromInput(String input) {
        if (input.startsWith("saferoute://") || input.startsWith("http://") || input.startsWith("https://")) {
            try {
                Uri uri = Uri.parse(input);
                String token = uri.getQueryParameter("token");
                if (token == null) token = uri.getQueryParameter("viewerToken");
                if (token != null && !token.isEmpty()) {
                    return token;
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to parse URI from input", e);
            }
        }
        return input;
    }

    private void processTokenDocument(DocumentSnapshot doc, String fallbackToken) {
        String userId = doc.getString("userId");
        String tripId = doc.getString("tripId");
        String token = doc.getString("token");
        Long expiresAt = doc.getLong("expiresAt");
        String status = doc.getString("status");

        setLoading(false);

        if ("ENDED".equalsIgnoreCase(status)) {
            showError("This trip has already ended.");
            return;
        }

        if (expiresAt != null && System.currentTimeMillis() > expiresAt) {
            showError("This companion tracking link/code has expired.");
            return;
        }

        String finalToken = (token != null && !token.isEmpty()) ? token : fallbackToken;

        Intent intent = new Intent(this, CompanionViewerActivity.class);
        if (finalToken != null && !finalToken.isEmpty()) {
            intent.putExtra("token", finalToken);
        }
        if (userId != null && tripId != null) {
            intent.putExtra("uid", userId);
            intent.putExtra("tripId", tripId);
        }

        startActivity(intent);
        Toast.makeText(this, "Connecting to live trip...", Toast.LENGTH_SHORT).show();
        finish();
    }

    private void setLoading(boolean isLoading) {
        if (pbLoading != null) {
            pbLoading.setVisibility(isLoading ? View.VISIBLE : View.GONE);
        }
        if (btnConnectCompanion != null) {
            btnConnectCompanion.setEnabled(!isLoading);
            btnConnectCompanion.setAlpha(isLoading ? 0.6f : 1.0f);
        }
    }

    private void showError(String message) {
        if (tvErrorStatus != null) {
            tvErrorStatus.setText(message);
            tvErrorStatus.setVisibility(View.VISIBLE);
        }
    }

    private void hideError() {
        if (tvErrorStatus != null) {
            tvErrorStatus.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onDestroy() {
        if (headerListener != null) {
            headerListener.unbind();
        }
        super.onDestroy();
    }
}
