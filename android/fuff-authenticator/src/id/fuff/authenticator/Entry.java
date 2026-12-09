package id.fuff.authenticator;

import android.net.Uri;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import org.json.JSONException;
import org.json.JSONObject;

final class Entry {
    final String id, service, account, key, algorithm;
    final int digits, period;
    final boolean favorite;

    Entry(String id, String service, String account, String key, String algorithm,
          int digits, int period, boolean favorite) {
        this.id = UUID.fromString(id).toString();
        this.service = service.trim();
        this.account = account.trim();
        this.key = key.replaceAll("\\s|=", "").toUpperCase(Locale.ROOT);
        this.algorithm = algorithm.toUpperCase(Locale.ROOT);
        this.digits = digits;
        this.period = period;
        this.favorite = favorite;
        if (this.service.isEmpty() || this.service.length() > 100 || this.account.length() > 100
                || !Arrays.asList("SHA1", "SHA256", "SHA512").contains(this.algorithm)
                || (digits != 6 && digits != 8) || period < 15 || period > 120) {
            throw new IllegalArgumentException();
        }
        Arrays.fill(Totp.decode(key), (byte) 0);
    }

    static Entry scan(String payload) {
        if (payload.length() > 2048) throw new IllegalArgumentException();
        Uri uri = Uri.parse(payload);
        if (!"otpauth".equals(uri.getScheme()) || !"totp".equals(uri.getEncodedAuthority())) {
            throw new IllegalArgumentException();
        }
        String label = or(uri.getLastPathSegment(), "");
        String[] parts = label.split(":", 2);
        String issuer = or(uri.getQueryParameter("issuer"), parts.length > 1 ? parts[0] : label);
        return new Entry(UUID.randomUUID().toString(), issuer, parts[parts.length - 1],
                or(uri.getQueryParameter("secret"), ""), or(uri.getQueryParameter("algorithm"), "SHA1"),
                Integer.parseInt(or(uri.getQueryParameter("digits"), "6")),
                Integer.parseInt(or(uri.getQueryParameter("period"), "30")), false);
    }

    private static String or(String value, String fallback) {
        return value == null ? fallback : value;
    }

    static Entry read(JSONObject data) throws JSONException {
        return new Entry(data.getString("id"), data.getString("service"), data.getString("account"),
                data.getString("key"), data.getString("algorithm"), data.getInt("digits"),
                data.getInt("period"), data.getBoolean("favorite"));
    }

    JSONObject write() throws JSONException {
        return new JSONObject().put("id", id).put("service", service).put("account", account)
                .put("key", key).put("algorithm", algorithm).put("digits", digits)
                .put("period", period).put("favorite", favorite);
    }

    Entry named(String service, String account, boolean favorite) {
        return new Entry(id, service, account, key, algorithm, digits, period, favorite);
    }

    String code(long seconds) {
        byte[] secret = Totp.decode(key);
        try {
            return Totp.code(secret, algorithm, digits, period, seconds);
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }
}
