package com.ratchetrelay.ui;

import com.ratchetrelay.ui.service.impl.UiAdminServiceImpl;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Adds {@link TestUiAdmins} to the application, ahead of the real {@code UiAdminService}, which it
 * asks too. Given to Spring as a source by {@link RunningUi}; deliberately not a
 * {@code @Configuration}, so component scanning skips it.
 */
public final class TestAdminsSource {

    @Bean
    @Primary
    TestUiAdmins testUiAdmins(UiAdminServiceImpl real) {
        return new TestUiAdmins(real);
    }
}
