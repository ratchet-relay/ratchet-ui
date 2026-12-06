package com.ratchetrelay.ui;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Puts a {@link FakeCluster} in place of the client factory and the gateways. Given to Spring as a
 * source by {@link RunningUi#start(java.nio.file.Path, java.util.Map, Class[])}; deliberately not a
 * {@code @Configuration}, so component scanning skips it.
 */
public final class FakeClusterSource {

    @Bean
    @Primary
    FakeCluster fakeCluster() {
        return new FakeCluster();
    }
}
