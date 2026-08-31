package com.example.saferoute;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CircleConnectionsActivity extends AppCompatActivity {

    private static final int REQ_CODE_READ_CONTACTS = 201;

    private RecyclerView rvCircleConnections;
    private ProgressBar progressBarLoading;
    private View layoutEmptyState;
    private SwipeRefreshLayout swipeRefresh;
    private TopHeaderBinder.HeaderRegistration headerListener;

    private FirebaseAuth mAuth;
    private FirebaseFirestore db;

    private ContactsAdapter adapter;
    private final List<ContactDisplayItem> displayItems = new ArrayList<>();
    private final Map<String, String> connectionStatuses = new HashMap<>(); // uid -> status

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_circle_connections);

        mAuth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        rvCircleConnections = findViewById(R.id.rvCircleConnections);
        progressBarLoading = findViewById(R.id.progressBarLoading);
        layoutEmptyState = findViewById(R.id.layoutEmptyState);
        swipeRefresh = findViewById(R.id.swipeRefreshLayout);

        // Bind top header
        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerListener = TopHeaderBinder.bind(this, topHeader, "My Circle", false);
        }

        rvCircleConnections.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ContactsAdapter(displayItems);
        rvCircleConnections.setAdapter(adapter);

        if (swipeRefresh != null) {
            swipeRefresh.setColorSchemeColors(Color.parseColor("#00A896"));
            swipeRefresh.setOnRefreshListener(this::loadConnectionsAndContacts);
        }

        Button btnGrant = findViewById(R.id.btnGrantPermission);
        if (btnGrant != null) {
            btnGrant.setOnClickListener(v -> requestContactsPermission());
        }

        checkAndLoadContacts();
    }

    private void checkAndLoadContacts() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.READ_CONTACTS)) {
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Contacts Access Required")
                        .setMessage("SafeRoute uses your contact list to help you discover trusted friends on the app. Numbers are hashed client-side with SHA-256 for privacy.")
                        .setPositiveButton("Grant Access", (dialog, which) -> requestContactsPermission())
                        .setNegativeButton("Cancel", (dialog, which) -> showEmptyState(true))
                        .show();
            } else {
                requestContactsPermission();
            }
        } else {
            loadConnectionsAndContacts();
        }
    }

    private void requestContactsPermission() {
        ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.READ_CONTACTS}, REQ_CODE_READ_CONTACTS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CODE_READ_CONTACTS) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                loadConnectionsAndContacts();
            } else {
                Toast.makeText(this, "Permission denied — unable to discover contacts", Toast.LENGTH_LONG).show();
                showEmptyState(true);
            }
        }
    }

    private void loadConnectionsAndContacts() {
        String currentUid = mAuth.getUid();
        if (currentUid == null) {
            showEmptyState(true);
            return;
        }

        if (progressBarLoading != null) progressBarLoading.setVisibility(View.VISIBLE);
        showEmptyState(false);

        // 1. Fetch current connection statuses from Firestore Users/{uid}/connections
        db.collection("Users").document(currentUid).collection("connections").get()
                .addOnSuccessListener(querySnapshots -> {
                    connectionStatuses.clear();
                    for (DocumentSnapshot doc : querySnapshots) {
                        String targetUid = doc.getId();
                        String status = doc.getString("status");
                        if (targetUid != null && status != null) {
                            connectionStatuses.put(targetUid, status);
                        }
                    }
                    performContactMatching();
                })
                .addOnFailureListener(e -> {
                    connectionStatuses.clear();
                    performContactMatching();
                });
    }

    private void performContactMatching() {
        ContactMatcher.findSafeRouteContacts(this, new ContactMatcher.MatchCallback() {
            @Override
            public void onMatchesFound(List<ContactMatcher.ContactItem> matchedContacts, List<ContactMatcher.ContactItem> unMatchedContacts) {
                if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE);
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);

                displayItems.clear();

                if (!matchedContacts.isEmpty()) {
                    displayItems.add(new ContactDisplayItem("Contacts on SafeRoute", true));
                    for (ContactMatcher.ContactItem contact : matchedContacts) {
                        String currentUid = mAuth.getUid();
                        if (currentUid != null && currentUid.equals(contact.uid)) continue; // skip self
                        displayItems.add(new ContactDisplayItem(contact));
                    }
                }

                if (!unMatchedContacts.isEmpty()) {
                    displayItems.add(new ContactDisplayItem("Invite to SafeRoute", true));
                    for (ContactMatcher.ContactItem contact : unMatchedContacts) {
                        displayItems.add(new ContactDisplayItem(contact));
                    }
                }

                adapter.notifyDataSetChanged();
                showEmptyState(displayItems.isEmpty());
            }

            @Override
            public void onError(Exception e) {
                if (progressBarLoading != null) progressBarLoading.setVisibility(View.GONE);
                if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                Toast.makeText(CircleConnectionsActivity.this, "Error matching contacts: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                showEmptyState(displayItems.isEmpty());
            }
        });
    }

    private void showEmptyState(boolean empty) {
        if (layoutEmptyState != null) {
            layoutEmptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        }
    }

    private void sendConnectionRequest(ContactMatcher.ContactItem contact) {
        String currentUid = mAuth.getUid();
        if (currentUid == null || contact.uid == null) return;

        Map<String, Object> dataSent = new HashMap<>();
        dataSent.put("connectedUid", contact.uid);
        dataSent.put("status", "pending_sent");
        dataSent.put("updatedAt", FieldValue.serverTimestamp());

        Map<String, Object> dataReceived = new HashMap<>();
        dataReceived.put("connectedUid", currentUid);
        dataReceived.put("status", "pending_received");
        dataReceived.put("updatedAt", FieldValue.serverTimestamp());

        db.collection("Users").document(currentUid).collection("connections").document(contact.uid).set(dataSent);
        db.collection("Users").document(contact.uid).collection("connections").document(currentUid).set(dataReceived)
                .addOnSuccessListener(aVoid -> {
                    connectionStatuses.put(contact.uid, "pending_sent");
                    adapter.notifyDataSetChanged();
                    Toast.makeText(CircleConnectionsActivity.this, "Connection request sent to " + contact.name, Toast.LENGTH_SHORT).show();
                });
    }

    private void acceptConnectionRequest(ContactMatcher.ContactItem contact) {
        String currentUid = mAuth.getUid();
        if (currentUid == null || contact.uid == null) return;

        Map<String, Object> dataAccepted = new HashMap<>();
        dataAccepted.put("connectedUid", contact.uid);
        dataAccepted.put("status", "accepted");
        dataAccepted.put("updatedAt", FieldValue.serverTimestamp());

        Map<String, Object> dataOther = new HashMap<>();
        dataOther.put("connectedUid", currentUid);
        dataOther.put("status", "accepted");
        dataOther.put("updatedAt", FieldValue.serverTimestamp());

        db.collection("Users").document(currentUid).collection("connections").document(contact.uid).set(dataAccepted);
        db.collection("Users").document(contact.uid).collection("connections").document(currentUid).set(dataOther)
                .addOnSuccessListener(aVoid -> {
                    connectionStatuses.put(contact.uid, "accepted");
                    adapter.notifyDataSetChanged();
                    Toast.makeText(CircleConnectionsActivity.this, "Connected with " + contact.name + "!", Toast.LENGTH_SHORT).show();
                });
    }

    private void inviteContact(ContactMatcher.ContactItem contact) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, "Join me on SafeRoute — AI-powered safety navigation app for women. Download here: https://saferoute.app");
        startActivity(Intent.createChooser(intent, "Invite " + contact.name + " to SafeRoute"));
    }

    static class ContactDisplayItem {
        boolean isHeader;
        String headerTitle;
        ContactMatcher.ContactItem contact;

        ContactDisplayItem(String headerTitle, boolean isHeader) {
            this.headerTitle = headerTitle;
            this.isHeader = isHeader;
        }

        ContactDisplayItem(ContactMatcher.ContactItem contact) {
            this.contact = contact;
            this.isHeader = false;
        }
    }

    class ContactsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int TYPE_HEADER = 0;
        private static final int TYPE_ITEM = 1;

        private final List<ContactDisplayItem> items;

        ContactsAdapter(List<ContactDisplayItem> items) {
            this.items = items;
        }

        @Override
        public int getItemViewType(int position) {
            return items.get(position).isHeader ? TYPE_HEADER : TYPE_ITEM;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_HEADER) {
                View v = LayoutInflater.from(parent.getContext()).inflate(android.R.layout.simple_list_item_1, parent, false);
                TextView tv = v.findViewById(android.R.id.text1);
                tv.setTextColor(Color.parseColor("#00A896"));
                tv.setTextSize(14f);
                tv.setTypeface(null, android.graphics.Typeface.BOLD);
                tv.setPadding(16, 24, 16, 8);
                return new HeaderViewHolder(v);
            } else {
                View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_circle_contact, parent, false);
                return new ItemViewHolder(v);
            }
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ContactDisplayItem item = items.get(position);
            if (holder instanceof HeaderViewHolder) {
                ((HeaderViewHolder) holder).tvHeader.setText(item.headerTitle);
            } else if (holder instanceof ItemViewHolder) {
                ItemViewHolder h = (ItemViewHolder) holder;
                ContactMatcher.ContactItem c = item.contact;
                h.tvName.setText(c.name);

                if (c.isOnSafeRoute) {
                    String status = connectionStatuses.get(c.uid);
                    if ("accepted".equals(status)) {
                        h.tvSubtitle.setText("Connected in My Circle ✓");
                        h.btnAction.setText("Connected");
                        h.btnAction.setEnabled(false);
                        h.btnAction.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#1F3A52")));
                    } else if ("pending_sent".equals(status)) {
                        h.tvSubtitle.setText("Connection Pending...");
                        h.btnAction.setText("Sent");
                        h.btnAction.setEnabled(false);
                        h.btnAction.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#1F3A52")));
                    } else if ("pending_received".equals(status)) {
                        h.tvSubtitle.setText("Sent you a circle request");
                        h.btnAction.setText("Accept");
                        h.btnAction.setEnabled(true);
                        h.btnAction.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896")));
                        h.btnAction.setOnClickListener(v -> acceptConnectionRequest(c));
                    } else {
                        h.tvSubtitle.setText("Uses SafeRoute");
                        h.btnAction.setText("Connect");
                        h.btnAction.setEnabled(true);
                        h.btnAction.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896")));
                        h.btnAction.setOnClickListener(v -> sendConnectionRequest(c));
                    }
                } else {
                    h.tvSubtitle.setText(c.phone != null ? c.phone : "Not on app");
                    h.btnAction.setText("Invite");
                    h.btnAction.setEnabled(true);
                    h.btnAction.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#6C5CE7")));
                    h.btnAction.setOnClickListener(v -> inviteContact(c));
                }
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class HeaderViewHolder extends RecyclerView.ViewHolder {
            TextView tvHeader;

            HeaderViewHolder(View v) {
                super(v);
                tvHeader = v.findViewById(android.R.id.text1);
            }
        }

        class ItemViewHolder extends RecyclerView.ViewHolder {
            TextView tvName, tvSubtitle;
            com.google.android.material.button.MaterialButton btnAction;

            ItemViewHolder(View v) {
                super(v);
                tvName = v.findViewById(R.id.tvContactName);
                tvSubtitle = v.findViewById(R.id.tvContactSubtitle);
                btnAction = v.findViewById(R.id.btnActionButton);
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TopHeaderBinder.unbind(headerListener);
    }
}
