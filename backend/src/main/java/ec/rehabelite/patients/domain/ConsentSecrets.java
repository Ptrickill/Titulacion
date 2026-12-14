package ec.rehabelite.patients.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * The secrets of a consent request (MEJ-16): a code of 6 digits, typed at the reception desk, and a link token of 32
 * random bytes in Base64 URL without padding (43 characters), like the account links. Only hashes are stored: the
 * code's with a random salt of its row (a code has only a million values), the token's plain SHA-256 (it cannot be
 * guessed). Neither ever goes to the logs or the audit.
 */
public final class ConsentSecrets {

    public static final int CODE_DIGITS = 6;
    private static final int TOKEN_BYTES = 32;
    private static final int SALT_BYTES = 16;
    private static final SecureRandom RANDOM = new SecureRandom();

    private ConsentSecrets() {
    }

    /** Six random digits, leading zeros included. */
    public static String newCode() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    public static String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 32 hexadecimal characters. */
    public static String newSalt() {
        byte[] bytes = new byte[SALT_BYTES];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public static String codeHash(String salt, String code) {
        return sha256Hex(salt + ":" + code);
    }

    public static String tokenHash(String token) {
        return sha256Hex(token);
    }

    /**
     * Six digits, checked character by character: a typed code with spaces around is trimmed by the caller, anything
     * else is not a code.
     */
    public static boolean looksLikeCode(String code) {
        if (code == null || code.length() != CODE_DIGITS) {
            return false;
        }
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** Constant time, so the time of a comparison tells nothing about the stored hash. */
    public static boolean sameHash(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

}
