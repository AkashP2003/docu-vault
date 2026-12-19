package com.docuvault.data.database;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;
import com.docuvault.data.dao.FamilyMemberDao;
import com.docuvault.data.entity.FamilyMember;
import com.docuvault.data.entity.Document;
import com.docuvault.data.entity.Product;
import com.docuvault.data.entity.Reminder;
import com.docuvault.data.dao.DocumentDao;
import com.docuvault.data.dao.ProductDao;
import com.docuvault.data.dao.ReminderDao;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Database(entities = {FamilyMember.class, Document.class, Product.class, Reminder.class}, version = 2, exportSchema = true)
public abstract class DocuVaultDatabase extends RoomDatabase {
    private static volatile DocuVaultDatabase instance;
    public static final ExecutorService DATABASE_EXECUTOR = Executors.newFixedThreadPool(2);

    public abstract FamilyMemberDao familyMemberDao();
    public abstract DocumentDao documentDao();
    public abstract ProductDao productDao();
    public abstract ReminderDao reminderDao();

    public static DocuVaultDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (DocuVaultDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                                    DocuVaultDatabase.class, "docuvault.db")
                            .addMigrations(new Migration(1, 2) {
                                @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
                                    db.execSQL("CREATE TABLE IF NOT EXISTS `documents` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `category` TEXT NOT NULL, `familyMemberId` INTEGER NOT NULL, `mimeType` TEXT NOT NULL, `relativePath` TEXT NOT NULL, `expiryDate` TEXT, `notes` TEXT, `favorite` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)");
                                    db.execSQL("CREATE TABLE IF NOT EXISTS `products` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `brand` TEXT, `model` TEXT, `purchaseDate` TEXT, `warrantyExpiry` TEXT, `familyMemberId` INTEGER NOT NULL)");
                                    db.execSQL("CREATE TABLE IF NOT EXISTS `reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `reminderDate` TEXT NOT NULL, `completed` INTEGER NOT NULL)");
                                }
                            })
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
