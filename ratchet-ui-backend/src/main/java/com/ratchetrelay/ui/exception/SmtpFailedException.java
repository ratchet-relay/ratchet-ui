package com.ratchetrelay.ui.exception;

import java.io.Serial;
import java.util.Optional;

/**
 * The SMTP server could not be reached, or refused. The message and the reply never hold what was
 * sent (a password, a mail's text): the reply is the server's own answer, cut to 200 characters.
 */
public final class SmtpFailedException extends RuntimeException {

    @Serial private static final long serialVersionUID = 1L;

    private static final int MAX_REPLY = 200;

    private final String reply;

    /**
     * @param message what went wrong, for the caller
     * @param reply the server's reply (code and first line), or null when it gave none
     */
    public SmtpFailedException(String message, String reply) {
        super(message);
        this.reply = reply == null ? null : cut(reply);
    }

    /**
     * @return the server's reply, at most 200 characters
     */
    public Optional<String> reply() {
        return Optional.ofNullable(reply);
    }

    /**
     * @return the reply's three-digit code, if any
     */
    public Optional<String> code() {
        return reply().filter(r ->
                        r.length() >= 3 && r.substring(0, 3).chars().allMatch(Character::isDigit))
                .map(r -> r.substring(0, 3));
    }

    private static String cut(String reply) {
        String line = reply.strip();
        int nl = line.indexOf('\n');

        if (nl >= 0) {
            line = line.substring(0, nl).strip();
        }

        StringBuilder out = new StringBuilder();

        for (int i = 0; i < line.length() && out.length() < MAX_REPLY; i++) {
            char c = line.charAt(i);
            out.append(c < ' ' ? ' ' : c);
        }

        return out.toString();
    }
}
