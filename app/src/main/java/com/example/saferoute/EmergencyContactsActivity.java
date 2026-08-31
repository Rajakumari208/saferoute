package com.example.saferoute;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.telephony.PhoneNumberUtils;
import android.telephony.SmsManager;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class EmergencyContactsActivity extends AppCompatActivity {

    private RecyclerView rvContacts;
    private ContactAdapter adapter;
    private List<Contact> contactList;
    private FirebaseFirestore db;
    private String userId;
    private EmergencyContactRepository contactRepository;

    private EditText activeEtName;
    private EditText activeEtPhone;
    private String activePhotoUri;
    private Contact pendingTestContact;
    private String pendingPhoneCall;
    private TopHeaderBinder.HeaderRegistration headerListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_emergency_contacts);

        EdgeToEdgeHelper.applyBottomInset(findViewById(R.id.rvContacts));
        EdgeToEdgeHelper.applyBottomMarginInset(findViewById(R.id.btnAddContact));

        rvContacts = findViewById(R.id.rvContacts);
        com.google.android.material.floatingactionbutton.FloatingActionButton btnAdd = findViewById(R.id.btnAddContact);

        db = FirebaseFirestore.getInstance();
        userId = FirebaseAuth.getInstance().getUid();
        contactRepository = new EmergencyContactRepository();

        // Bind top header
        View topHeader = findViewById(R.id.topHeaderLayout);
        if (topHeader != null) {
            headerListener = TopHeaderBinder.bind(this, topHeader, "Emergency Contacts", false);
            View bell = topHeader.findViewById(R.id.notificationBellContainer);
            if (bell != null) bell.setVisibility(View.GONE);
            View greeting = topHeader.findViewById(R.id.headerTextContainer);
            if (greeting != null) greeting.setVisibility(View.GONE);
        }

        contactList = new ArrayList<>();
        adapter = new ContactAdapter(contactList);
        rvContacts.setLayoutManager(new LinearLayoutManager(this));
        rvContacts.setAdapter(adapter);

        loadContacts();

        btnAdd.setOnClickListener(v -> showContactDialog(null));
        setupSwipeToDelete();

        if (getIntent().getBooleanExtra("OPEN_ADD_DIALOG", false)) {
            showContactDialog(null);
        }

        AccessibilityStyleHelper.apply(this);
    }

    private void loadContacts() {
        if (userId == null) return;
        contactRepository.getEmergencyContacts(userId, new EmergencyContactRepository.ContactsCallback() {
            @Override
            public void onSuccess(List<Contact> contacts) {
                contactList.clear();
                Contact primary = null;
                List<Contact> nonPrimary = new ArrayList<>();
                for (Contact contact : contacts) {
                    if (contact.isPrimary) {
                        primary = contact;
                    } else {
                        nonPrimary.add(contact);
                    }
                }
                if (primary != null) {
                    contactList.add(primary);
                }
                contactList.addAll(nonPrimary);
                adapter.notifyDataSetChanged();
                
                View emptyView = findViewById(R.id.tvEmptyState);
                if (emptyView != null) {
                    emptyView.setVisibility(contactList.isEmpty() ? View.VISIBLE : View.GONE);
                }
            }

            @Override
            public void onFailure(Throwable t) {
                Toast.makeText(EmergencyContactsActivity.this, "Failed to load contacts: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showContactDialog(@Nullable Contact contact) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_add_contact, null);
        EditText etName = view.findViewById(R.id.etName);
        EditText etPhone = view.findViewById(R.id.etPhone);
        Button btnPickContact = view.findViewById(R.id.btnPickContact);
        Spinner spinnerRelationship = view.findViewById(R.id.spinnerRelationship);
        SwitchMaterial switchPrimary = view.findViewById(R.id.switchPrimary);

        String[] relationships = {"Family", "Friend", "Partner", "Other"};
        ArrayAdapter<String> spinAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, relationships);
        spinnerRelationship.setAdapter(spinAdapter);

        activePhotoUri = null;

        if (contact != null) {
            etName.setText(contact.name);
            etPhone.setText(contact.phone);
            int index = java.util.Arrays.asList(relationships).indexOf(contact.relationship);
            if (index >= 0) spinnerRelationship.setSelection(index);
            switchPrimary.setChecked(contact.isPrimary);
            activePhotoUri = contact.photoUri;
        }

        btnPickContact.setOnClickListener(v -> {
            activeEtName = etName;
            activeEtPhone = etPhone;
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.READ_CONTACTS}, 101);
            } else {
                launchContactPicker();
            }
        });

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(contact == null ? "Add Contact" : "Edit Contact")
                .setView(view)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null)
                .create();

        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = etName.getText().toString().trim();
            String phone = etPhone.getText().toString().trim();
            String relationship = spinnerRelationship.getSelectedItem().toString();
            boolean isPrimary = switchPrimary.isChecked();

            if (TextUtils.isEmpty(name)) {
                etName.setError("Name required");
                return;
            }
            if (TextUtils.isEmpty(phone) || !PhoneNumberUtils.isGlobalPhoneNumber(phone) || phone.replaceAll("[^0-9]", "").length() < 7) {
                etPhone.setError("Valid phone number required (min 7 digits)");
                return;
            }

            for (Contact c : contactList) {
                if ((contact == null || !c.id.equals(contact.id)) && c.phone.replaceAll("[^0-9]", "").equals(phone.replaceAll("[^0-9]", ""))) {
                    etPhone.setError("Contact already exists with this phone number");
                    return;
                }
            }

            saveContact(contact != null ? contact.id : null, name, phone, relationship, isPrimary, activePhotoUri, contact != null ? contact.lastTestedTimestamp : 0);
            dialog.dismiss();
        });
    }

    private void launchContactPicker() {
        Intent intent = new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
        startActivityForResult(intent, 102);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 102 && resultCode == RESULT_OK && data != null) {
            Uri contactUri = data.getData();
            String[] projection = new String[]{
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.PHOTO_URI
            };
            try (Cursor cursor = getContentResolver().query(contactUri, projection, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
                    int nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
                    int photoIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI);

                    String number = cursor.getString(numberIndex);
                    String name = cursor.getString(nameIndex);
                    String photo = photoIndex >= 0 ? cursor.getString(photoIndex) : null;

                    if (activeEtName != null) activeEtName.setText(name);
                    if (activeEtPhone != null) activeEtPhone.setText(number);
                    activePhotoUri = photo;
                }
            } catch (Exception e) {
                Toast.makeText(this, "Failed to read contact details", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void saveContact(String id, String name, String phone, String relationship, boolean isPrimary, String photoUri, long lastTestedVal) {
        if (userId == null) return;

        if (isPrimary) {
            db.collection("Users").document(userId).collection("EmergencyContacts")
                    .whereEqualTo("isPrimary", true)
                    .get()
                    .addOnSuccessListener(queryDocumentSnapshots -> {
                        WriteBatch batch = db.batch();
                        for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                            if (id == null || !doc.getId().equals(id)) {
                                batch.update(doc.getReference(), "isPrimary", false);
                            }
                        }

                        Map<String, Object> data = new HashMap<>();
                        data.put("name", name);
                        data.put("phone", phone);
                        data.put("relationship", relationship);
                        data.put("isPrimary", isPrimary);
                        data.put("photoUri", photoUri);
                        data.put("lastTestedTimestamp", lastTestedVal);

                        com.google.firebase.firestore.DocumentReference contactRef;
                        if (id == null) {
                            contactRef = db.collection("Users").document(userId).collection("EmergencyContacts").document();
                        } else {
                            contactRef = db.collection("Users").document(userId).collection("EmergencyContacts").document(id);
                        }
                        batch.set(contactRef, data);

                        batch.commit().addOnSuccessListener(aVoid -> {
                            NotificationHelper.postNotification("contact_added", "🛡️ New primary contact added: " + name);
                            loadContacts();
                        });
                    });
        } else {
            Contact contactObj = new Contact(id, name, phone, relationship, isPrimary, photoUri, lastTestedVal);
            contactRepository.saveEmergencyContact(userId, contactObj, new EmergencyContactRepository.ActionCallback() {
                @Override
                public void onSuccess() {
                    if (id == null) {
                        NotificationHelper.postNotification("contact_added", "👤 New trusted contact added: " + name);
                    }
                    loadContacts();
                }

                @Override
                public void onFailure(Throwable t) {
                    Toast.makeText(EmergencyContactsActivity.this, "Save failed: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                }
            });
        }
    }

    private void deleteContact(String id, String name) {
        if (userId == null) return;
        contactRepository.deleteEmergencyContact(userId, id, new EmergencyContactRepository.ActionCallback() {
            @Override
            public void onSuccess() {
                NotificationHelper.postNotification("contact_removed", "🗑️ Trusted contact removed: " + name);
                loadContacts();
            }

            @Override
            public void onFailure(Throwable t) {
                Toast.makeText(EmergencyContactsActivity.this, "Delete failed: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void sendTestAlert(Contact contact) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.SEND_SMS}, 103);
            pendingTestContact = contact;
            return;
        }

        try {
            SmsManager smsManager = SmsManager.getDefault();
            String currentUserName = "Companion";
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user != null) {
                currentUserName = user.getEmail() != null ? user.getEmail() : "Companion";
            }
            String message = "This is a test alert from " + currentUserName + "'s SafeRoute app — no action needed.";
            smsManager.sendTextMessage(contact.phone, null, message, null, null);

            long now = System.currentTimeMillis();
            contact.lastTestedTimestamp = now;

            if (userId != null) {
                contactRepository.saveEmergencyContact(userId, contact, new EmergencyContactRepository.ActionCallback() {
                    @Override
                    public void onSuccess() {
                        loadContacts();
                    }

                    @Override
                    public void onFailure(Throwable t) {
                        // ignore failures for test timestamp logs
                    }
                });
            }

            Toast.makeText(this, "Test alert sent to " + contact.name, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to send: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void setupSwipeToDelete() {
        ItemTouchHelper.SimpleCallback swipeCallback = new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
                return false;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                int position = viewHolder.getAdapterPosition();
                Contact contactToDelete = contactList.get(position);

                contactList.remove(position);
                adapter.notifyItemRemoved(position);

                Snackbar.make(rvContacts, contactToDelete.name + " deleted", Snackbar.LENGTH_LONG)
                        .setAction("UNDO", v -> {
                            contactList.add(position, contactToDelete);
                            adapter.notifyItemInserted(position);
                        })
                        .addCallback(new Snackbar.BaseCallback<Snackbar>() {
                            @Override
                            public void onDismissed(Snackbar transientBottomBar, int event) {
                                if (event != DISMISS_EVENT_ACTION) {
                                    deleteContact(contactToDelete.id, contactToDelete.name);
                                }
                            }
                        })
                        .show();
            }
        };
        new ItemTouchHelper(swipeCallback).attachToRecyclerView(rvContacts);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 101) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                launchContactPicker();
            } else {
                Toast.makeText(this, "Contacts permission required", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == 103) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (pendingTestContact != null) {
                    sendTestAlert(pendingTestContact);
                    pendingTestContact = null;
                }
            } else {
                Toast.makeText(this, "SMS permission required to send test", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == 205) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (pendingPhoneCall != null) {
                    callContact(pendingPhoneCall);
                    pendingPhoneCall = null;
                }
            } else {
                Toast.makeText(this, "CALL_PHONE permission is required to call contacts directly.", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private String formatLastTested(long timestamp) {
        if (timestamp == 0) return "Never tested";
        long diff = System.currentTimeMillis() - timestamp;
        if (diff < 60000) return "Last tested: Just now";
        if (diff < 3600000) return "Last tested: " + (diff / 60000) + "m ago";
        if (diff < 86400000) return "Last tested: " + (diff / 3600000) + "h ago";
        return "Last tested: " + (diff / 86400000) + " days ago";
    }

    private void togglePrimaryStatus(Contact contact) {
        if (userId == null) return;
        boolean newPrimary = !contact.isPrimary;
        if (newPrimary) {
            db.collection("Users").document(userId).collection("EmergencyContacts")
                    .whereEqualTo("isPrimary", true)
                    .get()
                    .addOnSuccessListener(queryDocumentSnapshots -> {
                        WriteBatch batch = db.batch();
                        for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                            batch.update(doc.getReference(), "isPrimary", false);
                        }
                        batch.update(db.collection("Users").document(userId)
                                .collection("EmergencyContacts").document(contact.id), "isPrimary", true);
                        batch.commit().addOnSuccessListener(aVoid -> loadContacts());
                    });
        } else {
            db.collection("Users").document(userId).collection("EmergencyContacts").document(contact.id)
                    .update("isPrimary", false)
                    .addOnSuccessListener(aVoid -> loadContacts());
        }
    }

    private void callContact(String phone) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CALL_PHONE}, 205);
            pendingPhoneCall = phone;
        } else {
            Intent callIntent = new Intent(Intent.ACTION_CALL);
            callIntent.setData(Uri.parse("tel:" + phone));
            startActivity(callIntent);
        }
    }

    private void sendSmsIntent(String phone) {
        try {
            Intent smsIntent = new Intent(Intent.ACTION_SENDTO);
            smsIntent.setData(Uri.parse("smsto:" + phone));
            smsIntent.putExtra("sms_body", "Hi, I am using SafeRoute.");
            startActivity(smsIntent);
        } catch (Exception e) {
            Toast.makeText(this, "Failed to launch SMS: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TopHeaderBinder.unbind(headerListener);
    }

    class ContactAdapter extends RecyclerView.Adapter<ContactAdapter.ViewHolder> {
        private List<Contact> list;

        ContactAdapter(List<Contact> list) {
            this.list = list;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_contact, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Contact c = list.get(position);
            holder.tvName.setText(c.name);
            holder.tvPhone.setText(c.phone);

            if (c.name != null && !c.name.trim().isEmpty()) {
                holder.tvAvatarInitials.setText(String.valueOf(c.name.trim().charAt(0)).toUpperCase());
            } else {
                holder.tvAvatarInitials.setText("C");
            }

            holder.tvRelationshipChip.setText(c.relationship);
            holder.tvPrimaryBadge.setVisibility(c.isPrimary ? View.VISIBLE : View.GONE);
            if (holder.viewPrimaryIndicator != null) {
                holder.viewPrimaryIndicator.setVisibility(c.isPrimary ? View.VISIBLE : View.GONE);
            }
            holder.tvLastTested.setText(formatLastTested(c.lastTestedTimestamp));

            // Bind Direct Call
            holder.btnCallContact.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                callContact(c.phone);
            });

            // Bind Overflow Menu Options
            holder.btnContactOverflow.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                android.widget.PopupMenu popup = new android.widget.PopupMenu(EmergencyContactsActivity.this, holder.btnContactOverflow);
                popup.getMenu().add("Send SMS");
                popup.getMenu().add("Set as Primary");
                popup.getMenu().add("Edit");
                popup.getMenu().add("Remove");
                popup.setOnMenuItemClickListener(item -> {
                    String title = item.getTitle().toString();
                    if ("Send SMS".equals(title)) {
                        sendSmsIntent(c.phone);
                    } else if ("Set as Primary".equals(title)) {
                        togglePrimaryStatus(c);
                    } else if ("Edit".equals(title)) {
                        showContactDialog(c);
                    } else if ("Remove".equals(title)) {
                        new MaterialAlertDialogBuilder(EmergencyContactsActivity.this)
                                .setTitle("Delete Contact")
                                .setMessage("Are you sure you want to remove " + c.name + "?")
                                .setPositiveButton("Remove", (dialog, which) -> deleteContact(c.id, c.name))
                                .setNegativeButton("Cancel", null)
                                .show();
                    }
                    return true;
                });
                popup.show();
            });

            holder.itemView.setOnClickListener(v -> showContactDialog(c));
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvName, tvPhone, tvAvatarInitials, tvRelationshipChip, tvPrimaryBadge, tvLastTested;
            View viewPrimaryIndicator;
            ImageView btnCallContact, btnContactOverflow;

            ViewHolder(View v) {
                super(v);
                tvName = v.findViewById(R.id.tvName);
                tvPhone = v.findViewById(R.id.tvPhone);
                tvAvatarInitials = v.findViewById(R.id.tvAvatarInitials);
                tvRelationshipChip = v.findViewById(R.id.tvRelationshipChip);
                tvPrimaryBadge = v.findViewById(R.id.tvPrimaryBadge);
                tvLastTested = v.findViewById(R.id.tvLastTested);
                viewPrimaryIndicator = v.findViewById(R.id.viewPrimaryIndicator);
                btnCallContact = v.findViewById(R.id.btnCallContact);
                btnContactOverflow = v.findViewById(R.id.btnContactOverflow);
            }
        }
    }
}
