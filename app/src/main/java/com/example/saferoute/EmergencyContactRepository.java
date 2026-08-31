package com.example.saferoute;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import java.util.ArrayList;
import java.util.List;

public class EmergencyContactRepository {
    private final FirebaseFirestore db;

    public EmergencyContactRepository() {
        this.db = FirebaseFirestore.getInstance();
    }

    public EmergencyContactRepository(FirebaseFirestore db) {
        this.db = db;
    }

    public interface ContactsCallback {
        void onSuccess(List<Contact> contacts);
        void onFailure(Throwable t);
    }

    public interface ActionCallback {
        void onSuccess();
        void onFailure(Throwable t);
    }

    public void getEmergencyContacts(String userId, ContactsCallback callback) {
        db.collection("Users").document(userId).collection("EmergencyContacts")
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    List<Contact> list = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                        Contact c = doc.toObject(Contact.class);
                        if (c != null) {
                            c.id = doc.getId();
                            list.add(c);
                        }
                    }
                    callback.onSuccess(list);
                })
                .addOnFailureListener(callback::onFailure);
    }

    public void saveEmergencyContact(String userId, Contact contact, ActionCallback callback) {
        com.google.firebase.firestore.DocumentReference contactRef;
        if (contact.id == null || contact.id.isEmpty()) {
            contactRef = db.collection("Users").document(userId).collection("EmergencyContacts").document();
            contact.id = contactRef.getId();
        } else {
            contactRef = db.collection("Users").document(userId).collection("EmergencyContacts").document(contact.id);
        }
        contactRef.set(contact)
                .addOnSuccessListener(aVoid -> callback.onSuccess())
                .addOnFailureListener(callback::onFailure);
    }

    public void deleteEmergencyContact(String userId, String contactId, ActionCallback callback) {
        db.collection("Users").document(userId).collection("EmergencyContacts").document(contactId)
                .delete()
                .addOnSuccessListener(aVoid -> callback.onSuccess())
                .addOnFailureListener(callback::onFailure);
    }
}
