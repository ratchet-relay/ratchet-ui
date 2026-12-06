package com.ratchetrelay.ui.dto.node;

import com.ratchetrelay.ui.model.node.Node;
import java.util.ArrayList;
import java.util.List;

/**
 * One node.
 *
 * @param id its id
 * @param address its address, {@code host:port}
 * @param voting whether it votes
 * @param readOnly whether it is read-only
 * @param answering whether it answered the list
 * @param health its last reported state
 * @param healthReportAgeMs that report's age in milliseconds, null when none came yet
 */
public record NodeResponse(
        int id,
        String address,
        boolean voting,
        boolean readOnly,
        boolean answering,
        String health,
        Long healthReportAgeMs) {

    public static List<NodeResponse> of(List<Node> views) {
        List<NodeResponse> out = new ArrayList<>();

        for (Node n : views) {
            out.add(
                    new NodeResponse(
                            n.id(),
                            n.address(),
                            n.voting(),
                            n.readOnly(),
                            n.answering(),
                            n.health().state(),
                            n.healthReportAge().map(d -> d.toMillis()).orElse(null)));
        }

        return out;
    }
}
