package com.docuvault.backup;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Password encryption for backup files: PBKDF2-HMAC-SHA256, then AES-256-GCM in 64 KB
 * chunks so large backups never have to fit in memory. Each chunk is authenticated with
 * its position and an end marker, so a changed or shortened file is rejected.
 * Plain Java, with no Android dependencies.
 */
public final class BackupCrypto {
    private static final byte[] MAGIC = "DVBACKUP1".getBytes(StandardCharsets.US_ASCII);
    private static final int ITERATIONS = 210_000;
    private static final int CHUNK = 64 * 1024;
    private static final int TAG_BYTES = 16;

    private BackupCrypto() { }

    /** A wrong password and a damaged file cannot be told apart. */
    public static final class BadBackupException extends IOException {
        BadBackupException(String message) { super(message); }
    }

    public static OutputStream encrypt(OutputStream target, char[] password)
            throws IOException, GeneralSecurityException {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        DataOutputStream sink = new DataOutputStream(target);
        sink.write(MAGIC);
        sink.writeInt(ITERATIONS);
        sink.write(salt);
        SecretKeySpec key = deriveKey(password, salt, ITERATIONS);
        return new FilterOutputStream(sink) {
            private final byte[] buffer = new byte[CHUNK];
            private int used;
            private long index;
            private boolean closed;

            @Override public void write(int value) throws IOException { write(new byte[]{(byte) value}, 0, 1); }

            @Override public void write(byte[] data, int offset, int length) throws IOException {
                while (length > 0) {
                    // A full buffer is written only once more data arrives, so the last chunk is known.
                    if (used == CHUNK) writeChunk(false);
                    int count = Math.min(length, CHUNK - used);
                    System.arraycopy(data, offset, buffer, used, count);
                    used += count; offset += count; length -= count;
                }
            }

            private void writeChunk(boolean last) throws IOException {
                try {
                    byte[] sealed = cipher(Cipher.ENCRYPT_MODE, key, index++, last).doFinal(buffer, 0, used);
                    sink.writeBoolean(last);
                    sink.writeInt(sealed.length);
                    sink.write(sealed);
                    used = 0;
                } catch (GeneralSecurityException error) {
                    throw new IOException("Could not encrypt the backup.", error);
                }
            }

            @Override public void close() throws IOException {
                if (closed) return;
                closed = true;
                writeChunk(true);
                sink.close();
            }
        };
    }

    public static InputStream decrypt(InputStream source, char[] password)
            throws IOException, GeneralSecurityException {
        DataInputStream in = new DataInputStream(source);
        byte[] magic = new byte[MAGIC.length], salt = new byte[16];
        int iterations;
        try {
            in.readFully(magic);
            if (!Arrays.equals(magic, MAGIC)) throw new BadBackupException("This is not a DocuVault backup file.");
            iterations = in.readInt();
            in.readFully(salt);
        } catch (java.io.EOFException error) {
            throw new BadBackupException("This is not a DocuVault backup file.");
        }
        if (iterations < 1 || iterations > 5_000_000) throw new BadBackupException("This backup file is damaged.");
        SecretKeySpec key = deriveKey(password, salt, iterations);
        return new InputStream() {
            private byte[] plain = new byte[0];
            private int position;
            private long index;
            private boolean finished;

            private boolean fill() throws IOException {
                while (position == plain.length) {
                    if (finished) return false;
                    try {
                        boolean last = in.readBoolean();
                        int length = in.readInt();
                        if (length < TAG_BYTES || length > CHUNK + TAG_BYTES) throw new BadBackupException("This backup file is damaged.");
                        byte[] sealed = new byte[length];
                        in.readFully(sealed);
                        plain = cipher(Cipher.DECRYPT_MODE, key, index++, last).doFinal(sealed);
                        position = 0;
                        finished = last;
                    } catch (java.io.EOFException error) {
                        throw new BadBackupException("This backup file is incomplete.");
                    } catch (AEADBadTagException error) {
                        throw new BadBackupException("Wrong password, or the file is damaged.");
                    } catch (GeneralSecurityException error) {
                        throw new IOException("Could not decrypt the backup.", error);
                    }
                }
                return true;
            }

            @Override public int read() throws IOException { return fill() ? plain[position++] & 0xff : -1; }

            @Override public int read(byte[] data, int offset, int length) throws IOException {
                if (length == 0) return 0;
                if (!fill()) return -1;
                int count = Math.min(length, plain.length - position);
                System.arraycopy(plain, position, data, offset, count);
                position += count;
                return count;
            }

            @Override public void close() throws IOException { in.close(); }
        };
    }

    private static Cipher cipher(int mode, SecretKeySpec key, long index, boolean last) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        // The key is new for every backup (random salt), so a counter is a safe nonce.
        cipher.init(mode, key, new GCMParameterSpec(TAG_BYTES * 8, ByteBuffer.allocate(12).putLong(4, index).array()));
        cipher.updateAAD(new byte[]{(byte) (last ? 1 : 0)});
        return cipher;
    }

    /** PBKDF2 written out because Android 6 and 7 lack the built-in SHA-256 variant. */
    static SecretKeySpec deriveKey(char[] password, byte[] salt, int iterations) throws GeneralSecurityException {
        ByteBuffer encoded = StandardCharsets.UTF_8.encode(java.nio.CharBuffer.wrap(password));
        byte[] bytes = new byte[encoded.remaining()];
        encoded.get(bytes);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(bytes, "HmacSHA256"));
        Arrays.fill(bytes, (byte) 0);
        mac.update(salt);
        byte[] block = mac.doFinal(new byte[]{0, 0, 0, 1});
        byte[] result = block.clone();
        for (int i = 1; i < iterations; i++) {
            block = mac.doFinal(block);
            for (int j = 0; j < result.length; j++) result[j] ^= block[j];
        }
        return new SecretKeySpec(result, "AES");
    }
}
