package id.fuff.authenticator;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import javax.crypto.AEADBadTagException;

public final class BackupRoundTrip {
    public static void main(String[] args) throws Exception {
        Entry entry = new Entry(UUID.randomUUID().toString(), "Test", "Konto",
                "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", "SHA1", 6, 30, true);
        char[] password = "only-for-local-tests".toCharArray();
        byte[] backup = Vault.backup(Collections.singletonList(entry), password);
        List<Entry> restored = Vault.restore(new ByteArrayInputStream(backup), password);
        if (restored.size() != 1 || !restored.get(0).id.equals(entry.id)
                || !restored.get(0).key.equals(entry.key) || !restored.get(0).favorite
                || new String(backup, StandardCharsets.ISO_8859_1).contains(entry.key)) {
            throw new AssertionError("Backup round trip failed");
        }
        reject(backup, "wrong-password".toCharArray());
        backup[backup.length - 1] ^= 1;
        reject(backup, password);
        System.out.println("Encrypted backup round trip, wrong password and tampering passed.");
    }

    private static void reject(byte[] backup, char[] password) throws Exception {
        try {
            Vault.restore(new ByteArrayInputStream(backup), password);
            throw new AssertionError("Invalid backup accepted");
        } catch (AEADBadTagException expected) {
            // Authentication fails before any entries are returned.
        }
    }
}
