package com.docuvault.storage;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.UUID;

public final class DocumentStorage {
    private DocumentStorage() { }

    public static String importFile(Context context, Uri source, String mimeType) throws Exception {
        ContentResolver resolver = context.getContentResolver();
        String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType);
        if (extension == null) extension = "bin";
        File directory = new File(context.getFilesDir(), "documents");
        if (!directory.exists() && !directory.mkdirs()) throw new IllegalStateException("Could not create secure document storage.");
        File target = new File(directory, UUID.randomUUID() + "." + extension);
        try (InputStream input = resolver.openInputStream(source); FileOutputStream output = new FileOutputStream(target)) {
            if (input == null) throw new IllegalStateException("The selected file could not be opened.");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            output.getFD().sync();
        } catch (Exception error) {
            target.delete();
            throw error;
        }
        return "documents/" + target.getName();
    }

    public static File resolve(Context context, String relativePath) throws Exception {
        File root = new File(context.getFilesDir(), "documents").getCanonicalFile();
        File file = new File(context.getFilesDir(), relativePath).getCanonicalFile();
        if (!file.getPath().startsWith(root.getPath() + File.separator) || !file.isFile())
            throw new IllegalStateException("This document is no longer available.");
        return file;
    }

    public static Uri shareUri(Context context, File file) {
        return FileProvider.getUriForFile(context, context.getPackageName() + ".files", file);
    }
}
