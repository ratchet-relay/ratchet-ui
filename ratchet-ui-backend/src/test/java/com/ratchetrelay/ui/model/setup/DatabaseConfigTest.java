package com.ratchetrelay.ui.model.setup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class DatabaseConfigTest {

    @Test
    void thePasswordNeverShows() {
        DatabaseConfig c =
                DatabaseConfig.of("jdbc:postgresql://db:5432/ui?sslmode=require", "ui", "pw-123");
        assertFalse(c.toString().contains("pw-123"), c.toString());
        assertEquals("pw-123", c.password());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "jdbc:postgresql://db/ui?password=x",
                "jdbc:postgresql://db/ui?sslmode=require&PASSWORD=x",
                "jdbc:postgresql://db/ui?sslpassword=x"
            })
    void aPasswordInTheUrlIsRefused(String url) {
        IllegalArgumentException e =
                assertThrows(
                        IllegalArgumentException.class, () -> DatabaseConfig.of(url, "ui", ""));
        assertTrue(e.getMessage().contains("RATCHET_UI_DB_PASSWORD"));
        assertFalse(e.getMessage().contains("=x"));
    }

    @Test
    void otherUrlsAndUsersAreRefused() {
        assertThrows(
                IllegalArgumentException.class,
                () -> DatabaseConfig.of("jdbc:mysql://db/ui", "u", ""));
        assertThrows(
                IllegalArgumentException.class,
                () -> DatabaseConfig.of("jdbc:postgresql://db/ui", " ", ""));
    }
}
