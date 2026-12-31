package com.docuvault.backup;

import android.content.Context;
import android.net.Uri;
import com.docuvault.data.database.DocuVaultDatabase;
import com.docuvault.data.entity.Document;
import com.docuvault.data.entity.DocumentCategory;
import com.docuvault.data.entity.FamilyMember;
import com.docuvault.data.entity.Product;
import com.docuvault.data.entity.Reminder;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Writes and reads the single encrypted backup file. Call off the main thread. */
public final class BackupManager {
    private static final int VERSION = 1;

    private BackupManager() { }

    /** Returns the number of documents whose file was already missing. */
    public static int export(Context context, Uri target, char[] password) throws Exception {
        DocuVaultDatabase database = DocuVaultDatabase.getInstance(context);
        JSONObject data = new JSONObject();
        Set<String> paths = new HashSet<>();
        JSONArray members = new JSONArray(), categories = new JSONArray(), documents = new JSONArray(),
                products = new JSONArray(), reminders = new JSONArray();
        // One transaction, so the backup is a consistent snapshot.
        database.runInTransaction(() -> {
            try {
                for (FamilyMember m : database.familyMemberDao().getAll())
                    members.put(new JSONObject().put("id", m.id).put("name", m.name).put("createdAt", m.createdAt));
                for (DocumentCategory c : database.documentCategoryDao().getAll())
                    categories.put(new JSONObject().put("id", c.id).put("name", c.name));
                for (Document d : database.documentDao().getAll()) {
                    paths.add(d.relativePath);
                    documents.put(new JSONObject().put("id", d.id).put("title", d.title).put("category", d.category)
                            .put("member", d.familyMemberId).put("mime", d.mimeType).put("path", d.relativePath)
                            .put("expiry", d.expiryDate).put("notes", d.notes).put("favorite", d.favorite)
                            .put("createdAt", d.createdAt));
                }
                for (Product p : database.productDao().getAll())
                    products.put(new JSONObject().put("id", p.id).put("name", p.name).put("brand", p.brand)
                            .put("model", p.model).put("purchase", p.purchaseDate).put("expiry", p.warrantyExpiry)
                            .put("time", p.warrantyReminderTime).put("member", p.familyMemberId));
                for (Reminder r : database.reminderDao().getAll())
                    reminders.put(new JSONObject().put("id", r.id).put("title", r.title).put("date", r.reminderDate)
                            .put("time", r.reminderTime).put("member", r.familyMemberId).put("completed", r.completed));
            } catch (JSONException error) {
                throw new IllegalStateException(error);
            }
        });
        data.put("version", VERSION).put("members", members).put("categories", categories)
                .put("documents", documents).put("products", products).put("reminders", reminders);

        int missing = 0;
        OutputStream file = context.getContentResolver().openOutputStream(target, "w");
        if (file == null) throw new IOException("Could not write to that location.");
        try (ZipOutputStream zip = new ZipOutputStream(BackupCrypto.encrypt(file, password))) {
            zip.putNextEntry(new ZipEntry("data.json"));
            zip.write(data.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (String path : paths) {
                File source = new File(context.getFilesDir(), path);
                if (!source.isFile()) { missing++; continue; }
                zip.putNextEntry(new ZipEntry("files/" + source.getName()));
                try (InputStream input = new FileInputStream(source)) { copy(input, zip); }
                zip.closeEntry();
            }
        }
        return missing;
    }

    /**
     * Replaces everything in the app with the backup. The whole file is decrypted and
     * checked before anything is changed. Returns the number of documents restored.
     */
    public static int restore(Context context, Uri source, char[] password) throws Exception {
        File staging = new File(context.getCacheDir(), "restore");
        deleteContents(staging);
        if (!staging.exists() && !staging.mkdirs()) throw new IOException("Could not prepare the restore.");
        try {
            String json = null;
            InputStream file = context.getContentResolver().openInputStream(source);
            if (file == null) throw new IOException("Could not open that file.");
            try (InputStream plain = BackupCrypto.decrypt(file, password)) {
                ZipInputStream zip = new ZipInputStream(plain);
                for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                    if (entry.getName().equals("data.json")) {
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                        copy(zip, bytes);
                        json = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
                    } else if (entry.getName().startsWith("files/")) {
                        String name = safeName(entry.getName().substring("files/".length()));
                        try (OutputStream out = new FileOutputStream(new File(staging, name))) { copy(zip, out); }
                    }
                }
                // Read to the end so that a shortened file is detected.
                byte[] rest = new byte[8192];
                while (plain.read(rest) != -1) { }
            }
            if (json == null) throw new IOException("This backup has no data in it.");
            JSONObject data = new JSONObject(json);
            if (data.getInt("version") > VERSION) throw new IOException("This backup needs a newer version of DocuVault.");
            return apply(context, data, staging);
        } finally {
            deleteContents(staging);
            staging.delete();
        }
    }

    private static int apply(Context context, JSONObject data, File staging) throws Exception {
        DocuVaultDatabase database = DocuVaultDatabase.getInstance(context);
        File directory = new File(context.getFilesDir(), "documents");
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("Could not prepare document storage.");

        JSONArray documents = data.getJSONArray("documents");
        Set<String> keep = new HashSet<>();
        for (int i = 0; i < documents.length(); i++) {
            String path = documents.getJSONObject(i).getString("path");
            if (!path.startsWith("documents/")) throw new IOException("This backup file is damaged.");
            String name = safeName(path.substring("documents/".length()));
            keep.add(name);
            File staged = new File(staging, name);
            if (staged.isFile()) {
                try (InputStream in = new FileInputStream(staged); OutputStream out = new FileOutputStream(new File(directory, name))) {
                    copy(in, out);
                }
            }
        }

        database.runInTransaction(() -> {
            try {
                database.documentDao().deleteAll();
                database.productDao().deleteAll();
                database.reminderDao().deleteAll();
                database.documentCategoryDao().deleteAll();
                database.familyMemberDao().deleteAll();
                JSONArray rows = data.getJSONArray("members");
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject o = rows.getJSONObject(i);
                    FamilyMember member = new FamilyMember(o.getString("name"), o.getLong("createdAt"));
                    member.id = o.getLong("id");
                    database.familyMemberDao().insert(member);
                }
                rows = data.getJSONArray("categories");
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject o = rows.getJSONObject(i);
                    DocumentCategory category = new DocumentCategory(o.getString("name"));
                    category.id = o.getLong("id");
                    database.documentCategoryDao().insert(category);
                }
                for (int i = 0; i < documents.length(); i++) {
                    JSONObject o = documents.getJSONObject(i);
                    Document document = new Document(o.getString("title"), o.getString("category"), o.getLong("member"),
                            o.getString("mime"), o.getString("path"), optional(o, "expiry"), optional(o, "notes"),
                            o.getBoolean("favorite"), o.getLong("createdAt"));
                    document.id = o.getLong("id");
                    database.documentDao().insert(document);
                }
                rows = data.getJSONArray("products");
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject o = rows.getJSONObject(i);
                    Product product = new Product(o.getString("name"), optional(o, "brand"), optional(o, "model"),
                            optional(o, "purchase"), optional(o, "expiry"), o.getString("time"), o.getLong("member"));
                    product.id = o.getLong("id");
                    database.productDao().insert(product);
                }
                rows = data.getJSONArray("reminders");
                for (int i = 0; i < rows.length(); i++) {
                    JSONObject o = rows.getJSONObject(i);
                    Reminder reminder = new Reminder(o.getString("title"), o.getString("date"), o.getString("time"),
                            o.getLong("member"), o.getBoolean("completed"));
                    reminder.id = o.getLong("id");
                    database.reminderDao().insert(reminder);
                }
            } catch (JSONException error) {
                throw new IllegalStateException("This backup file is damaged.", error);
            }
        });

        File[] files = directory.listFiles();
        if (files != null) for (File old : files) if (!keep.contains(old.getName())) old.delete();
        return documents.length();
    }

    private static String optional(JSONObject object, String key) throws JSONException {
        return object.isNull(key) ? null : object.getString(key);
    }

    /** Rejects names that could write outside the intended folder. */
    private static String safeName(String name) throws IOException {
        if (!name.matches("[A-Za-z0-9_\\-][A-Za-z0-9_.\\-]*")) throw new IOException("This backup file is damaged.");
        return name;
    }

    private static void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        for (int count; (count = input.read(buffer)) != -1; ) output.write(buffer, 0, count);
    }

    private static void deleteContents(File directory) {
        File[] files = directory.listFiles();
        if (files != null) for (File file : files) file.delete();
    }
}
