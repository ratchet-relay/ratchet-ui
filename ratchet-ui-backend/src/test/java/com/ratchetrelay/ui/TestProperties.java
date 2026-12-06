package com.ratchetrelay.ui;

import com.ratchetrelay.ui.config.RatchetUiConfiguration;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/** The {@code ratchet.ui.*} properties bound from an environment, as Spring binds them at start. */
public final class TestProperties {

    private TestProperties() {}

    /**
     * @param environment the environment
     * @return the properties
     */
    public static RatchetUiConfiguration of(Environment environment) {
        return Binder.get(environment)
                .bindOrCreate(RatchetUiConfiguration.PREFIX, RatchetUiConfiguration.class);
    }
}
