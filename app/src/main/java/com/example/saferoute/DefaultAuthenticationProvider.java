package com.example.saferoute;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;

public class DefaultAuthenticationProvider implements AuthenticationProvider {
    private final FirebaseAuth mAuth = FirebaseAuth.getInstance();

    @Override
    public void loginWithEmailAndPassword(String email, String password, AuthCallback callback) {
        mAuth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(authResult -> {
                    FirebaseUser user = authResult.getUser();
                    if (user != null) {
                        callback.onSuccess(user.getUid(), user.getEmail(), user.getDisplayName());
                    } else {
                        callback.onFailure(new Exception("User not found after sign-in"));
                    }
                })
                .addOnFailureListener(callback::onFailure);
    }

    @Override
    public void registerWithEmailAndPassword(String email, String password, String name, AuthCallback callback) {
        mAuth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(authResult -> {
                    FirebaseUser user = authResult.getUser();
                    if (user != null) {
                        com.google.firebase.auth.UserProfileChangeRequest profileUpdates = new com.google.firebase.auth.UserProfileChangeRequest.Builder()
                                .setDisplayName(name)
                                .build();
                        user.updateProfile(profileUpdates)
                                .addOnCompleteListener(task -> {
                                    callback.onSuccess(user.getUid(), user.getEmail(), name);
                                });
                    } else {
                        callback.onFailure(new Exception("User creation failed"));
                    }
                })
                .addOnFailureListener(callback::onFailure);
    }

    @Override
    public void loginWithGoogleToken(String idToken, AuthCallback callback) {
        mAuth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null))
                .addOnSuccessListener(authResult -> {
                    FirebaseUser user = authResult.getUser();
                    if (user != null) {
                        callback.onSuccess(user.getUid(), user.getEmail(), user.getDisplayName());
                    } else {
                        callback.onFailure(new Exception("Google auth credential failed"));
                    }
                })
                .addOnFailureListener(callback::onFailure);
    }

    @Override
    public void logout() {
        mAuth.signOut();
    }

    @Override
    public boolean isSessionActive() {
        return mAuth.getCurrentUser() != null;
    }

    @Override
    public String getCurrentUserUid() {
        FirebaseUser user = mAuth.getCurrentUser();
        return user != null ? user.getUid() : null;
    }
}
