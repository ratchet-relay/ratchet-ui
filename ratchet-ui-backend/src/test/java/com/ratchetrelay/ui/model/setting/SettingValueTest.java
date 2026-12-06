package com.ratchetrelay.ui.model.setting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The rule: stored, else property, else built-in; a reset falls back to property, else built-in.
 */
public class SettingValueTest {

    @Test
    void storedWinsOverPropertyAndBuiltIn() {
        SettingValue<Long> s = SettingValue.of(5L, 10L, 60L);
        assertEquals(Optional.of(5L), s.value());
        assertEquals(SettingSource.ADMIN, s.source());
        assertTrue(s.isStored());
        assertEquals(Optional.of(10L), s.fallback());
    }

    @Test
    void propertyWinsOverBuiltIn() {
        SettingValue<Long> s = SettingValue.of(null, 10L, 60L);
        assertEquals(Optional.of(10L), s.value());
        assertEquals(SettingSource.PROPERTY, s.source());
        assertFalse(s.isStored());
        assertEquals(Optional.of(10L), s.fallback());
    }

    @Test
    void builtInLast() {
        SettingValue<Long> s = SettingValue.of(null, null, 60L);
        assertEquals(Optional.of(60L), s.value());
        assertEquals(SettingSource.BUILT_IN, s.source());
        assertEquals(Optional.of(60L), s.fallback());
    }

    @Test
    void noBuiltInDefault() {
        SettingValue<Boolean> none = SettingValue.of(null, null, null);
        assertEquals(Optional.empty(), none.value());
        assertEquals(SettingSource.BUILT_IN, none.source());
        SettingValue<Boolean> stored = SettingValue.of(true, null, null);
        assertEquals(SettingSource.ADMIN, stored.source());
        assertEquals(Optional.empty(), stored.fallback());
    }
}
