package com.example.saferoute;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

/**
 * TopHeaderBinder: Static binder to ensure consistent top header implementation across all activities.
 */
public class TopHeaderBinder {

    public static class HeaderRegistration {
        private final ListenerRegistration userListener;
        private final ListenerRegistration notificationsListener;

        public HeaderRegistration(ListenerRegistration userListener, ListenerRegistration notificationsListener) {
            this.userListener = userListener;
            this.notificationsListener = notificationsListener;
        }

        public void unbind() {
            if (userListener != null) userListener.remove();
            if (notificationsListener != null) notificationsListener.remove();
        }
    }

    public static HeaderRegistration bind(Activity activity, View headerView, String screenTitle, boolean showProfile) {
        if (headerView == null || activity == null) return null;

        EdgeToEdgeHelper.applyTopInset(headerView);

        View btnBack = headerView.findViewById(R.id.btnBack);
        ImageView ivAvatar = headerView.findViewById(R.id.headerAvatar);
        View textContainer = headerView.findViewById(R.id.headerTextContainer);
        TextView tvGreeting = headerView.findViewById(R.id.headerGreeting);
        TextView tvSubtitle = headerView.findViewById(R.id.headerSubtitle);
        TextView tvTitle = headerView.findViewById(R.id.headerTitle);
        View bellContainer = headerView.findViewById(R.id.notificationBellContainer);
        TextView tvBadge = headerView.findViewById(R.id.tvNotificationBadge);

        if (btnBack != null) {
            if (!(activity instanceof MainActivity)) {
                btnBack.setVisibility(View.VISIBLE);
                btnBack.setOnClickListener(v -> activity.onBackPressed());
            } else {
                btnBack.setVisibility(View.GONE);
            }
        }

        ListenerRegistration userReg = null;
        if (showProfile) {
            if (ivAvatar != null) ivAvatar.setVisibility(View.VISIBLE);
            if (textContainer != null) textContainer.setVisibility(View.VISIBLE);
            if (tvTitle != null) tvTitle.setVisibility(View.GONE);

            userReg = loadUserData(activity, ivAvatar, tvGreeting, tvSubtitle);

            View.OnClickListener profileClickListener = v -> {
                if (activity instanceof MainActivity) {
                    View bottomNav = ((MainActivity) activity).findViewById(R.id.bottomNav);
                    if (bottomNav instanceof com.google.android.material.bottomnavigation.BottomNavigationView) {
                        ((com.google.android.material.bottomnavigation.BottomNavigationView) bottomNav).setSelectedItemId(R.id.nav_profile);
                    }
                } else {
                    Intent intent = new Intent(activity, MainActivity.class);
                    intent.putExtra("SELECT_TAB", 3);
                    intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    activity.startActivity(intent);
                }
            };
            if (ivAvatar != null) ivAvatar.setOnClickListener(profileClickListener);
            if (textContainer != null) textContainer.setOnClickListener(profileClickListener);
        } else {
            if (ivAvatar != null) ivAvatar.setVisibility(View.GONE);
            if (textContainer != null) textContainer.setVisibility(View.GONE);
            if (tvTitle != null) {
                tvTitle.setVisibility(View.VISIBLE);
                tvTitle.setText(screenTitle);
            }
        }

        ListenerRegistration notifReg = listenForNotifications(activity, tvBadge);

        if (bellContainer != null) {
            bellContainer.setOnClickListener(v -> {
                Intent intent = new Intent(activity, NotificationsActivity.class);
                activity.startActivity(intent);
            });
        }
        
        return new HeaderRegistration(userReg, notifReg);
    }

    private static ListenerRegistration listenForNotifications(Activity activity, TextView tvBadge) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || tvBadge == null) return null;

        return FirebaseFirestore.getInstance().collection("Users").document(user.getUid())
                .collection("Notifications")
                .whereEqualTo("read", false)
                .addSnapshotListener((value, error) -> {
                    if (error != null || activity.isFinishing() || activity.isDestroyed()) return;
                    if (value != null) {
                        int count = value.size();
                        if (count <= 0) {
                            tvBadge.setVisibility(View.GONE);
                        } else {
                            tvBadge.setVisibility(View.VISIBLE);
                            tvBadge.setText(count > 9 ? "9+" : String.valueOf(count));
                        }
                    }
                });
    }

    /**
     * Set up a live snapshot listener for the current user's profile document.
     */
    private static ListenerRegistration loadUserData(Activity activity, ImageView ivAvatar, TextView tvGreeting, TextView tvSubtitle) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return null;

        // Fallback timeout: if network is slow/offline, show placeholders after 5 seconds
        android.os.Handler timeoutHandler = new android.os.Handler(android.os.Looper.getMainLooper());
        Runnable timeoutRunnable = () -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            android.util.Log.w("TopHeaderBinder", "User data load timed out (5s), using placeholders.");
            if (tvGreeting != null && (tvGreeting.getText() == null || tvGreeting.getText().toString().isEmpty())) {
                tvGreeting.setText("Welcome Back 👋");
            }
            if (tvSubtitle != null && (tvSubtitle.getText() == null || tvSubtitle.getText().toString().isEmpty())) {
                tvSubtitle.setText("Stay safe today");
            }
        };
        timeoutHandler.postDelayed(timeoutRunnable, 5000);

        return FirebaseFirestore.getInstance().collection("Users").document(user.getUid())
                .addSnapshotListener((doc, err) -> {
                    timeoutHandler.removeCallbacks(timeoutRunnable);
                    
                    if (err != null) {
                        android.util.Log.e("TopHeaderBinder", "Error listening to user data: " + err.getMessage());
                        return;
                    }

                    if (doc != null && doc.exists() && !activity.isFinishing() && !activity.isDestroyed()) {
                        String name = doc.getString("name");
                        String photoUrl = doc.getString("photoUri");
                        if (photoUrl == null || photoUrl.isEmpty()) {
                            photoUrl = doc.getString("profileImageUrl");
                        }
                        if (photoUrl == null || photoUrl.isEmpty()) {
                            photoUrl = activity.getSharedPreferences("SafeRoutePrefs", Context.MODE_PRIVATE)
                                    .getString("profilePhotoPath", null);
                        }
                        
                        Long streak = doc.getLong("safestRouteStreak");
                        int streakVal = streak != null ? streak.intValue() : 0;

                        if (tvGreeting != null) {
                            String greeting = "Hi, " + (name != null ? name : "there") + " 👋";
                            tvGreeting.setText(greeting);
                        }
                        
                        if (tvSubtitle != null) {
                            if (streakVal > 0) {
                                tvSubtitle.setText("🔥 " + streakVal + " Day Safe Streak");
                            } else {
                                tvSubtitle.setText("Explore safe routes today");
                            }
                        }
                        
                        if (name != null) {
                            activity.getSharedPreferences("SafeRoutePrefs", Context.MODE_PRIVATE)
                                    .edit().putString("user_name", name).apply();
                        }

                        boolean showPic = activity.getSharedPreferences("SafeRoutePrefs", Context.MODE_PRIVATE)
                                .getBoolean("showProfilePicture", true);

                        if (ivAvatar != null && !activity.isFinishing() && !activity.isDestroyed()) {
                            if (showPic && photoUrl != null && !photoUrl.isEmpty()) {
                                try {
                                    Object loadTarget = photoUrl.startsWith("/") ? new java.io.File(photoUrl) : photoUrl;
                                    Glide.with(activity)
                                            .load(loadTarget)
                                            .placeholder(R.drawable.outline_account_child_24)
                                            .error(R.drawable.outline_account_child_24)
                                            .circleCrop()
                                            .into(ivAvatar);
                                } catch (Exception e) {
                                    android.util.Log.w("TopHeaderBinder", "Glide load failed", e);
                                }
                            } else {
                                ivAvatar.setImageResource(R.drawable.outline_account_child_24);
                            }
                        }
                    }
                });
    }

    /**
     * Explicit unbind to avoid memory leaks.
     */
    public static void unbind(HeaderRegistration registration) {
        if (registration != null) {
            registration.unbind();
        }
    }

    public static void clearCache() {
        // Cache clearing no-op for now
    }
}
