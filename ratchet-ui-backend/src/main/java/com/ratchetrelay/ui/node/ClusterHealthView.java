package com.ratchetrelay.ui.node;

import java.util.List;
import java.util.Objects;

/** A cluster's health: the worst state of its nodes, and the nodes with their reported health. */
public final class ClusterHealthView {

    private final String worst;
    private final List<NodeView> nodes;

    /**
     * @param worst the worst node state's name
     * @param nodes the nodes
     */
    public ClusterHealthView(String worst, List<NodeView> nodes) {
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
    public List<NodeView> nodes() {
        return nodes;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ClusterHealthView h && h.worst.equals(worst) && h.nodes.equals(nodes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(worst, nodes);
    }

    @Override
    public String toString() {
        return "ClusterHealthView{" + worst + ", " + nodes.size() + " nodes}";
    }
}
