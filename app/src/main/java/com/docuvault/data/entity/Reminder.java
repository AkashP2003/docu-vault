package com.docuvault.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "reminders")
public class Reminder {
    @PrimaryKey(autoGenerate = true) public long id;
    @NonNull public String title;
    @NonNull public String reminderDate;
    @NonNull public String reminderTime;
    public long familyMemberId;
    public boolean completed;

    public Reminder(@NonNull String title, @NonNull String reminderDate, @NonNull String reminderTime, long familyMemberId, boolean completed) {
        this.title = title; this.reminderDate = reminderDate; this.reminderTime = reminderTime;
        this.familyMemberId = familyMemberId; this.completed = completed;
    }
}
