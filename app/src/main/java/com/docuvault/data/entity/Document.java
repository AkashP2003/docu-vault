package com.docuvault.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "documents")
public class Document {
    @PrimaryKey(autoGenerate = true) public long id;
    @NonNull public String title;
    @NonNull public String category;
    public long familyMemberId;
    @NonNull public String mimeType;
    @NonNull public String relativePath;
    public String expiryDate;
    public String notes;
    public boolean favorite;
    public long createdAt;

    public Document(@NonNull String title, @NonNull String category, long familyMemberId,
                    @NonNull String mimeType, @NonNull String relativePath, String expiryDate,
                    String notes, boolean favorite, long createdAt) {
        this.title = title; this.category = category; this.familyMemberId = familyMemberId;
        this.mimeType = mimeType; this.relativePath = relativePath; this.expiryDate = expiryDate;
        this.notes = notes; this.favorite = favorite; this.createdAt = createdAt;
    }
}
