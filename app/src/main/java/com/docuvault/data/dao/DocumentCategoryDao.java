package com.docuvault.data.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import com.docuvault.data.entity.DocumentCategory;
import java.util.List;

@Dao public interface DocumentCategoryDao {
    @Query("SELECT * FROM document_categories ORDER BY id ASC") LiveData<List<DocumentCategory>> observeAll();
    @Query("SELECT * FROM document_categories") List<DocumentCategory> getAll();
    @Query("DELETE FROM document_categories") void deleteAll();
    @Insert long insert(DocumentCategory category);
    @Query("SELECT COUNT(*) FROM document_categories WHERE name = :name COLLATE NOCASE") int countName(String name);
    @Query("UPDATE document_categories SET name = :newName WHERE id = :id AND name != 'Personal'") void rename(long id,String newName);
    @Query("DELETE FROM document_categories WHERE id = :id AND name != 'Personal'") void delete(long id);
}
