package com.example.saferoute;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class EmergencyContactRepositoryTest {

    static class MockEmergencyContactRepository extends EmergencyContactRepository {
        private final List<Contact> contacts = new ArrayList<>();
        private final boolean fail;

        public MockEmergencyContactRepository(boolean fail) {
            super(null);
            this.fail = fail;
        }

        @Override
        public void getEmergencyContacts(String userId, ContactsCallback callback) {
            if (fail) {
                callback.onFailure(new Exception("Firestore error"));
            } else {
                callback.onSuccess(contacts);
            }
        }

        @Override
        public void saveEmergencyContact(String userId, Contact contact, ActionCallback callback) {
            if (fail) {
                callback.onFailure(new Exception("Write error"));
            } else {
                if (contact.id == null || contact.id.isEmpty()) {
                    contact.id = "mock-id-" + (contacts.size() + 1);
                }
                contacts.add(contact);
                callback.onSuccess();
            }
        }

        @Override
        public void deleteEmergencyContact(String userId, String contactId, ActionCallback callback) {
            if (fail) {
                callback.onFailure(new Exception("Delete error"));
            } else {
                contacts.removeIf(c -> c.id.equals(contactId));
                callback.onSuccess();
            }
        }
    }

    @Test
    public void testSaveAndGetContacts() {
        MockEmergencyContactRepository repo = new MockEmergencyContactRepository(false);
        Contact contact = new Contact("c-1", "John", "123456", "Friend", true, null, 0);

        repo.saveEmergencyContact("user-1", contact, new EmergencyContactRepository.ActionCallback() {
            @Override
            public void onSuccess() {
                // pass
            }

            @Override
            public void onFailure(Throwable t) {
                fail(t.getMessage());
            }
        });

        repo.getEmergencyContacts("user-1", new EmergencyContactRepository.ContactsCallback() {
            @Override
            public void onSuccess(List<Contact> contacts) {
                assertEquals(1, contacts.size());
                assertEquals("John", contacts.get(0).name);
            }

            @Override
            public void onFailure(Throwable t) {
                fail(t.getMessage());
            }
        });
    }

    @Test
    public void testDeleteContact() {
        MockEmergencyContactRepository repo = new MockEmergencyContactRepository(false);
        Contact contact = new Contact("c-1", "John", "123456", "Friend", true, null, 0);
        repo.contacts.add(contact);

        repo.deleteEmergencyContact("user-1", "c-1", new EmergencyContactRepository.ActionCallback() {
            @Override
            public void onSuccess() {
                // pass
            }

            @Override
            public void onFailure(Throwable t) {
                fail(t.getMessage());
            }
        });

        assertEquals(0, repo.contacts.size());
    }
}
