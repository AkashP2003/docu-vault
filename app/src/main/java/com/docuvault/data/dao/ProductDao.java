package com.docuvault.data.dao;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;
import com.docuvault.data.entity.Product;
import java.util.List;

@Dao
public interface ProductDao {
    @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE") LiveData<List<Product>> observeAll();
    @Query("SELECT * FROM products") List<Product> getAll();
    @Query("DELETE FROM products") void deleteAll();
    @Insert long insert(Product product);
    @Update void update(Product product);
    @Query("DELETE FROM products WHERE id = :id") void delete(long id);
}
