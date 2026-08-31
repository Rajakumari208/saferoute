package com.example.saferoute;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.os.Build;
import android.telephony.SmsManager;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.util.List;

public class SmsSenderHelper {

    public static boolean isNetworkAvailable(Context context) {
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Network network = cm.getActiveNetwork();
            if (network == null) return false;
            NetworkCapabilities capabilities = cm.getNetworkCapabilities(network);
            return capabilities != null && (
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            );
        } else {
            NetworkInfo activeNetwork = cm.getActiveNetworkInfo();
            return activeNetwork != null && activeNetwork.isConnectedOrConnecting();
        }
    }

    public static void sendOrQueueSms(Context context, String uid, String message) {
        if (isNetworkAvailable(context)) {
            sendSmsToContacts(context, uid, message);
        } else {
            queueSmsOffline(context, uid, message);
        }
    }

    private static void sendSmsToContacts(Context context, String uid, String message) {
        FirebaseFirestore.getInstance().collection("Users").document(uid).collection("EmergencyContacts")
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    if (queryDocumentSnapshots.isEmpty()) {
                        Toast.makeText(context, "No emergency contacts found!", Toast.LENGTH_LONG).show();
                        return;
                    }

                    String primaryPhone = null;
                    java.util.List<String> otherPhones = new java.util.ArrayList<>();
                    for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                        String phone = doc.getString("phone");
                        Boolean isPrimary = doc.getBoolean("isPrimary");
                        if (phone != null) {
                            if (isPrimary != null && isPrimary) {
                                primaryPhone = phone;
                            } else {
                                otherPhones.add(phone);
                            }
                        }
                    }

                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        Toast.makeText(context, "SMS Permission not granted. Cannot send alerts.", Toast.LENGTH_LONG).show();
                        return;
                    }

                    SmsManager smsManager = SmsManager.getDefault();
                    if (primaryPhone != null) {
                        smsManager.sendTextMessage(primaryPhone, null, message, null, null);
                    }
                    for (String phone : otherPhones) {
                        smsManager.sendTextMessage(phone, null, message, null, null);
                    }
                    Toast.makeText(context, "SOS Alerts sent!", Toast.LENGTH_LONG).show();

                    if (primaryPhone != null) {
                        autoCallPrimary(context, primaryPhone);
                    }
                })
                .addOnFailureListener(e -> {
                    queueSmsOffline(context, uid, message);
                });
    }

    private static void queueSmsOffline(Context context, String uid, String message) {
        FirebaseFirestore.getInstance().collection("Users").document(uid).collection("EmergencyContacts")
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    if (queryDocumentSnapshots.isEmpty()) {
                        saveQueuedSms(context, "Unknown", message);
                        Toast.makeText(context, "No connections. SOS queued.", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    String primaryPhone = null;
                    java.util.List<String> otherPhones = new java.util.ArrayList<>();
                    for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                        String phone = doc.getString("phone");
                        Boolean isPrimary = doc.getBoolean("isPrimary");
                        if (phone != null) {
                            if (isPrimary != null && isPrimary) {
                                primaryPhone = phone;
                            } else {
                                otherPhones.add(phone);
                            }
                        }
                    }

                    if (primaryPhone != null) {
                        saveQueuedSms(context, primaryPhone, message);
                    }
                    for (String phone : otherPhones) {
                        saveQueuedSms(context, phone, message);
                    }
                    Toast.makeText(context, "No network. SOS queued for retry once online.", Toast.LENGTH_LONG).show();

                    if (primaryPhone != null) {
                        autoCallPrimary(context, primaryPhone);
                    }
                })
                .addOnFailureListener(e -> {
                    saveQueuedSms(context, "Unknown", message);
                    Toast.makeText(context, "No network. SOS queued.", Toast.LENGTH_LONG).show();
                });
    }

    private static void autoCallPrimary(Context context, String phone) {
        android.content.Intent callIntent = new android.content.Intent(android.content.Intent.ACTION_CALL);
        callIntent.setData(android.net.Uri.parse("tel:" + phone));
        callIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            context.startActivity(callIntent);
        } else {
            android.content.Intent dialIntent = new android.content.Intent(android.content.Intent.ACTION_DIAL);
            dialIntent.setData(android.net.Uri.parse("tel:" + phone));
            dialIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(dialIntent);
        }
    }

    private static void saveQueuedSms(Context context, String phone, String message) {
        new Thread(() -> {
            SafetyCacheDb db = SafetyCacheDb.getInstance(context);
            db.queuedSmsDao().insert(new QueuedSms(phone, message));
        }).start();
    }

    public static void retrySendingQueuedSms(Context context) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return;
        }
        new Thread(() -> {
            SafetyCacheDb db = SafetyCacheDb.getInstance(context);
            List<QueuedSms> queuedList = db.queuedSmsDao().getAll();
            if (queuedList.isEmpty()) return;

            SmsManager smsManager = SmsManager.getDefault();
            for (QueuedSms queued : queuedList) {
                if (!"Unknown".equals(queued.phone)) {
                    smsManager.sendTextMessage(queued.phone, null, queued.message, null, null);
                }
                db.queuedSmsDao().delete(queued);
            }
        }).start();
    }

    private static ConnectivityManager.NetworkCallback globalNetworkCallback;

    public static void registerNetworkCallback(Context context) {
        if (globalNetworkCallback != null) return; // Already registered

        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            globalNetworkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(@NonNull Network network) {
                    super.onAvailable(network);
                    retrySendingQueuedSms(context);
                }
            };
            cm.registerDefaultNetworkCallback(globalNetworkCallback);
        }
    }

    public static void sendCheckInSmsToPrimary(Context context, String uid, String message) {
        if (uid == null) {
            Toast.makeText(context, "No active user session to send Check-in SMS", Toast.LENGTH_SHORT).show();
            return;
        }
        FirebaseFirestore.getInstance().collection("Users").document(uid).collection("EmergencyContacts")
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    if (queryDocumentSnapshots.isEmpty()) {
                        Toast.makeText(context, "No contacts found to send check-in!", Toast.LENGTH_LONG).show();
                        return;
                    }

                    String targetPhone = null;
                    for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                        String phone = doc.getString("phone");
                        Boolean isPrimary = doc.getBoolean("isPrimary");
                        if (phone != null) {
                            if (isPrimary != null && isPrimary) {
                                targetPhone = phone;
                                break;
                            }
                            if (targetPhone == null) {
                                targetPhone = phone;
                            }
                        }
                    }

                    if (targetPhone != null) {
                        if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            Toast.makeText(context, "SMS Permission required for check-in", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        try {
                            SmsManager smsManager = SmsManager.getDefault();
                            smsManager.sendTextMessage(targetPhone, null, message, null, null);
                            Toast.makeText(context, "Check-in SMS sent to " + targetPhone, Toast.LENGTH_LONG).show();
                        } catch (Exception e) {
                            Toast.makeText(context, "SMS Send Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                            SafetyCacheDb.getInstance(context).queuedSmsDao().insert(new QueuedSms(targetPhone, message));
                        }
                    } else {
                        Toast.makeText(context, "No phone number found for contacts!", Toast.LENGTH_SHORT).show();
                    }
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(context, "Firestore error fetching contacts for check-in", Toast.LENGTH_SHORT).show();
                });
    }
}
