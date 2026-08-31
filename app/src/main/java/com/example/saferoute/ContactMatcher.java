package com.example.saferoute;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.util.Log;

import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ContactMatcher {

    private static final String TAG = "ContactMatcher";

    public static class ContactItem {
        public String name;
        public String phone;
        public String phoneHash;
        public String uid; // Null if not on SafeRoute
        public boolean isOnSafeRoute;

        public ContactItem(String name, String phone, String phoneHash) {
            this.name = name;
            this.phone = phone;
            this.phoneHash = phoneHash;
            this.isOnSafeRoute = false;
        }
    }

    public interface MatchCallback {
        void onMatchesFound(List<ContactItem> matchedContacts, List<ContactItem> unMatchedContacts);
        void onError(Exception e);
    }

    public static void findSafeRouteContacts(Context context, MatchCallback callback) {
        new Thread(() -> {
            try {
                List<ContactItem> allContacts = readDeviceContacts(context);
                if (allContacts.isEmpty()) {
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                            callback.onMatchesFound(new ArrayList<>(), new ArrayList<>())
                    );
                    return;
                }

                Map<String, ContactItem> hashMap = new HashMap<>();
                List<String> hashesList = new ArrayList<>();
                Set<String> addedHashes = new HashSet<>();

                for (ContactItem item : allContacts) {
                    if (item.phoneHash != null && !item.phoneHash.isEmpty()) {
                        hashMap.put(item.phoneHash, item);
                        if (!addedHashes.contains(item.phoneHash)) {
                            addedHashes.add(item.phoneHash);
                            hashesList.add(item.phoneHash);
                        }
                    }
                }

                FirebaseFirestore db = FirebaseFirestore.getInstance();
                List<ContactItem> matched = new ArrayList<>();
                Set<String> matchedHashes = new HashSet<>();

                // Process in batches of 30 due to Firestore 'in' query limitations
                int batchSize = 30;
                int totalBatches = (int) Math.ceil((double) hashesList.size() / batchSize);
                final int[] completedBatches = {0};

                if (hashesList.isEmpty()) {
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                            callback.onMatchesFound(matched, allContacts)
                    );
                    return;
                }

                for (int i = 0; i < hashesList.size(); i += batchSize) {
                    int end = Math.min(i + batchSize, hashesList.size());
                    List<String> batch = hashesList.subList(i, end);

                    db.collection("userPhoneHashes")
                            .whereIn("phoneHash", batch)
                            .get()
                            .addOnSuccessListener(querySnapshots -> {
                                for (DocumentSnapshot doc : querySnapshots) {
                                    String hash = doc.getString("phoneHash");
                                    String uid = doc.getString("uid");
                                    if (hash != null && uid != null && hashMap.containsKey(hash)) {
                                        ContactItem contact = hashMap.get(hash);
                                        if (contact != null) {
                                            contact.isOnSafeRoute = true;
                                            contact.uid = uid;
                                            matched.add(contact);
                                            matchedHashes.add(hash);
                                        }
                                    }
                                }

                                synchronized (completedBatches) {
                                    completedBatches[0]++;
                                    if (completedBatches[0] >= totalBatches) {
                                        List<ContactItem> unmatched = new ArrayList<>();
                                        for (ContactItem item : allContacts) {
                                            if (!matchedHashes.contains(item.phoneHash)) {
                                                unmatched.add(item);
                                            }
                                        }
                                        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                                                callback.onMatchesFound(matched, unmatched)
                                        );
                                    }
                                }
                            })
                            .addOnFailureListener(e -> {
                                Log.w(TAG, "Batch query failed", e);
                                synchronized (completedBatches) {
                                    completedBatches[0]++;
                                    if (completedBatches[0] >= totalBatches) {
                                        List<ContactItem> unmatched = new ArrayList<>();
                                        for (ContactItem item : allContacts) {
                                            if (!matchedHashes.contains(item.phoneHash)) {
                                                unmatched.add(item);
                                            }
                                        }
                                        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                                                callback.onMatchesFound(matched, unmatched)
                                        );
                                    }
                                }
                            });
                }
            } catch (Exception e) {
                Log.e(TAG, "Error matching contacts", e);
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> callback.onError(e));
            }
        }).start();
    }

    private static List<ContactItem> readDeviceContacts(Context context) {
        List<ContactItem> list = new ArrayList<>();
        ContentResolver cr = context.getContentResolver();
        Cursor cursor = cr.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                }, null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC");

        if (cursor != null) {
            Set<String> seenPhones = new HashSet<>();
            int nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
            int numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);

            while (cursor.moveToNext()) {
                String name = nameIdx >= 0 ? cursor.getString(nameIdx) : "Contact";
                String number = numberIdx >= 0 ? cursor.getString(numberIdx) : "";
                String normalized = PhoneHashUtils.normalizePhoneNumber(number);

                if (!normalized.isEmpty() && !seenPhones.contains(normalized)) {
                    seenPhones.add(normalized);
                    String hash = PhoneHashUtils.sha256(normalized);
                    list.add(new ContactItem(name, number, hash));
                }
            }
            cursor.close();
        }
        return list;
    }
}
