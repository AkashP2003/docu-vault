package com.docuvault.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "family_members")
public class FamilyMember {
    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String name;

    public long createdAt;

    public FamilyMember(@NonNull String name, long createdAt) {
        this.name = name;
        this.createdAt = createdAt;
    }
}
