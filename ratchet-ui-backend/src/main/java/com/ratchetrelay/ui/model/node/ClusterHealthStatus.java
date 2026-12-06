package com.ratchetrelay.ui.model.node;

import java.util.List;
import java.util.Objects;

/** A cluster's health: the worst state of its nodes, and the nodes with their reported health. */
public final class ClusterHealthStatus {

    private final String worst;
    private final List<Node> nodes;

    /**
     * @param worst the worst node state's name
     * @param nodes the nodes
     */
    public ClusterHealthStatus(String worst, List<Node> nodes) {
        this.worst = Objects.requireNonNull(worst, "worst");
        this.nodes = List.copyOf(nodes);
    }

    /**
     * @return the worst node state's name
     */
    public String worst() {
        return worst;
    }

    /**
     * @return the nodes, in the server's order
     */
    public List<Node> nodes() {
        return nodes;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ClusterHealthStatus h && h.worst.equals(worst) && h.nodes.equals(nodes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(worst, nodes);
    }

    @Override
    public String toString() {
        return "ClusterHealthStatus{" + worst + ", " + nodes.size() + " nodes}";
    }
}
