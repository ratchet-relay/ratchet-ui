package com.ratchetrelay.ui.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * The setup token: 128 random bits, printed in the log at each start in setup mode as 26 Crockford
 * base32 characters ({@code XXXXX-XXXXX-XXXXX-XXXXX-XXXXXX}). Only its SHA-256 is kept, in memory.
 * Input is read leniently: any case, dashes and spaces ignored, {@code O} as {@code 0}, {@code I}
 * and {@code L} as {@code 1}.
 */
public final class SetupToken {

    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final int BYTES = 16;
    private static final int CHARS = 26;

    private final byte[] hash;

    private SetupToken(byte[] hash) {
        this.hash = hash;
    }

    /**
     * Makes new token text.
     *
     * @param random the source of randomness
     * @return the text, grouped for reading
     */
    public static String newText(SecureRandom random) {
        byte[] bytes = new byte[BYTES];
        random.nextBytes(bytes);
        StringBuilder out = new StringBuilder(CHARS + 4);
        int buffer = 0;
        int bits = 0;
        int index = 0;

        // 128 bits in 26 groups of 5: the last group is padded with two zero bits.
        for (int i = 0; i < CHARS; i++) {
            if (bits < 5) {
                buffer = (buffer << 8) | (index < BYTES ? bytes[index++] & 0xFF : 0);
                bits += 8;
            }

            out.append(ALPHABET[(buffer >> (bits - 5)) & 0x1F]);
            bits -= 5;

            if (i == 4 || i == 9 || i == 14 || i == 19) {
                out.append('-');
            }
        }

        return out.toString();
    }

    /**
     * The token for a text: keeps only its hash.
     *
     * @param text the token text
     * @return the token
     */
    public static SetupToken of(String text) {
        return new SetupToken(sha256(normalize(text)));
    }

    /**
     * Whether an input is this token. Constant time in the hash compare.
     *
     * @param input what the installer typed
     * @return true when it matches
     */
    public boolean matches(String input) {
        if (input == null) {
            return false;
        }

        return MessageDigest.isEqual(hash, sha256(normalize(input)));
    }

    @Override
    public String toString() {
        return "SetupToken{hidden}";
    }

    static String normalize(String text) {
        StringBuilder out = new StringBuilder(text.length());

        for (char c : text.toUpperCase(Locale.ROOT).toCharArray()) {
            if (c == '-' || Character.isWhitespace(c)) {
                continue;
            }

            if (c == 'O') {
                out.append('0');
            } else if (c == 'I' || c == 'L') {
                out.append('1');
            } else {
                out.append(c);
            }
        }

        return out.toString();
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing from the JDK", e);
        }
    }
}
