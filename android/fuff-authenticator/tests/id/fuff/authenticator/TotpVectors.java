package id.fuff.authenticator;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class TotpVectors {
    public static void main(String[] args) {
        long[] times = {59, 1111111109L, 1111111111L, 1234567890L, 2000000000L, 20000000000L};
        String[] algorithms = {"SHA1", "SHA256", "SHA512"};
        String[] keys = {"12345678901234567890", "12345678901234567890123456789012",
                "1234567890123456789012345678901234567890123456789012345678901234"};
        String[][] expected = {
                {"94287082", "07081804", "14050471", "89005924", "69279037", "65353130"},
                {"46119246", "68084774", "67062674", "91819424", "90698825", "77737706"},
                {"90693936", "25091201", "99943326", "93441116", "38618901", "47863826"}
        };
        for (int algorithm = 0; algorithm < algorithms.length; algorithm++) {
            byte[] key = keys[algorithm].getBytes(StandardCharsets.US_ASCII);
            for (int time = 0; time < times.length; time++) {
                check(expected[algorithm][time].equals(
                        Totp.code(key, algorithms[algorithm], 8, 30, times[time])));
                check(expected[algorithm][time].substring(2).equals(
                        Totp.code(key, algorithms[algorithm], 6, 30, times[time])));
            }
        }
        check(Arrays.equals(Totp.decode("GEZDGNBVGY3TQOJQ GEZDGNBVGY3TQOJQ"),
                keys[0].getBytes(StandardCharsets.US_ASCII)));
        check(Totp.code(Totp.decode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"), "SHA1", 6, 30, 59)
                .equals("287082"));
        try {
            Totp.decode("GEZDGNBVGY3TQOJQ!");
            throw new AssertionError("Invalid Base32 accepted");
        } catch (IllegalArgumentException expectedError) {
            System.out.println("RFC 6238 vectors, Base32 and six-digit codes passed.");
        }
    }

    private static void check(boolean valid) {
        if (!valid) throw new AssertionError("Unexpected TOTP result");
    }
}
