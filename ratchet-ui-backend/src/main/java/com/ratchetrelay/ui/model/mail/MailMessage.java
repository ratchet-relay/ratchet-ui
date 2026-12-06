package com.ratchetrelay.ui.model.mail;

import java.util.Objects;
import java.util.Optional;

/**
 * One plain-text mail. The text may hold a link with a token: it never reaches a log or an audit
 * record, and {@link #toString()} leaves it out.
 */
public final class MailMessage {

    private final String purpose;
    private final Long userId;
    private final String to;
    private final String subject;
    private final String text;

    /**
     * @param purpose what it is for, for the log and the audit log ({@code password-reset}, ...)
     * @param userId the user it is about, or null
     * @param to the address it goes to
     * @param subject the subject
     * @param text the text
     */
    public MailMessage(String purpose, Long userId, String to, String subject, String text) {
        this.purpose = Objects.requireNonNull(purpose, "purpose");
        this.userId = userId;
        this.to = Objects.requireNonNull(to, "to");
        this.subject = Objects.requireNonNull(subject, "subject");
        this.text = Objects.requireNonNull(text, "text");
    }

    /**
     * @return what it is for
     */
    public String purpose() {
        return purpose;
    }

    /**
     * @return the user it is about
     */
    public Optional<Long> userId() {
        return Optional.ofNullable(userId);
    }

    /**
     * @return the address it goes to
     */
    public String to() {
        return to;
    }

    /**
     * @return the subject
     */
    public String subject() {
        return subject;
    }

    /**
     * @return the text
     */
    public String text() {
        return text;
    }

    @Override
    public String toString() {
        return "MailMessage{" + purpose + ", user=" + userId + "}";
    }
}
