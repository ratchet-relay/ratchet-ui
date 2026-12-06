package com.ratchetrelay.ui.mail;

import com.ratchetrelay.ui.exception.SmtpFailedException;
import com.ratchetrelay.ui.model.mail.MailMessage;
import com.ratchetrelay.ui.model.mail.SmtpSettings;

/** Sends one mail now, over SMTP. */
public interface SmtpClient {

    /**
     * Connects, secures the connection, signs in, sends, and closes. Connect 5 s, read and write 10
     * s.
     *
     * @param settings the server
     * @param message the mail
     * @throws SmtpFailedException when it could not be sent
     */
    void send(SmtpSettings settings, MailMessage message);
}
