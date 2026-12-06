package com.ratchetrelay.ui.model.node;

import java.util.List;
import java.util.Objects;

/**
 * One node's health: its state ({@code OK}, {@code DEGRADED}, {@code UNHEALTHY}, {@code UNKNOWN}),
 * the reasons it gave ({@code EXTENSION_MISSING}, {@code APPLY_STOPPED}), and the reason bits this
 * client does not know.
 */
public final class NodeHealthStatus {

    private final String state;
    private final List<String> reasons;
    private final long unknownReasonBits;

    /**
     * @param state the state's name
     * @param reasons the reasons' names
     * @param unknownReasonBits reason bits the SDK does not know
     */
    public NodeHealthStatus(String state, List<String> reasons, long unknownReasonBits) {
        this.state = Objects.requireNonNull(state, "state");
        this.reasons = List.copyOf(reasons);
        this.unknownReasonBits = unknownReasonBits;
    }

    /**
     * @return the state's name
     */
    public String state() {
        return state;
    }

    /**
     * @return the reasons' names, sorted
     */
    public List<String> reasons() {
        return reasons;
    }

    /**
     * @return reason bits the SDK does not know
     */
    public long unknownReasonBits() {
        return unknownReasonBits;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof NodeHealthStatus h
                && h.state.equals(state)
                && h.reasons.equals(reasons)
                && h.unknownReasonBits == unknownReasonBits;
    }

    @Override
    public int hashCode() {
        return Objects.hash(state, reasons, unknownReasonBits);
    }

    @Override
    public String toString() {
        return "NodeHealthStatus{" + state + " " + reasons + "}";
    }
}
