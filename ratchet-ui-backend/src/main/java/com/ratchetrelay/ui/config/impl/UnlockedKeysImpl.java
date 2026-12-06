package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.ui.config.UnlockedKeys;
import com.ratchetrelay.ui.crypto.KeyWrap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** The {@link UnlockedKeys} in a map; a dropped key is zeroed. */
public final class UnlockedKeysImpl implements UnlockedKeys {

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    @Override
    public void put(String sessionId, long userId, byte[] dataKey) {
        Entry old = entries.put(sessionId, new Entry(userId, dataKey.clone()));

        if (old != null) {
            KeyWrap.wipe(old.key);
        }
    }

    @Override
    public Optional<byte[]> dataKey(String sessionId, long userId) {
        Entry e = entries.get(sessionId);
        return e == null || e.userId != userId ? Optional.empty() : Optional.of(e.key.clone());
    }

    @Override
    public boolean isUnlocked(String sessionId, long userId) {
        Entry e = entries.get(sessionId);
        return e != null && e.userId == userId;
    }

    @Override
    public void drop(String sessionId) {
        Entry e = entries.remove(sessionId);

        if (e != null) {
            KeyWrap.wipe(e.key);
        }
    }

    @Override
    public void dropUser(long userId, String keep) {
        Iterator<Map.Entry<String, Entry>> it = entries.entrySet().iterator();

        while (it.hasNext()) {
            Map.Entry<String, Entry> e = it.next();

            if (e.getValue().userId == userId && !e.getKey().equals(keep)) {
                it.remove();
                KeyWrap.wipe(e.getValue().key);
            }
        }
    }

    @Override
    public int size() {
        return entries.size();
    }

    private static final class Entry {

        private final long userId;
        private final byte[] key;

        private Entry(long userId, byte[] key) {
            this.userId = userId;
            this.key = key;
        }
    }
}
