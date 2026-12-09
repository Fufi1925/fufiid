package id.fuff.authenticator;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

final class Totp {
    static byte[] decode(String input) {
        String key = input.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        if (!key.matches("[A-Z2-7]{16,256}={0,6}")) throw new IllegalArgumentException();
        int length = key.indexOf('=');
        if (length < 0) length = key.length();
        byte[] bytes = new byte[length * 5 / 8];
        if ((length * 5) % 8 >= 5) throw new IllegalArgumentException();
        int value = 0, bits = 0, index = 0;
        for (int i = 0; i < length; i++) {
            value = (value << 5) | "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(key.charAt(i));
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                bytes[index++] = (byte) (value >>> bits);
            }
        }
        if ((value & ((1 << bits) - 1)) != 0) throw new IllegalArgumentException();
        return bytes;
    }

    static String code(byte[] secret, String algorithm, int digits, int period, long seconds) {
        try {
            Mac mac = Mac.getInstance("Hmac" + algorithm);
            mac.init(new SecretKeySpec(secret, mac.getAlgorithm()));
            byte[] digest = mac.doFinal(ByteBuffer.allocate(8).putLong(seconds / period).array());
            int offset = digest[digest.length - 1] & 15;
            int number = ByteBuffer.wrap(digest, offset, 4).getInt() & 0x7fffffff;
            Arrays.fill(digest, (byte) 0);
            return String.format(Locale.ROOT, "%0" + digits + "d", number % (digits == 8 ? 100000000 : 1000000));
        } catch (java.security.GeneralSecurityException error) {
            throw new IllegalStateException(error);
        }
    }
}
