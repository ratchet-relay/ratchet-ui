package com.ratchetrelay.ui.model.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestProperties;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.dto.mail.SmtpRequest;
import com.ratchetrelay.ui.exception.SmtpFailedException;
import com.ratchetrelay.ui.model.setup.DatabaseServer;
import com.ratchetrelay.ui.repository.SettingRepository;
import com.ratchetrelay.ui.service.impl.MailSettingServiceImpl;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.env.MockEnvironment;

public class SmtpSettingsTest {

    @Test
    void defaultsAndRules() {
        SmtpSettings s =
                SmtpSettings.builder()
                        .host(" SMTP.Example.com ")
                        .from("Ratchet UI <ui@example.com>")
                        .build();
        assertEquals("smtp.example.com", s.host());
        assertEquals(SmtpSecurity.STARTTLS, s.security());
        assertEquals(587, s.port());
        assertTrue(s.userName().isEmpty());
        assertEquals(
                465,
                SmtpSettings.builder()
                        .host("h")
                        .security(SmtpSecurity.TLS)
                        .from("a@b.c")
                        .build()
                        .port());
        assertEquals(
                25,
                SmtpSettings.builder()
                        .host("localhost")
                        .security(SmtpSecurity.NONE)
                        .from("a@b.c")
                        .build()
                        .port());
        assertEquals(
                25,
                SmtpSettings.builder()
                        .host("127.0.0.1")
                        .security(SmtpSecurity.NONE)
                        .from("a@b.c")
                        .build()
                        .port());

        assertThrows(
                IllegalArgumentException.class,
                () -> SmtpSettings.builder().from("a@b.c").build(),
                "host");
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        SmtpSettings.builder()
                                .host("smtp.example.com")
                                .security(SmtpSecurity.NONE)
                                .from("a@b.c")
                                .build(),
                "none for a remote host");
        assertThrows(
                IllegalArgumentException.class,
                () -> SmtpSettings.builder().host("h").port(0).from("a@b.c").build());
        assertThrows(
                IllegalArgumentException.class,
                () -> SmtpSettings.builder().host("h").port(65536).from("a@b.c").build());
        assertThrows(
                IllegalArgumentException.class,
                () -> SmtpSettings.builder().host("h").build(),
                "from");
        assertThrows(
                IllegalArgumentException.class,
                () -> SmtpSettings.builder().host("h").from("nobody").build());
        assertThrows(
                IllegalArgumentException.class,
                () -> SmtpSettings.builder().host("h").from("a@b.c, d@e.f").build());
        assertThrows(
                IllegalArgumentException.class,
                () -> SmtpSettings.builder().host("h").from("a@b.c").userName("u").build(),
                "user without password");
        assertThrows(
                IllegalArgumentException.class,
                () -> SmtpSettings.builder().host("h").from("a@b.c").password("p").build(),
                "password without user");
        assertThrows(
                IllegalArgumentException.class,
                () -> SmtpSettings.builder().host("a b").from("a@b.c").build());
        assertThrows(IllegalArgumentException.class, () -> SmtpSecurity.fromId("ssl"));
        assertEquals(SmtpSecurity.TLS, SmtpSecurity.fromId(" TLS "));
    }

    @Test
    void thePasswordIsNeverShown() {
        SmtpSettings s =
                SmtpSettings.builder()
                        .host("h")
                        .from("a@b.c")
                        .userName("u")
                        .password("s3cret-pw")
                        .build();
        assertFalse(s.toString().contains("s3cret-pw"), s.toString());
        assertFalse(s.toBuilder().toString().contains("s3cret-pw"));
        assertEquals(s, s.toBuilder().build());
        assertFalse(
                new SmtpRequest(true, "h", null, null, "u", "s3cret-pw", "a@b.c", "x@y.z")
                        .toString()
                        .contains("s3cret-pw"));
    }

    @Test
    void theReplyIsTheServersFirstLineCut() {
        SmtpFailedException e =
                new SmtpFailedException("refused", "535 5.7.8 Authentication failed\r\nmore");
        assertEquals("535 5.7.8 Authentication failed", e.reply().orElseThrow());
        assertEquals("535", e.code().orElseThrow());
        assertEquals(
                200,
                new SmtpFailedException("x", "550 " + "a".repeat(500))
                        .reply()
                        .orElseThrow()
                        .length());
        assertTrue(new SmtpFailedException("x", "no code here").code().isEmpty());
    }

    @Test
    void presets() {
        MockEnvironment none = new MockEnvironment();
        MailSettingServiceImpl off = settings(none);
        assertFalse(off.isPreset());
        assertTrue(off.enabled().isEmpty(), "nothing stored: not decided");

        MailSettingServiceImpl presetOff =
                settings(new MockEnvironment().withProperty("ratchet.ui.smtp.enabled", "false"));
        assertTrue(presetOff.isPreset());
        assertEquals(false, presetOff.enabled().orElseThrow());
        assertTrue(presetOff.current().isEmpty());

        MailSettingServiceImpl on =
                settings(
                        new MockEnvironment()
                                .withProperty("ratchet.ui.smtp.host", "smtp.example.com")
                                .withProperty("ratchet.ui.smtp.security", "tls")
                                .withProperty("ratchet.ui.smtp.user-name", "ui")
                                .withProperty("ratchet.ui.smtp.password", "pw")
                                .withProperty("ratchet.ui.smtp.from", "ui@example.com"));
        assertTrue(on.isPreset());
        SmtpSettings s = on.current().orElseThrow();
        assertEquals(465, s.port());
        assertEquals("pw", s.password().orElseThrow());

        IllegalStateException bad =
                assertThrows(
                        IllegalStateException.class,
                        () ->
                                settings(
                                        new MockEnvironment()
                                                .withProperty(
                                                        "ratchet.ui.smtp.host",
                                                        "smtp.example.com")));
        assertTrue(
                bad.getMessage().startsWith("Cannot start: ratchet.ui.smtp: from"),
                bad.getMessage());
        assertThrows(
                IllegalStateException.class,
                () ->
                        settings(
                                new MockEnvironment()
                                        .withProperty("ratchet.ui.smtp.from", "ui@example.com")),
                "no host");
        IllegalStateException leaks =
                assertThrows(
                        IllegalStateException.class,
                        () ->
                                settings(
                                        new MockEnvironment()
                                                .withProperty("ratchet.ui.smtp.host", "h")
                                                .withProperty("ratchet.ui.smtp.from", "a@b.c")
                                                .withProperty(
                                                        "ratchet.ui.smtp.password",
                                                        "only-a-password")));
        assertFalse(leaks.getMessage().contains("only-a-password"));
    }

    private static MailSettingServiceImpl settings(MockEnvironment environment) {
        return new MailSettingServiceImpl(
                TestProperties.of(environment), new UnusedDatabase(), new NoSettings(), null, null);
    }

    /** A database these tests never reach. */
    private static final class UnusedDatabase implements Database {

        @Override
        public JdbcClient jdbc() {
            throw new IllegalStateException("unused");
        }

        @Override
        public <T> T inTransaction(Supplier<T> work) {
            throw new IllegalStateException("unused");
        }

        @Override
        public DatabaseServer server() {
            throw new IllegalStateException("unused");
        }
    }

    /** A setting table with nothing stored. */
    private static final class NoSettings implements SettingRepository {

        @Override
        public Optional<String> get(String name) {
            return Optional.empty();
        }

        @Override
        public Map<String, String> all() {
            return Map.of();
        }

        @Override
        public void put(String name, String value) {
            throw new IllegalStateException("read only");
        }

        @Override
        public void remove(String name) {
            throw new IllegalStateException("read only");
        }
    }
}
