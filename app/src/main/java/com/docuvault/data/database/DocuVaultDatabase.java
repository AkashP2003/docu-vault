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
import com.docuvault.data.dao.DocumentCategoryDao;
import com.docuvault.data.entity.DocumentCategory;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Database(entities = {FamilyMember.class, Document.class, Product.class, Reminder.class, DocumentCategory.class}, version = 5, exportSchema = true)
public abstract class DocuVaultDatabase extends RoomDatabase {
    private static volatile DocuVaultDatabase instance;
    public static final ExecutorService DATABASE_EXECUTOR = Executors.newFixedThreadPool(2);

    public abstract FamilyMemberDao familyMemberDao();
    public abstract DocumentDao documentDao();
    public abstract ProductDao productDao();
    public abstract ReminderDao reminderDao();
    public abstract DocumentCategoryDao documentCategoryDao();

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
                            }, new Migration(2, 3) {
                                @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
                                    db.execSQL("ALTER TABLE `reminders` ADD COLUMN `reminderTime` TEXT NOT NULL DEFAULT '09:00'");
                                    db.execSQL("ALTER TABLE `reminders` ADD COLUMN `familyMemberId` INTEGER NOT NULL DEFAULT 0");
                                }
                            }, new Migration(3, 4) {
                                @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
                                    db.execSQL("ALTER TABLE `products` ADD COLUMN `warrantyReminderTime` TEXT NOT NULL DEFAULT '09:00'");
                                    db.execSQL("UPDATE `documents` SET `familyMemberId` = COALESCE((SELECT `id` FROM `family_members` WHERE `name` = 'My Documents' LIMIT 1), 0) WHERE `familyMemberId` = 0");
                                    db.execSQL("UPDATE `products` SET `familyMemberId` = COALESCE((SELECT `id` FROM `family_members` WHERE `name` = 'My Documents' LIMIT 1), 0) WHERE `familyMemberId` = 0");
                                    db.execSQL("UPDATE `reminders` SET `familyMemberId` = COALESCE((SELECT `id` FROM `family_members` WHERE `name` = 'My Documents' LIMIT 1), 0) WHERE `familyMemberId` = 0");
                                }
                            }, new Migration(4, 5) {
                                @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
                                    db.execSQL("CREATE TABLE IF NOT EXISTS `document_categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL)");
                                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_document_categories_name` ON `document_categories` (`name`)");
                                    db.execSQL("INSERT OR IGNORE INTO `document_categories` (`name`) VALUES ('Personal')");
                                    db.execSQL("INSERT OR IGNORE INTO `document_categories` (`name`) SELECT DISTINCT `category` FROM `documents`");
                                }
                            })
                            .addCallback(new Callback() {
                                @Override
                                public void onCreate(@NonNull SupportSQLiteDatabase db) {
                                    super.onCreate(db);
                                    DATABASE_EXECUTOR.execute(() -> getInstance(context)
                                            .familyMemberDao().insert(new FamilyMember("My Documents", System.currentTimeMillis())));
                                    DATABASE_EXECUTOR.execute(() -> getInstance(context).documentCategoryDao().insert(new DocumentCategory("Personal")));
                                }
                            })
                            .build();
                }
            }
        }
        return instance;
    }
}
