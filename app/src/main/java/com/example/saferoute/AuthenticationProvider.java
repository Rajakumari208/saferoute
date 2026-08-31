package com.example.saferoute;

public interface AuthenticationProvider {
    interface AuthCallback {
        void onSuccess(String uid, String email, String displayName);
        void onFailure(Throwable t);
    }
    void loginWithEmailAndPassword(String email, String password, AuthCallback callback);
    void registerWithEmailAndPassword(String email, String password, String name, AuthCallback callback);
    void loginWithGoogleToken(String idToken, AuthCallback callback);
    void logout();
    boolean isSessionActive();
    String getCurrentUserUid();
}
