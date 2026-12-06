package com.ratchetrelay.ui.mail;

import com.ratchetrelay.ui.model.mail.MailMessage;

/**
 * The mails' words: plain text, English. Each names the UI's public URL. Links carry their token in
 * the fragment ({@code #token=}), which a browser never sends to a server.
 */
public final class MailTexts {

    /** The reset link's lifetime, in minutes, as the mail says it. */
    public static final int RESET_MINUTES = 30;

    /** The confirmation link's lifetime, in hours, as the mail says it. */
    public static final int CONFIRM_HOURS = 24;

    /** The SMTP check code's lifetime, in minutes, as the mail says it. */
    public static final int CHECK_MINUTES = 30;

    private MailTexts() {}

    /**
     * The password reset link.
     *
     * @param publicUrl the UI's public URL
     * @param userId the user
     * @param userName the user's local user name
     * @param to the confirmed address
     * @param token the token
     * @return the mail
     */
    public static MailMessage passwordReset(
            String publicUrl, long userId, String userName, String to, String token) {
        return new MailMessage(
                "password-reset",
                userId,
                to,
                "Reset your Ratchet UI password",
                "Someone asked to reset the password of the Ratchet UI account \""
                        + userName
                        + "\" at "
                        + publicUrl
                        + ".\n\n"
                        + "To choose a new password, open this link within "
                        + RESET_MINUTES
                        + " minutes. It works once.\n\n"
                        + publicUrl
                        + "/reset-password#token="
                        + token
                        + "\n\n"
                        + "If you did not ask for this, ignore this mail: your password stays as it is.\n");
    }

    /**
     * The notice after a reset.
     *
     * @param publicUrl the UI's public URL
     * @param userId the user
     * @param userName the user's local user name
     * @param to the confirmed address
     * @return the mail
     */
    public static MailMessage passwordWasReset(
            String publicUrl, long userId, String userName, String to) {
        return new MailMessage(
                "password-reset-done",
                userId,
                to,
                "Your Ratchet UI password was reset",
                "The password of the Ratchet UI account \""
                        + userName
                        + "\" at "
                        + publicUrl
                        + " was reset through a link sent to this address. Every session of the account was signed out.\n\n"
                        + "If this was not you, tell your Ratchet UI admin.\n");
    }

    /**
     * The address confirmation link.
     *
     * @param publicUrl the UI's public URL
     * @param userId the user
     * @param userName the user's local user name
     * @param to the address to confirm
     * @param token the token
     * @return the mail
     */
    public static MailMessage confirmEmail(
            String publicUrl, long userId, String userName, String to, String token) {
        return new MailMessage(
                "email-confirm",
                userId,
                to,
                "Confirm your e-mail address for Ratchet UI",
                "The Ratchet UI account \""
                        + userName
                        + "\" at "
                        + publicUrl
                        + " gave this address. To confirm it, "
                        + "open this link within "
                        + CONFIRM_HOURS
                        + " hours:\n\n"
                        + publicUrl
                        + "/confirm-email#token="
                        + token
                        + "\n\n"
                        + "If this was not you, ignore this mail: the address is not added.\n");
    }

    /**
     * The notice to the old address after an address change.
     *
     * @param publicUrl the UI's public URL
     * @param userId the user
     * @param userName the user's local user name
     * @param to the old address
     * @return the mail
     */
    public static MailMessage emailChanged(
            String publicUrl, long userId, String userName, String to) {
        return new MailMessage(
                "email-changed",
                userId,
                to,
                "Your Ratchet UI e-mail address changed",
                "The Ratchet UI account \""
                        + userName
                        + "\" at "
                        + publicUrl
                        + " now uses another e-mail address. "
                        + "Mail for the account, password resets included, no longer comes here.\n\n"
                        + "If this was not you, tell your Ratchet UI admin.\n");
    }

    /**
     * The code that proves new SMTP settings deliver mail.
     *
     * @param publicUrl the UI's public URL
     * @param to where the installer or admin reads it
     * @param code the code, eight digits
     * @return the mail
     */
    public static MailMessage smtpCheck(String publicUrl, String to, String code) {
        return new MailMessage(
                "smtp-check",
                null,
                to,
                "Ratchet UI mail check",
                "This mail checks the mail settings of Ratchet UI at "
                        + publicUrl
                        + ".\n\n"
                        + "To turn them on, enter this code within "
                        + CHECK_MINUTES
                        + " minutes:\n\n"
                        + "    "
                        + code.substring(0, 4)
                        + "-"
                        + code.substring(4)
                        + "\n\n"
                        + "If you did not change the mail settings, ignore this mail.\n");
    }
}
