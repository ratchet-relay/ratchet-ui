package com.ratchetrelay.ui.dto.node;

import com.ratchetrelay.ui.model.node.NodeHealthStatus;
import java.util.List;

/**
 * One node's own health.
 *
 * @param state its state
 * @param reasons the reasons it gave
 * @param unknownReasonBits reason bits the UI does not know
 */
public record NodeHealthResponse(String state, List<String> reasons, long unknownReasonBits) {

    public static NodeHealthResponse of(NodeHealthStatus h) {
        return new NodeHealthResponse(h.state(), h.reasons(), h.unknownReasonBits());
    }
}
