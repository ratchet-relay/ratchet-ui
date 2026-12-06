package com.ratchetrelay.ui;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Adds {@link TestUiAdmins} to the application, ahead of the real {@code UiAdmins}. Given to Spring
 * as a source by {@link RunningUi}; deliberately not a {@code @Configuration}, so component
 * scanning skips it.
 */
final class TestAdminsSource {

    @Bean
    @Primary
    TestUiAdmins testUiAdmins() {
        return new TestUiAdmins();
    }
}
