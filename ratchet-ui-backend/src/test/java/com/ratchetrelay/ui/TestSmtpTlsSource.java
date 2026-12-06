package com.ratchetrelay.ui;

import com.ratchetrelay.ui.mail.SmtpTls;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Makes the application trust {@link TestMail}'s certificate, ahead of the JVM's trust store. Given
 * to Spring as a source by {@link RunningUi}; not a {@code @Configuration}, so component scanning
 * skips it.
 */
public final class TestSmtpTlsSource {

    @Bean
    @Primary
    SmtpTls testSmtpTls() {
        return TestMail::trusting;
    }
}
