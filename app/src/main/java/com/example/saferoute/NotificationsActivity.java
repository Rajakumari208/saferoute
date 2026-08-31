package com.example.saferoute;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.List;

public class NotificationsActivity extends AppCompatActivity {

    private RecyclerView rvNotifications;
    private TextView tvEmptyNotifications;
    private NotificationAdapter adapter;
    private List<AppNotification> notificationList;

    public static class AppNotification {
        public String id;
        public String type; // "alert", "mention", "sos_ack"
        public String message;
        public Timestamp timestamp;
        public boolean read;

        public AppNotification() {
            // Required for Firestore
        }

        public AppNotification(String id, String type, String message, Timestamp timestamp, boolean read) {
            this.id = id;
            this.type = type;
            this.message = message;
            this.timestamp = timestamp;
            this.read = read;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notifications);

        rvNotifications = findViewById(R.id.rvNotifications);
        tvEmptyNotifications = findViewById(R.id.tvEmptyNotifications);

        // Bind header with title and hide the bell icon on the notifications screen itself
        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            TopHeaderBinder.bind(this, topHeader, "Notifications", false);
            View bell = topHeader.findViewById(R.id.notificationBellContainer);
            if (bell != null) bell.setVisibility(View.GONE);
        }

        notificationList = new ArrayList<>();
        adapter = new NotificationAdapter(notificationList);
        rvNotifications.setLayoutManager(new LinearLayoutManager(this));
        rvNotifications.setAdapter(adapter);

        loadNotifications();
        markNotificationsAsRead();
        AccessibilityStyleHelper.apply(this);
    }

    private void loadNotifications() {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;

        FirebaseFirestore.getInstance().collection("Users").document(uid).collection("Notifications")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    notificationList.clear();
                    for (DocumentSnapshot doc : queryDocumentSnapshots) {
                        AppNotification notification = doc.toObject(AppNotification.class);
                        if (notification != null) {
                            notification.id = doc.getId();
                            notificationList.add(notification);
                        }
                    }
                    adapter.notifyDataSetChanged();
                    if (tvEmptyNotifications != null) {
                        tvEmptyNotifications.setVisibility(notificationList.isEmpty() ? View.VISIBLE : View.GONE);
                    }
                });
    }

    private void markNotificationsAsRead() {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;

        FirebaseFirestore.getInstance().collection("Users").document(uid).collection("Notifications")
                .whereEqualTo("read", false)
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    if (queryDocumentSnapshots.isEmpty()) return;
                    WriteBatch batch = FirebaseFirestore.getInstance().batch();
                    for (DocumentSnapshot doc : queryDocumentSnapshots) {
                        batch.update(doc.getReference(), "read", true);
                    }
                    batch.commit();
                });
    }

    private class NotificationAdapter extends RecyclerView.Adapter<NotificationAdapter.ViewHolder> {
        private List<AppNotification> list;

        NotificationAdapter(List<AppNotification> list) {
            this.list = list;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_notification, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            AppNotification item = list.get(position);
            holder.tvMessage.setText(item.message);
            long timeMs = item.timestamp != null ? item.timestamp.toDate().getTime() : System.currentTimeMillis();
            holder.tvTime.setText(TimeAgo.format(timeMs));

            // Visual Styling based on Notification Type
            int iconRes = R.drawable.outline_add_alert_24;
            int tintColor = Color.parseColor("#00A896"); // default teal
            String title = "Notification";

            if ("alert".equals(item.type)) {
                iconRes = R.drawable.outline_add_alert_24;
                tintColor = Color.parseColor("#E5484D"); // SOS Red
                title = "Emergency Alert";
            } else if ("mention".equals(item.type)) {
                iconRes = R.drawable.outline_account_child_24;
                tintColor = Color.parseColor("#8EE8C4"); // Mint Accent
                title = "Community Mention";
            } else if ("sos_ack".equals(item.type)) {
                iconRes = R.drawable.baseline_security_24;
                tintColor = Color.parseColor("#FFB300"); // Warning Amber
                title = "SOS Acknowledged";
            }

            holder.tvTitle.setText(title);
            holder.ivIcon.setImageResource(iconRes);
            holder.ivIcon.setColorFilter(tintColor);
            
            // Highlight unread notifications by setting a slightly lighter background or styling
            if (!item.read) {
                holder.itemView.setBackgroundColor(Color.parseColor("#12183A"));
            } else {
                holder.itemView.setBackgroundColor(Color.TRANSPARENT);
            }
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            ImageView ivIcon;
            TextView tvTitle, tvMessage, tvTime;

            ViewHolder(View v) {
                super(v);
                ivIcon = v.findViewById(R.id.ivNotificationIcon);
                tvTitle = v.findViewById(R.id.tvNotificationTitle);
                tvMessage = v.findViewById(R.id.tvNotificationMessage);
                tvTime = v.findViewById(R.id.tvNotificationTime);
            }
        }
    }
}
