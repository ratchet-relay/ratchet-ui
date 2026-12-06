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
                DatabaseConfig.postgresql(
                        "jdbc:postgresql://db:5432/ui?sslmode=require", "ui", "pw-123");
        assertFalse(c.toString().contains("pw-123"), c.toString());
        assertEquals("pw-123", c.password().orElseThrow());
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
                        IllegalArgumentException.class,
                        () -> DatabaseConfig.postgresql(url, "ui", ""));
        assertTrue(e.getMessage().contains("own field"));
        assertFalse(e.getMessage().contains("=x"));
    }

    @Test
    void otherUrlsAndUsersAreRefused() {
        assertThrows(
                IllegalArgumentException.class,
                () -> DatabaseConfig.postgresql("jdbc:mysql://db/ui", "u", ""));
        assertThrows(
                IllegalArgumentException.class,
                () -> DatabaseConfig.postgresql("jdbc:postgresql://db/ui", " ", ""));
    }
}
