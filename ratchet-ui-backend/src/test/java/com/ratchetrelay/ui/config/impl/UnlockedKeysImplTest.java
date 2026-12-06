package com.ratchetrelay.ui.config.impl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The data keys of unlocked sessions, in memory. */
public class UnlockedKeysImplTest {

    @Test
    void keysArePerSessionAndUser() {
        UnlockedKeysImpl keys = new UnlockedKeysImpl();
        byte[] key = {1, 2, 3, 4};
        keys.put("s1", 7, key);
        assertTrue(keys.isUnlocked("s1", 7));
        assertFalse(keys.isUnlocked("s1", 8), "another user");
        assertFalse(keys.isUnlocked("s2", 7));

        byte[] copy = keys.dataKey("s1", 7).orElseThrow();
        assertArrayEquals(new byte[] {1, 2, 3, 4}, copy);
        copy[0] = 9;
        assertArrayEquals(
                new byte[] {1, 2, 3, 4}, keys.dataKey("s1", 7).orElseThrow(), "a copy each time");
        assertTrue(keys.dataKey("s1", 8).isEmpty());

        keys.put("s2", 7, new byte[] {5});
        keys.put("s3", 8, new byte[] {6});
        assertEquals(3, keys.size());
        keys.dropUser(7, "s2");
        assertFalse(keys.isUnlocked("s1", 7));
        assertTrue(keys.isUnlocked("s2", 7), "the session kept");
        assertTrue(keys.isUnlocked("s3", 8), "another user's");
        keys.dropUser(7, null);
        keys.drop("s3");
        assertEquals(0, keys.size());
    }
}
