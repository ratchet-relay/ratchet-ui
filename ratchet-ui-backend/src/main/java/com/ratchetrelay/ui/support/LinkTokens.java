package com.ratchetrelay.ui.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * The tokens of links sent by mail: 128 random bits, base64url in the link, SHA-256 (hex) when
 * stored.
 */
public final class LinkTokens {

    private LinkTokens() {}

    /**
     * A new token.
     *
     * @param random the source of randomness
     * @return 22 characters, base64url without padding
     */
    public static String newToken(SecureRandom random) {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * The stored form of a token.
     *
     * @param token the token, as in the link (null or blank gives a hash nothing matches)
     * @return its SHA-256, 64 hex digits
     */
    public static String hash(String token) {
        String t = token == null ? "" : token.strip();

        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(t.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
