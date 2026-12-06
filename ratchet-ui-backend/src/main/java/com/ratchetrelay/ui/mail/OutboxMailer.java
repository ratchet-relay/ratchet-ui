package com.ratchetrelay.ui.mail;

import com.ratchetrelay.ui.exception.SmtpFailedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditOutcome;
import com.ratchetrelay.ui.model.mail.MailMessage;
import com.ratchetrelay.ui.model.mail.SmtpSettings;
import com.ratchetrelay.ui.model.user.AllowedDomains;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.MailSettingService;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@link Mailer}: one sending thread and a queue of 100 mails, in memory (a restart loses what
 * is queued; the user asks again).
 */
public final class OutboxMailer implements Mailer, AutoCloseable {

    /** Mails that may wait. */
    static final int QUEUE = 100;

    private static final Logger LOG = LoggerFactory.getLogger(OutboxMailer.class);

    private final MailSettingService settings;
    private final SmtpClient smtp;
    private final AuditService audit;
    private final ThreadPoolExecutor outbox;

    public OutboxMailer(MailSettingService settings, SmtpClient smtp, AuditService audit) {
        this.settings = settings;
        this.smtp = smtp;
        this.audit = audit;
        this.outbox =
                new ThreadPoolExecutor(
                        1,
                        1,
                        0,
                        TimeUnit.MILLISECONDS,
                        new ArrayBlockingQueue<>(QUEUE),
                        r -> {
                            Thread t = new Thread(r, "mail-outbox");
                            t.setDaemon(true);
                            return t;
                        });
    }

    @Override
    public boolean isOn() {
        return settings.current().isPresent();
    }

    @Override
    public void queue(MailMessage message) {
        try {
            outbox.execute(() -> send(message));
        } catch (RejectedExecutionException e) {
            LOG.warn(
                    "Mail dropped, the outbox is full: {} for user {}",
                    message.purpose(),
                    message.userId().orElse(null));
            record(message, "mail.dropped", null, "the outbox is full");
        }
    }

    private void send(MailMessage message) {
        try {
            Optional<SmtpSettings> current = settings.current();

            if (current.isEmpty()) {
                LOG.info(
                        "Mail not sent, mail is off: {} for user {}",
                        message.purpose(),
                        message.userId().orElse(null));
                return;
            }

            smtp.send(current.get(), message);
        } catch (SmtpFailedException e) {
            LOG.warn(
                    "Mail not sent: {} for user {}: {} ({})",
                    message.purpose(),
                    message.userId().orElse(null),
                    e.getMessage(),
                    e.reply().orElse("no reply"));
            record(message, "mail.send", e.code().orElse(null), e.getMessage());
        } catch (RuntimeException e) {
            LOG.warn(
                    "Mail not sent: {} for user {}: {}",
                    message.purpose(),
                    message.userId().orElse(null),
                    e.getClass().getName());
            record(message, "mail.send", null, "failed: " + e.getClass().getSimpleName());
        }
    }

    private void record(MailMessage message, String action, String code, String error) {
        try {
            audit.record(
                    AuditEvent.builder(action, AuditOutcome.FAILED)
                            .userId(message.userId().orElse(null))
                            .target(message.userId().map(String::valueOf).orElse(null))
                            .error(error)
                            .detail("purpose", message.purpose())
                            .detail("to-domain", AllowedDomains.domainOf(message.to()).orElse(null))
                            .detail("smtp-code", code)
                            .build());
        } catch (RuntimeException e) {
            LOG.warn("Mail failure not audited: {}", e.getClass().getName());
        }
    }

    @Override
    public void close() {
        outbox.shutdownNow();
    }
}
