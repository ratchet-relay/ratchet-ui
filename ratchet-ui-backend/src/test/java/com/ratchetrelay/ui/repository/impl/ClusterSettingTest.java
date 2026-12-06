package com.ratchetrelay.ui.repository.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.ui.model.node.ClusterSetting;
import com.ratchetrelay.ui.model.node.ClusterSettingValues;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Setting names in a path, and the ranges the SDK's builder checks before anything is sent. */
public class ClusterSettingTest {

    @Test
    void namesInAPath() {
        for (ClusterSetting s : ClusterSetting.values()) {
            assertEquals(Optional.of(s), ClusterSetting.fromId(s.id()));
        }

        assertEquals("max-inflight-appends", ClusterSetting.MAX_INFLIGHT_APPENDS.id());
        assertTrue(ClusterSetting.fromId("MIN_VOTERS").isEmpty());
        assertEquals(
                3, ClusterSetting.MIN_VOTERS.valueIn(new ClusterSettingValues(1048576, 64, 3, 16)));
    }

    @Test
    void theSdksRanges() {
        NodeRepositoryImpl gateway = new NodeRepositoryImpl();
        gateway.checkSetting(ClusterSetting.MIN_VOTERS, 3);
        gateway.checkSetting(ClusterSetting.MAX_FRAME_BYTES, 1048576);
        assertThrows(
                IllegalArgumentException.class,
                () -> gateway.checkSetting(ClusterSetting.MIN_VOTERS, 0));
        assertThrows(
                IllegalArgumentException.class,
                () -> gateway.checkSetting(ClusterSetting.MAX_GROUPS, 1L << 40));
        assertThrows(
                IllegalArgumentException.class,
                () -> gateway.checkSetting(ClusterSetting.MAX_FRAME_BYTES, -1));
    }
}
