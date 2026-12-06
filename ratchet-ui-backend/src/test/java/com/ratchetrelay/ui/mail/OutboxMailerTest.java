package com.ratchetrelay.ui.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.exception.SmtpFailedException;
import com.ratchetrelay.ui.model.audit.AuditEvent;
import com.ratchetrelay.ui.model.audit.AuditQuery;
import com.ratchetrelay.ui.model.mail.MailMessage;
import com.ratchetrelay.ui.model.mail.SmtpSettings;
import com.ratchetrelay.ui.service.AuditService;
import com.ratchetrelay.ui.service.MailSettingService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

public class OutboxMailerTest {

    private static final SmtpSettings SETTINGS =
            SmtpSettings.builder().host("h").from("a@b.c").build();

    @Test
    void aFailureIsAuditedAndTheOutboxGoesOn() throws InterruptedException {
        List<String> sent = new CopyOnWriteArrayList<>();
        CountDownLatch two = new CountDownLatch(2);
        SmtpClient smtp =
                (settings, message) -> {
                    try {
                        if (message.purpose().equals("fails")) {
                            throw new SmtpFailedException("refused", "550 no such user");
                        }

                        sent.add(message.to());
                    } finally {
                        two.countDown();
                    }
                };
        Audit audit = new Audit();

        try (OutboxMailer mailer = new OutboxMailer(new On(), smtp, audit)) {
            mailer.queue(
                    new MailMessage("fails", 7L, "x@example.com", "s", "secret link #token=abc"));
            mailer.queue(new MailMessage("works", 8L, "y@example.com", "s", "t"));
            assertTrue(two.await(10, TimeUnit.SECONDS));
        }

        assertEquals(List.of("y@example.com"), sent);
        assertEquals(1, audit.events.size());
        AuditEvent e = audit.events.get(0);
        assertEquals("mail.send", e.action());
        assertEquals("550", e.details().get("smtp-code"));
        assertEquals("example.com", e.details().get("to-domain"));
        assertFalse(e.toString().contains("token"), e.toString());
    }

    @Test
    void aFullOutboxDropsAndSaysSo() throws InterruptedException {
        CountDownLatch release = new CountDownLatch(1);
        SmtpClient slow =
                (settings, message) -> {
                    try {
                        release.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                };
        Audit audit = new Audit();

        try (OutboxMailer mailer = new OutboxMailer(new On(), slow, audit)) {
            for (int i = 0; i < OutboxMailer.QUEUE + 3; i++) {
                mailer.queue(new MailMessage("p", (long) i, "x@example.com", "s", "t"));
            }

            release.countDown();
        }

        assertTrue(audit.events.size() >= 1, "at least one dropped");
        assertEquals("mail.dropped", audit.events.get(0).action());
    }

    @Test
    void mailMessagesHideTheirText() {
        MailMessage m =
                MailTexts.passwordReset(
                        "https://ui.example.com", 3, "alice", "a@example.com", "TOKEN123");
        assertFalse(m.toString().contains("TOKEN123"));
        assertTrue(
                m.text().contains("https://ui.example.com/reset-password#token=TOKEN123"),
                m.text());
        assertTrue(
                MailTexts.confirmEmail("https://ui.example.com", 3, "alice", "a@example.com", "T")
                        .text()
                        .contains("https://ui.example.com/confirm-email#token=T"));
        assertTrue(
                MailTexts.smtpCheck("https://ui.example.com", "a@example.com", "12345678")
                        .text()
                        .contains("1234-5678"));
        assertFalse(
                MailTexts.smtpCheck("https://ui.example.com", "a@example.com", "12345678")
                        .subject()
                        .contains("1234"));
    }

    /** Mail on, with {@link #SETTINGS}. */
    private static final class On implements MailSettingService {

        @Override
        public Optional<Boolean> enabled() {
            return Optional.of(true);
        }

        @Override
        public Optional<SmtpSettings> current() {
            return Optional.of(SETTINGS);
        }

        @Override
        public Optional<SmtpSettings> stored() {
            return current();
        }

        @Override
        public boolean isPreset() {
            return false;
        }

        @Override
        public void save(SmtpSettings settings) {}

        @Override
        public void turnOff() {}
    }

    /** Keeps the events. */
    private static final class Audit implements AuditService {

        private final List<AuditEvent> events = new CopyOnWriteArrayList<>();

        @Override
        public void record(AuditEvent event) {
            events.add(event);
        }

        @Override
        public List<AuditEvent> find(AuditQuery query) {
            return events;
        }

        @Override
        public int deleteBefore(Instant cut) {
            return 0;
        }
    }
}
