package com.docuvault.data.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;
import com.docuvault.data.entity.Document;
import java.util.List;

@Dao
public interface DocumentDao {
    @Query("SELECT * FROM documents ORDER BY createdAt DESC") LiveData<List<Document>> observeAll();
    @Query("SELECT * FROM documents WHERE title LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%' OR notes LIKE '%' || :query || '%' ORDER BY createdAt DESC") LiveData<List<Document>> search(String query);
    @Query("SELECT * FROM documents") List<Document> getAll();
    @Query("DELETE FROM documents") void deleteAll();
    @Insert long insert(Document document);
    @Update void update(Document document);
    @Query("DELETE FROM documents WHERE id = :id") void delete(long id);
    @Query("UPDATE documents SET favorite = :favorite WHERE id = :id") void setFavorite(long id, boolean favorite);
    @Query("UPDATE documents SET category = :newName WHERE category = :oldName") void renameCategory(String oldName,String newName);
    @Query("UPDATE documents SET category = 'Personal' WHERE category = :oldName") void moveCategoryToPersonal(String oldName);
}
