package com.ratchetrelay.ui.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.TestProperties;
import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import com.ratchetrelay.ui.model.setting.SettingSource;
import com.ratchetrelay.ui.model.setting.SettingValue;
import com.ratchetrelay.ui.repository.SettingRepository;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** The properties that give settings' defaults: a bad one stops the start; a blank one is none. */
public class SettingPropertiesTest {

    @Test
    void aBadPropertyStopsTheStart() {
        assertStops(
                "ratchet.ui.audit.retention-days",
                "0",
                "Cannot start: ratchet.ui.audit.retention-days must be 1 to 3650");
        assertStops(
                "ratchet.ui.audit.retention-days",
                "a year",
                "Cannot start: ratchet.ui.audit.retention-days must be a whole number");
        assertStops(
                "ratchet.ui.rights.cache-seconds",
                "3601",
                "Cannot start: ratchet.ui.rights.cache-seconds must be 1 to 3600");
        assertStops(
                "ratchet.ui.recovery.clear-admins-default",
                "maybe",
                "Cannot start: ratchet.ui.recovery.clear-admins-default must be true or false");
        assertStops(
                "ratchet.ui.registration.mode",
                "sometimes",
                "Cannot start: ratchet.ui.registration.mode");
        assertStops(
                "ratchet.ui.registration.local-email-verification",
                "maybe",
                "Cannot start: ratchet.ui.registration.local-email-verification must be true or"
                        + " false");
    }

    /**
     * Confirming addresses needs mail: the verification on with mail preset off stops the start.
     */
    @Test
    void verificationWithMailPresetOffStopsTheStart() {
        RatchetUiConfiguration ui =
                TestProperties.of(
                        new MockEnvironment()
                                .withProperty(
                                        "ratchet.ui.registration.local-email-verification", "true")
                                .withProperty("ratchet.ui.smtp.enabled", "false"));
        MailSettingServiceImpl mail =
                new MailSettingServiceImpl(ui, null, nothingStored(), null, null);
        IllegalStateException e =
                assertThrows(
                        IllegalStateException.class,
                        () ->
                                new RegistrationSettingServiceImpl(
                                                ui, null, nothingStored(), null, null, mail)
                                        .afterSingletonsInstantiated());
        assertTrue(
                e.getMessage()
                        .startsWith(
                                "Cannot start: local accounts must confirm their e-mail address"
                                        + " (registration.local-email-verification is true, from"
                                        + " ratchet.ui.registration.local-email-verification), but"
                                        + " mail is off (from ratchet.ui.smtp.enabled)"),
                e.getMessage());
    }

    @Test
    void aBlankPropertyIsNone() {
        RatchetUiConfiguration ui =
                TestProperties.of(
                        new MockEnvironment().withProperty("ratchet.ui.audit.retention-days", " "));
        SettingValue<Integer> days =
                new AuditRetentionServiceImpl(ui, null, nothingStored(), null, Clock.systemUTC())
                        .daysSetting();
        assertEquals(365, days.value().orElseThrow());
        assertEquals(SettingSource.BUILT_IN, days.source());
    }

    private static void assertStops(String property, String value, String message) {
        RatchetUiConfiguration ui =
                TestProperties.of(new MockEnvironment().withProperty(property, value));
        IllegalStateException e =
                assertThrows(
                        IllegalStateException.class,
                        () -> {
                            new AuditRetentionServiceImpl(
                                    ui, null, nothingStored(), null, Clock.systemUTC());
                            new AccessSettingServiceImpl(ui, null, nothingStored(), null);
                            new RecoverySettingServiceImpl(ui, null, nothingStored(), null);
                            new RegistrationSettingServiceImpl(
                                    ui, null, nothingStored(), null, null, null);
                        });
        assertTrue(e.getMessage().startsWith(message), e.getMessage());
    }

    private static SettingRepository nothingStored() {
        return (SettingRepository)
                Proxy.newProxyInstance(
                        SettingPropertiesTest.class.getClassLoader(),
                        new Class<?>[] {SettingRepository.class},
                        (proxy, method, args) -> {
                            if (method.getName().equals("get")) {
                                return Optional.empty();
                            }

                            throw new UnsupportedOperationException(method.getName());
                        });
    }
}
