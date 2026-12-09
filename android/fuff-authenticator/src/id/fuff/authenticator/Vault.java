package id.fuff.authenticator;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;

final class Vault {
    private static final String ALIAS = "fuff_totp_vault";
    private static final byte[] FORMAT = {'F', 'U', 'F', 'F', 1};
    private static final int MAX_BYTES = 1024 * 1024;
    private static final String AES = "AES/GCM/NoPadding";
    private final AtomicFile file;

    Vault(Context context) {
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "codes"));
    }

    private SecretKey deviceKey(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing = (SecretKey) store.getKey(ALIAS, null);
        if (existing != null) return existing;
        if (!create) throw new IllegalStateException("Vault key unavailable");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    List<Entry> load() throws Exception {
        if (!file.getBaseFile().exists()) return new ArrayList<>();
        try (FileInputStream input = file.openRead()) {
            return decrypt(read(input), deviceKey(false), null);
        }
    }

    void save(List<Entry> entries) throws Exception {
        byte[] content = encrypt(entries, deviceKey(!file.getBaseFile().exists()), null);
        if (content.length > MAX_BYTES) throw new IllegalArgumentException("Vault too large");
        FileOutputStream output = file.startWrite();
        try {
            output.write(content);
            file.finishWrite(output);
        } catch (Exception error) {
            file.failWrite(output);
            throw error;
        }
    }

    static byte[] backup(List<Entry> entries, char[] password) throws Exception {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        byte[] content = encrypt(entries, backupKey(password, salt), salt);
        if (content.length > MAX_BYTES) throw new IllegalArgumentException("Backup too large");
        return content;
    }

    static List<Entry> restore(InputStream input, char[] password) throws Exception {
        byte[] data = read(input);
        if (data.length < FORMAT.length + 16 + 12 + 16
                || !Arrays.equals(FORMAT, Arrays.copyOf(data, FORMAT.length))) {
            throw new IllegalArgumentException();
        }
        byte[] salt = Arrays.copyOfRange(data, FORMAT.length, FORMAT.length + 16);
        return decrypt(data, backupKey(password, salt), salt);
    }

    private static SecretKey backupKey(char[] password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password, salt, 600000, 256);
        try {
            byte[] raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            try {
                return new SecretKeySpec(raw, "AES");
            } finally {
                Arrays.fill(raw, (byte) 0);
            }
        } finally {
            spec.clearPassword();
        }
    }

    private static byte[] encrypt(List<Entry> entries, SecretKey key, byte[] salt) throws Exception {
        JSONArray array = new JSONArray();
        for (Entry entry : entries) array.put(entry.write());
        Cipher cipher = Cipher.getInstance(AES);
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] header = header(salt);
        cipher.updateAAD(header);
        byte[] plain = array.toString().getBytes(StandardCharsets.UTF_8);
        try {
            byte[] sealed = cipher.doFinal(plain);
            return ByteBuffer.allocate(header.length + 12 + sealed.length)
                    .put(header).put(cipher.getIV()).put(sealed).array();
        } finally {
            Arrays.fill(plain, (byte) 0);
        }
    }

    private static List<Entry> decrypt(byte[] data, SecretKey key, byte[] salt) throws Exception {
        byte[] header = header(salt);
        if (data.length < header.length + 12 + 16
                || !Arrays.equals(header, Arrays.copyOf(data, header.length))) {
            throw new IllegalArgumentException();
        }
        Cipher cipher = Cipher.getInstance(AES);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, data, header.length, 12));
        cipher.updateAAD(header);
        int start = header.length + 12;
        byte[] clear = cipher.doFinal(data, start, data.length - start);
        try {
            JSONArray array = new JSONArray(new String(clear, StandardCharsets.UTF_8));
            List<Entry> entries = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            for (int i = 0; i < array.length(); i++) {
                Entry entry = Entry.read(array.getJSONObject(i));
                if (!ids.add(entry.id)) throw new IllegalArgumentException();
                entries.add(entry);
            }
            return entries;
        } finally {
            Arrays.fill(clear, (byte) 0);
        }
    }

    private static byte[] header(byte[] salt) {
        if (salt == null) return FORMAT;
        return ByteBuffer.allocate(FORMAT.length + salt.length).put(FORMAT).put(salt).array();
    }

    private static byte[] read(InputStream input) throws Exception {
        if (input == null) throw new IllegalArgumentException();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (output.size() + count > MAX_BYTES) throw new IllegalArgumentException();
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }
}
