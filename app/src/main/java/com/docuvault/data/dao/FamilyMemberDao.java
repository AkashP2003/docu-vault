package com.docuvault.data.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;
import com.docuvault.data.entity.FamilyMember;
import java.util.List;

@Dao
public interface FamilyMemberDao {
    @Query("SELECT * FROM family_members ORDER BY createdAt ASC, name COLLATE NOCASE ASC")
    LiveData<List<FamilyMember>> observeAll();

    @Query("SELECT * FROM family_members WHERE id = :id LIMIT 1")
    FamilyMember findById(long id);

    @Query("SELECT COUNT(*) FROM family_members")
    int count();

    @Query("SELECT * FROM family_members")
    List<FamilyMember> getAll();

    @Query("DELETE FROM family_members")
    void deleteAll();

    @Insert
    long insert(FamilyMember member);

    @Update
    void update(FamilyMember member);

    @Query("DELETE FROM family_members WHERE id = :id AND name != 'My Documents'")
    int deleteNonDefault(long id);
}
