package com.example.saferoute;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.bottomsheet.BottomSheetDialog;

public class PermissionRationaleDialog {

    public static void show(Context context, String title, String message, int iconRes, Runnable onContinue) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View v = LayoutInflater.from(context).inflate(R.layout.dialog_permission_rationale, null);

        ImageView ivIcon = v.findViewById(R.id.ivPermissionIcon);
        TextView tvTitle = v.findViewById(R.id.tvPermissionTitle);
        TextView tvMessage = v.findViewById(R.id.tvPermissionMessage);
        Button btnContinue = v.findViewById(R.id.btnGrantPermission);
        Button btnCancel = v.findViewById(R.id.btnCancelPermission);

        if (iconRes != 0) ivIcon.setImageResource(iconRes);
        if (title != null) tvTitle.setText(title);
        if (message != null) tvMessage.setText(message);

        btnContinue.setOnClickListener(view -> {
            dialog.dismiss();
            if (onContinue != null) onContinue.run();
        });

        btnCancel.setOnClickListener(view -> dialog.dismiss());

        dialog.setContentView(v);
        dialog.show();
    }
}
