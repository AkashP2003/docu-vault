package com.docuvault.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "reminders")
public class Reminder {
    @PrimaryKey(autoGenerate = true) public long id;
    @NonNull public String title;
    @NonNull public String reminderDate;
    public boolean completed;

    public Reminder(@NonNull String title, @NonNull String reminderDate, boolean completed) {
        this.title = title; this.reminderDate = reminderDate; this.completed = completed;
    }
}
