package com.docuvault.data.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "document_categories", indices = {@Index(value = {"name"}, unique = true)})
public class DocumentCategory {
    @PrimaryKey(autoGenerate = true) public long id;
    @NonNull public String name;
    public DocumentCategory(@NonNull String name){this.name=name;}
}
