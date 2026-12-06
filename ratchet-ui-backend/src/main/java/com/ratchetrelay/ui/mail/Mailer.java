package com.ratchetrelay.ui.mail;

import com.ratchetrelay.ui.model.mail.MailMessage;

/**
 * Sends the mails of users' actions (confirmations, resets, notices) in the background: the request
 * that asks for one answers at once, in the same time whether or not a mail goes out, and a slow
 * SMTP server never holds it.
 */
public interface Mailer {

    /**
     * Whether mail is on.
     *
     * @return true when mail goes out
     */
    boolean isOn();

    /**
     * Queues a mail. One attempt; a failure or a full queue is logged (without the text) and
     * audited. Nothing is sent while mail is off.
     *
     * @param message the mail
     */
    void queue(MailMessage message);
}
