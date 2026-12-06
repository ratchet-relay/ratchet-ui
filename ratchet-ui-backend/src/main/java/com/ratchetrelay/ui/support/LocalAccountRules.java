package com.ratchetrelay.ui.support;

import com.ratchetrelay.ui.model.user.AllowedDomains;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** The rules for local user names, passwords and stored e-mail addresses. */
public final class LocalAccountRules {

    /** The shortest password. */
    public static final int MIN_PASSWORD = 12;

    /**
     * The longest password, in UTF-8 bytes: bcrypt reads no further, and Spring refuses longer
     * ones.
     */
    public static final int MAX_PASSWORD_BYTES = 72;

    /** The longest display name kept. */
    public static final int MAX_DISPLAY_NAME = 200;

    private static final Pattern USER_NAME = Pattern.compile("[A-Za-z0-9._@-]{3,64}");
    private static final int MAX_EMAIL = 320;

    private LocalAccountRules() {}

    /**
     * Checks a user name: ASCII letters, digits, {@code .}, {@code _}, {@code -} and {@code @}; 3
     * to 64. User names ignore case: the stored form is lower case.
     *
     * @param userName the user name
     * @return the stored form
     * @throws IllegalArgumentException when not valid
     */
    public static String userName(String userName) {
        if (userName == null || !USER_NAME.matcher(userName.strip()).matches()) {
            throw new IllegalArgumentException(
                    "the user name must be 3 to 64 letters, digits, '.', '_', '-' or '@'");
        }

        return userName.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * The stored form of a user name typed at sign-in, if it can be one.
     *
     * @param userName what was typed
     * @return the stored form, empty when it cannot be a user name
     */
    public static Optional<String> userNameIfValid(String userName) {
        try {
            return Optional.of(userName(userName));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * Checks a new password: at least 12 characters, at most 72 bytes in UTF-8, and not holding the
     * user name (case ignored). No other rules.
     *
     * @param password the password
     * @param userName the user name, stored form
     * @throws IllegalArgumentException when not valid; the message never holds the password
     */
    public static void password(String password, String userName) {
        if (password == null || password.codePointCount(0, password.length()) < MIN_PASSWORD) {
            throw new IllegalArgumentException(
                    "the password must be at least " + MIN_PASSWORD + " characters");
        }

        if (!fits(password)) {
            throw new IllegalArgumentException(
                    "the password must be at most " + MAX_PASSWORD_BYTES + " bytes (UTF-8)");
        }

        if (password.toLowerCase(Locale.ROOT).contains(userName)) {
            throw new IllegalArgumentException("the password must not hold the user name");
        }
    }

    /**
     * Whether a password is short enough to check (bcrypt reads at most 72 bytes).
     *
     * @param password the password
     * @return true when at most 72 bytes in UTF-8
     */
    public static boolean fits(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= MAX_PASSWORD_BYTES;
    }

    /**
     * The stored form of an e-mail address: lower case, trimmed; empty when it is not an address
     * (no {@code @}, or longer than 320).
     *
     * @param email the address, or null
     * @return the stored form
     */
    public static Optional<String> normalizeEmail(String email) {
        if (email == null) {
            return Optional.empty();
        }

        String e = email.strip().toLowerCase(Locale.ROOT);
        int at = e.lastIndexOf('@');

        if (at < 1 || at == e.length() - 1 || e.length() > MAX_EMAIL) {
            return Optional.empty();
        }

        return Optional.of(e);
    }

    /**
     * An address a user typed for mail to go to, in the stored form: one plain address (no name, no
     * spaces), lower case, with a valid domain.
     *
     * @param email the address, or null
     * @return the stored form; empty when it is not such an address
     */
    public static Optional<String> mailAddress(String email) {
        Optional<String> normal = normalizeEmail(email);

        if (normal.isEmpty() || AllowedDomains.domainOf(normal.get()).isEmpty()) {
            return Optional.empty();
        }

        try {
            InternetAddress parsed = new InternetAddress(normal.get(), true);
            parsed.validate();

            if (parsed.getPersonal() != null || !normal.get().equals(parsed.getAddress())) {
                return Optional.empty();
            }
        } catch (AddressException e) {
            return Optional.empty();
        }

        return normal;
    }

    /**
     * A display name as stored: trimmed, at most 200 characters.
     *
     * @param name the name, or null
     * @param fallback used when the name is blank
     * @return the stored form
     */
    public static String displayName(String name, String fallback) {
        String n = name == null || name.isBlank() ? fallback : name.strip();
        return n.length() > MAX_DISPLAY_NAME ? n.substring(0, MAX_DISPLAY_NAME) : n;
    }
}
