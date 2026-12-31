package com.docuvault.data.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;
import com.docuvault.data.entity.Reminder;
import java.util.List;

@Dao
public interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY reminderDate ASC") LiveData<List<Reminder>> observeAll();
    @Query("SELECT * FROM reminders") List<Reminder> getAll();
    @Query("DELETE FROM reminders") void deleteAll();
    @Insert long insert(Reminder reminder);
    @Update void update(Reminder reminder);
    @Query("UPDATE reminders SET completed = :done WHERE id = :id") void setCompleted(long id, boolean done);
    @Query("DELETE FROM reminders WHERE id = :id") void delete(long id);
}
