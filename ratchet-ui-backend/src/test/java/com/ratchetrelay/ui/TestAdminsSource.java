package com.ratchetrelay.ui;

import com.ratchetrelay.ui.rights.CertificateUiAdmins;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Adds {@link TestUiAdmins} to the application, ahead of the real {@code UiAdmins}, which it asks
 * too. Given to Spring as a source by {@link RunningUi}; deliberately not a {@code @Configuration},
 * so component scanning skips it.
 */
final class TestAdminsSource {

    @Bean
    @Primary
    TestUiAdmins testUiAdmins(CertificateUiAdmins real) {
        return new TestUiAdmins(real);
    }
}
