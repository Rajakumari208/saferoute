package com.example.saferoute;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.List;

public class QuickContactsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_ADD = 0;
    private static final int TYPE_CONTACT = 1;

    private final Context context;
    private final List<Contact> list;
    private final OnContactClickListener listener;

    public interface OnContactClickListener {
        void onContactClick(Contact contact);
        void onAddContactClick();
    }

    public QuickContactsAdapter(Context context, List<Contact> list, OnContactClickListener listener) {
        this.context = context;
        this.list = list;
        this.listener = listener;
    }

    @Override
    public int getItemViewType(int position) {
        return position == 0 ? TYPE_ADD : TYPE_CONTACT;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_quick_contact, parent, false);
        if (viewType == TYPE_ADD) {
            return new AddViewHolder(view);
        } else {
            return new ContactViewHolder(view);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (getItemViewType(position) == TYPE_ADD) {
            AddViewHolder addHolder = (AddViewHolder) holder;
            addHolder.tvName.setText("Add Contact");
            addHolder.ivAvatar.setImageResource(android.R.drawable.ic_input_add);
            addHolder.ivAvatar.setColorFilter(Color.parseColor("#0B0F2E")); // Dark navy on light teal background
            addHolder.ivAvatar.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896"))); // Teal Accent circle
            
            addHolder.itemView.setOnClickListener(v -> {
                if (listener != null) listener.onAddContactClick();
            });
        } else {
            ContactViewHolder contactHolder = (ContactViewHolder) holder;
            Contact contact = list.get(position - 1);
            contactHolder.tvName.setText(contact.name);
            
            // Default avatar tint
            contactHolder.ivAvatar.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#151A3D")));

            if (contact.photoUri != null && !contact.photoUri.isEmpty()) {
                Glide.with(context)
                        .load(contact.photoUri)
                        .placeholder(R.drawable.outline_account_child_24)
                        .error(R.drawable.outline_account_child_24)
                        .circleCrop()
                        .into(contactHolder.ivAvatar);
            } else {
                contactHolder.ivAvatar.setImageResource(R.drawable.outline_account_child_24);
                contactHolder.ivAvatar.setColorFilter(Color.parseColor("#00A896"));
            }

            // Outline primary contact with primary mint/teal accent border
            if (contact.isPrimary) {
                contactHolder.ivAvatar.setStrokeColor(android.content.res.ColorStateList.valueOf(Color.parseColor("#00A896")));
                contactHolder.ivAvatar.setStrokeWidth(4);
            } else {
                contactHolder.ivAvatar.setStrokeColor(android.content.res.ColorStateList.valueOf(Color.parseColor("#8B92B8")));
                contactHolder.ivAvatar.setStrokeWidth(1);
            }

            contactHolder.itemView.setOnClickListener(v -> {
                if (listener != null) listener.onContactClick(contact);
            });
        }
    }

    @Override
    public int getItemCount() {
        return list.size() + 1; // List + Add button
    }

    static class AddViewHolder extends RecyclerView.ViewHolder {
        com.google.android.material.imageview.ShapeableImageView ivAvatar;
        TextView tvName;

        AddViewHolder(View v) {
            super(v);
            ivAvatar = v.findViewById(R.id.ivQuickContactAvatar);
            tvName = v.findViewById(R.id.tvQuickContactName);
        }
    }

    static class ContactViewHolder extends RecyclerView.ViewHolder {
        com.google.android.material.imageview.ShapeableImageView ivAvatar;
        TextView tvName;

        ContactViewHolder(View v) {
            super(v);
            ivAvatar = v.findViewById(R.id.ivQuickContactAvatar);
            tvName = v.findViewById(R.id.tvQuickContactName);
        }
    }
}
