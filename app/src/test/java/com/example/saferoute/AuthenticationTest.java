package com.example.saferoute;

import org.junit.Test;
import static org.junit.Assert.*;

public class AuthenticationTest {

    static class MockAuthenticationProvider implements AuthenticationProvider {
        private boolean sessionActive = false;

        @Override
        public void loginWithEmailAndPassword(String email, String password, AuthCallback callback) {
            if ("invalid".equals(password)) {
                callback.onFailure(new Exception("Invalid credentials"));
            } else {
                sessionActive = true;
                callback.onSuccess("mock-uid", email, "Mock User");
            }
        }

        @Override
        public void registerWithEmailAndPassword(String email, String password, String name, AuthCallback callback) {
            callback.onSuccess("mock-uid", email, name);
        }

        @Override
        public void loginWithGoogleToken(String idToken, AuthCallback callback) {
            callback.onSuccess("google-uid", "google@example.com", "Google User");
        }

        @Override
        public void logout() {
            sessionActive = false;
        }

        @Override
        public boolean isSessionActive() {
            return sessionActive;
        }

        @Override
        public String getCurrentUserUid() {
            return "mock-uid";
        }
    }

    @Test
    public void testEmailLoginSuccess() {
        MockAuthenticationProvider provider = new MockAuthenticationProvider();
        provider.loginWithEmailAndPassword("test@example.com", "password", new AuthenticationProvider.AuthCallback() {
            @Override
            public void onSuccess(String uid, String email, String displayName) {
                assertEquals("mock-uid", uid);
                assertEquals("test@example.com", email);
            }

            @Override
            public void onFailure(Throwable t) {
                fail(t.getMessage());
            }
        });
        assertTrue(provider.isSessionActive());
    }

    @Test
    public void testEmailLoginFailure() {
        MockAuthenticationProvider provider = new MockAuthenticationProvider();
        provider.loginWithEmailAndPassword("test@example.com", "invalid", new AuthenticationProvider.AuthCallback() {
            @Override
            public void onSuccess(String uid, String email, String displayName) {
                fail("Should have failed");
            }

            @Override
            public void onFailure(Throwable t) {
                assertEquals("Invalid credentials", t.getMessage());
            }
        });
        assertFalse(provider.isSessionActive());
    }
}
