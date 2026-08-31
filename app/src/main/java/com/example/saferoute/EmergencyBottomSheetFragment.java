package com.example.saferoute;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;

import java.util.List;

public class EmergencyBottomSheetFragment extends BottomSheetDialogFragment {

    private String pendingPhoneNumberToCall = null;
    private TextView tvPrimaryContactName, tvPrimaryContactPhone;
    private Contact primaryContact = null;

    private final ActivityResultLauncher<String> requestCallPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(),
            isGranted -> {
                if (isGranted) {
                    if (pendingPhoneNumberToCall != null) {
                        makeDirectCall(pendingPhoneNumberToCall);
                    }
                } else {
                    if (pendingPhoneNumberToCall != null) {
                        makeDialerCall(pendingPhoneNumberToCall);
                    }
                    if (getActivity() != null && !ActivityCompat.shouldShowRequestPermissionRationale(getActivity(), Manifest.permission.CALL_PHONE)) {
                        showPermissionPermanentlyDeniedDialog();
                    } else {
                        Toast.makeText(getContext(), "Call permission denied. Opening dialer.", Toast.LENGTH_SHORT).show();
                    }
                }
            }
    );

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_emergency_bottom_sheet, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        tvPrimaryContactName = view.findViewById(R.id.tvPrimaryContactName);
        tvPrimaryContactPhone = view.findViewById(R.id.tvPrimaryContactPhone);

        View cvTriggerSos = view.findViewById(R.id.cvTriggerSos);
        View btnCallPolice = view.findViewById(R.id.btnCallPolice);
        View btnCallAmbulance = view.findViewById(R.id.btnCallAmbulance);
        View btnCallWomensHelpline = view.findViewById(R.id.btnCallWomensHelpline);
        View btnCallFire = view.findViewById(R.id.btnCallFire);
        View btnCallPrimaryContact = view.findViewById(R.id.btnCallPrimaryContact);

        if (cvTriggerSos != null) {
            EdgeToEdgeHelper.applyPressAnimation(cvTriggerSos);
            cvTriggerSos.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                dismiss();
                if (getActivity() != null) {
                    Intent intent = new Intent(requireContext(), SosCountdownActivity.class);
                    startActivity(intent);
                }
            });
        }

        if (btnCallPolice != null) {
            btnCallPolice.setOnClickListener(v -> initiateCall("100"));
        }
        if (btnCallAmbulance != null) {
            btnCallAmbulance.setOnClickListener(v -> initiateCall("108"));
        }
        if (btnCallWomensHelpline != null) {
            btnCallWomensHelpline.setOnClickListener(v -> initiateCall("1091"));
        }
        if (btnCallFire != null) {
            btnCallFire.setOnClickListener(v -> initiateCall("101"));
        }
        if (btnCallPrimaryContact != null) {
            btnCallPrimaryContact.setOnClickListener(v -> {
                if (primaryContact != null && primaryContact.phone != null && !primaryContact.phone.isEmpty()) {
                    initiateCall(primaryContact.phone);
                } else {
                    Toast.makeText(getContext(), "No primary contact configured. Opening Emergency Contacts.", Toast.LENGTH_SHORT).show();
                    startActivity(new Intent(requireContext(), EmergencyContactsActivity.class));
                }
            });
        }

        loadPrimaryEmergencyContact();
    }

    private void loadPrimaryEmergencyContact() {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            if (tvPrimaryContactName != null) tvPrimaryContactName.setText("Emergency Contacts");
            if (tvPrimaryContactPhone != null) tvPrimaryContactPhone.setText("Tap to add contacts");
            return;
        }

        new EmergencyContactRepository().getEmergencyContacts(uid, new EmergencyContactRepository.ContactsCallback() {
            @Override
            public void onSuccess(List<Contact> contacts) {
                if (!isAdded()) return;
                if (contacts != null && !contacts.isEmpty()) {
                    for (Contact c : contacts) {
                        if (c.isPrimary) {
                            primaryContact = c;
                            break;
                        }
                    }
                    if (primaryContact == null) {
                        primaryContact = contacts.get(0);
                    }

                    if (tvPrimaryContactName != null) tvPrimaryContactName.setText(primaryContact.name != null ? primaryContact.name : "Primary Contact");
                    if (tvPrimaryContactPhone != null) tvPrimaryContactPhone.setText(primaryContact.phone != null ? primaryContact.phone : "");
                } else {
                    if (tvPrimaryContactName != null) tvPrimaryContactName.setText("No Saved Contacts");
                    if (tvPrimaryContactPhone != null) tvPrimaryContactPhone.setText("Tap to manage emergency contacts");
                }
            }

            @Override
            public void onFailure(Throwable t) {
                if (!isAdded()) return;
                if (tvPrimaryContactName != null) tvPrimaryContactName.setText("Emergency Contacts");
                if (tvPrimaryContactPhone != null) tvPrimaryContactPhone.setText("Tap to manage contacts");
            }
        });
    }

    private void initiateCall(String phoneNumber) {
        if (phoneNumber == null || phoneNumber.trim().isEmpty()) return;
        pendingPhoneNumberToCall = phoneNumber;

        Context context = getContext();
        if (context == null) return;

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            makeDirectCall(phoneNumber);
        } else {
            requestCallPermissionLauncher.launch(Manifest.permission.CALL_PHONE);
        }
    }

    private void makeDirectCall(String phoneNumber) {
        try {
            Intent callIntent = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + phoneNumber));
            startActivity(callIntent);
        } catch (SecurityException e) {
            makeDialerCall(phoneNumber);
        } catch (Exception e) {
            Toast.makeText(getContext(), "Unable to place call: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void makeDialerCall(String phoneNumber) {
        try {
            Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phoneNumber));
            startActivity(dialIntent);
        } catch (Exception e) {
            Toast.makeText(getContext(), "Unable to open dialer", Toast.LENGTH_SHORT).show();
        }
    }

    private void showPermissionPermanentlyDeniedDialog() {
        Context context = getContext();
        if (context == null) return;

        new MaterialAlertDialogBuilder(context)
                .setTitle("Call Permission Required")
                .setMessage("Phone call permission is required to directly initiate emergency calls. Please enable Call Phone permission in App Settings.")
                .setPositiveButton("APP SETTINGS", (dialog, which) -> {
                    Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    Uri uri = Uri.fromParts("package", context.getPackageName(), null);
                    intent.setData(uri);
                    startActivity(intent);
                })
                .setNegativeButton("CANCEL", null)
                .show();
    }
}
