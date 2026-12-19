package com.docuvault.data.database;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;
import com.docuvault.data.dao.FamilyMemberDao;
import com.docuvault.data.entity.FamilyMember;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Database(entities = {FamilyMember.class}, version = 1, exportSchema = true)
public abstract class DocuVaultDatabase extends RoomDatabase {
    private static volatile DocuVaultDatabase instance;
    public static final ExecutorService DATABASE_EXECUTOR = Executors.newFixedThreadPool(2);

    public abstract FamilyMemberDao familyMemberDao();

    public static DocuVaultDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (DocuVaultDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                                    DocuVaultDatabase.class, "docuvault.db")
                            .addCallback(new Callback() {
                                @Override
                                public void onCreate(@NonNull SupportSQLiteDatabase db) {
                                    super.onCreate(db);
                                    DATABASE_EXECUTOR.execute(() -> getInstance(context)
                                            .familyMemberDao().insert(new FamilyMember("My Documents", System.currentTimeMillis())));
                                }
                            })
                            .build();
                }
            }
        }
        return instance;
    }
}
