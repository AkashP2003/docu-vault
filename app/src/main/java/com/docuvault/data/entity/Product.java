package com.docuvault.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "products")
public class Product {
    @PrimaryKey(autoGenerate = true) public long id;
    @NonNull public String name;
    public String brand;
    public String model;
    public String purchaseDate;
    public String warrantyExpiry;
    @NonNull public String warrantyReminderTime;
    public long familyMemberId;

    public Product(@NonNull String name, String brand, String model, String purchaseDate,
                   String warrantyExpiry, @NonNull String warrantyReminderTime, long familyMemberId) {
        this.name = name; this.brand = brand; this.model = model;
        this.purchaseDate = purchaseDate; this.warrantyExpiry = warrantyExpiry;
        this.warrantyReminderTime = warrantyReminderTime;
        this.familyMemberId = familyMemberId;
    }
}
